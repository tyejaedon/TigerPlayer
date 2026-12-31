package com.tigerplayer.engine.graphics

import android.opengl.GLES30
import android.util.Log
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer

/**
 * Manages off-screen OpenGL ES framebuffer objects (FBOs) for ping-pong fluid simulations and post-processing.
 *
 * Encapsulates texture attachment, configuration parameters (internal format, wrapping, filtering),
 * viewport sizing, and cleanup operations.
 *
 * @property width Width of the framebuffer render target in pixels.
 * @property height Height of the framebuffer render target in pixels.
 */
class FrameBuffer(
    val width: Int,
    val height: Int,
    internalFormat: Int = GLES30.GL_RGBA16F,
    format: Int = GLES30.GL_RGBA,
    type: Int = GLES30.GL_HALF_FLOAT
) {
    /** The OpenGL texture ID generated for color attachment. */
    var texture: Int = 0
        private set
    /** The OpenGL framebuffer object (FBO) identifier. */
    var fbo: Int = 0
        private set
    /** Whether the framebuffer attachment passed completeness validation. */
    var isComplete: Boolean = false
        private set
    private var isReleased: Boolean = false

    init {
        val textures = IntArray(1)
        GLES30.glGenTextures(1, textures, 0)
        texture = textures[0]
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, texture)

        allocateStorage(internalFormat, format, type)

        // Use LINEAR filtering for smooth fluid advection and clamping to edge
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_CLAMP_TO_EDGE)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE)

        val fbos = IntArray(1)
        GLES30.glGenFramebuffers(1, fbos, 0)
        fbo = fbos[0]
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, fbo)
        GLES30.glFramebufferTexture2D(GLES30.GL_FRAMEBUFFER, GLES30.GL_COLOR_ATTACHMENT0, GLES30.GL_TEXTURE_2D, texture, 0)

        var status = GLES30.glCheckFramebufferStatus(GLES30.GL_FRAMEBUFFER)
        if (status != GLES30.GL_FRAMEBUFFER_COMPLETE && type == GLES30.GL_HALF_FLOAT) {
            val fallback = GlCapabilityPolicy.fallbackFormatFor(format)
            Log.w(
                "TigerGraphics",
                "Half-float FBO incomplete (status=0x${Integer.toHexString(status)}); falling back to 8-bit"
            )
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, texture)
            allocateStorage(fallback.internalFormat, fallback.format, fallback.type)
            GLES30.glFramebufferTexture2D(GLES30.GL_FRAMEBUFFER, GLES30.GL_COLOR_ATTACHMENT0, GLES30.GL_TEXTURE_2D, texture, 0)
            status = GLES30.glCheckFramebufferStatus(GLES30.GL_FRAMEBUFFER)
        }

        isComplete = status == GLES30.GL_FRAMEBUFFER_COMPLETE
        if (!isComplete) {
            Log.e("TigerGraphics", "Incomplete Framebuffer: 0x${Integer.toHexString(status)}")
        } else {
            clear()
        }
    }

    private fun allocateStorage(internalFormat: Int, format: Int, type: Int) {
        GLES30.glTexImage2D(
            GLES30.GL_TEXTURE_2D,
            0,
            internalFormat,
            width,
            height,
            0,
            format,
            type,
            null
        )
    }

    /** Clears the framebuffer color attachment to transparent black (0, 0, 0, 0). */
    fun clear() {
        if (!isComplete || isReleased) return
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, fbo)
        GLES30.glClearColor(0f, 0f, 0f, 0f)
        GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT)
    }

    /**
     * Binds this framebuffer, configures the viewport to match its dimensions, executes the given shader,
     * and draws a full-screen quad.
     *
     * @param shader The [Shader] program to execute during rendering.
     * @param useVao Whether to use vertex array objects (reserved for future extensions).
     */
    fun write(shader: Shader, useVao: Boolean = false) {
        if (!isComplete || isReleased) return
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, fbo)
        GLES30.glViewport(0, 0, width, height)
        shader.use()
        GLES30.glDrawArrays(GLES30.GL_TRIANGLE_STRIP, 0, 4)
    }

    /** Releases GPU resources (framebuffer and texture objects) associated with this instance. */
    fun release() {
        if (isReleased) return
        isReleased = true
        isComplete = false
        if (fbo != 0) {
            GLES30.glDeleteFramebuffers(1, intArrayOf(fbo), 0)
            fbo = 0
        }
        if (texture != 0) {
            GLES30.glDeleteTextures(1, intArrayOf(texture), 0)
            texture = 0
        }
    }
}

/**
 * Manages dual ping-pong framebuffers for multi-pass simulations (such as Navier-Stokes fluid advection)
 * where the input of the current step depends on the output of the previous step.
 *
 * Alternates between primary and secondary framebuffers via [swap].
 *
 * @property width Width of both framebuffers in pixels.
 * @property height Height of both framebuffers in pixels.
 */
class PingPongBuffer(
    val width: Int,
    val height: Int,
    internalFormat: Int = GLES30.GL_RGBA16F,
    format: Int = GLES30.GL_RGBA,
    type: Int = GLES30.GL_HALF_FLOAT
) {
    private var primary = FrameBuffer(width, height, internalFormat, format, type)
    private var secondary = FrameBuffer(width, height, internalFormat, format, type)

    val isComplete: Boolean get() = primary.isComplete && secondary.isComplete

    /** Returns the texture ID of the current readable buffer. */
    val readTexture get() = primary.texture
    /** Returns the FBO ID of the current writable buffer. */
    val writeFbo get() = secondary.fbo

    /**
     * Writes into the secondary (writable) buffer using the specified shader.
     *
     * @param shader The [Shader] program to apply.
     * @param useVao Whether to use vertex array objects.
     */
    fun write(shader: Shader, useVao: Boolean = false) {
        secondary.write(shader, useVao)
    }

    /** Clears both primary and secondary framebuffers. */
    fun clear() {
        primary.clear()
        secondary.clear()
    }

    /** Swaps primary and secondary buffers to progress the simulation state. */
    fun swap() {
        val temp = primary
        primary = secondary
        secondary = temp
    }

    /** Releases GPU resources for both internal framebuffers. */
    fun release() {
        primary.release()
        secondary.release()
    }
}

/**
 * Compiles, links, and manages OpenGL ES shader programs and caches uniform variable locations.
 *
 * @param vertexSource GLSL source code for the vertex shader.
 * @param fragmentSource GLSL source code for the fragment shader.
 */
class Shader(vertexSource: String, fragmentSource: String) {
    /** Compiled and linked OpenGL shader program ID. */
    val programId: Int
    private val uniformCache = HashMap<String, Int>()

    init {
        val vShader = compile(GLES30.GL_VERTEX_SHADER, vertexSource)
        val fShader = try {
            compile(GLES30.GL_FRAGMENT_SHADER, fragmentSource)
        } catch (e: RuntimeException) {
            GLES30.glDeleteShader(vShader)
            throw e
        }

        val id = GLES30.glCreateProgram()
        if (id == 0) {
            GLES30.glDeleteShader(vShader)
            GLES30.glDeleteShader(fShader)
            throw IllegalStateException("Failed to create OpenGL shader program")
        }

        GLES30.glAttachShader(id, vShader)
        GLES30.glAttachShader(id, fShader)
        GLES30.glLinkProgram(id)

        GLES30.glDeleteShader(vShader)
        GLES30.glDeleteShader(fShader)

        val linkStatus = IntArray(1)
        GLES30.glGetProgramiv(id, GLES30.GL_LINK_STATUS, linkStatus, 0)
        if (linkStatus[0] == 0) {
            val infoLog = GLES30.glGetProgramInfoLog(id)
            Log.e(TAG, "Shader program linking failed:\n$infoLog")
            GLES30.glDeleteProgram(id)
            throw IllegalStateException("Shader program linking failed:\n$infoLog")
        }
        programId = id
    }

    /** Activates this shader program in the OpenGL pipeline. */
    fun use() = GLES30.glUseProgram(programId)

    /** Retrieves and caches the location of a uniform variable by name. */
    val getLoc: (String) -> Int = { name ->
        uniformCache.getOrPut(name) {
            GLES30.glGetUniformLocation(programId, name)
        }
    }

    /** Sets an integer uniform variable. */
    fun setUniform(name: String, value: Int) = GLES30.glUniform1i(getLoc(name), value)
    /** Sets a float uniform variable. */
    fun setUniform(name: String, value: Float) = GLES30.glUniform1f(getLoc(name), value)
    /** Sets a 2D vector uniform variable. */
    fun setUniform(name: String, x: Float, y: Float) = GLES30.glUniform2f(getLoc(name), x, y)
    /** Sets a 3D vector uniform variable. */
    fun setUniform(name: String, x: Float, y: Float, z: Float) = GLES30.glUniform3f(getLoc(name), x, y, z)

    /** Compiles an individual shader stage (vertex or fragment) and validates `GL_COMPILE_STATUS`. */
    private fun compile(type: Int, source: String): Int {
        val stageName = if (type == GLES30.GL_VERTEX_SHADER) "VERTEX" else "FRAGMENT"
        val id = GLES30.glCreateShader(type)
        if (id == 0) {
            throw IllegalStateException("Failed to create OpenGL $stageName shader")
        }
        GLES30.glShaderSource(id, source)
        GLES30.glCompileShader(id)

        val compileStatus = IntArray(1)
        GLES30.glGetShaderiv(id, GLES30.GL_COMPILE_STATUS, compileStatus, 0)
        if (compileStatus[0] == 0) {
            val infoLog = GLES30.glGetShaderInfoLog(id)
            Log.e(TAG, "Shader compilation failed ($stageName):\n$infoLog")
            GLES30.glDeleteShader(id)
            throw IllegalStateException("Shader compilation failed ($stageName):\n$infoLog")
        }
        return id
    }

    /** Deletes the compiled OpenGL shader program. */
    fun release() = GLES30.glDeleteProgram(programId)

    private companion object {
        const val TAG = "Shader"
    }
}

/**
 * Utility helper providing shared geometry buffers for OpenGL rendering passes.
 */
object FluidMathUtils {
    /** Standard full-screen quad vertex buffer mapping normalized device coordinates (-1..1) to UV coordinates (0..1). */
    val fullScreenQuad: FloatBuffer = ByteBuffer.allocateDirect(8 * 4).order(ByteOrder.nativeOrder()).asFloatBuffer().apply {
        put(floatArrayOf(-1f, -1f, 1f, -1f, -1f, 1f, 1f, 1f))
        position(0)
    }
}
