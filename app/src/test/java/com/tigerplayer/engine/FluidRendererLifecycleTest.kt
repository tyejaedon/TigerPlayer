package com.tigerplayer.engine

import android.content.Context
import android.opengl.EGL14
import android.opengl.EGLContext
import android.opengl.GLES20
import android.opengl.GLES30
import com.tigerplayer.ui.player.TigerVortexRenderer
import io.mockk.mockk
import java.nio.Buffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements

@RunWith(RobolectricTestRunner::class)
@Config(
    sdk = [34],
    shadows = [
        FluidRendererLifecycleTest.ShadowEgl14::class,
        FluidRendererLifecycleTest.ShadowGles20::class,
        FluidRendererLifecycleTest.ShadowGles30::class
    ]
)
class FluidRendererLifecycleTest {

    @Before
    fun setUp() {
        ShadowEgl14.currentContext = null
        ShadowGles20.reset()
        ShadowGles30.reset()
    }

    @Test
    fun `FluidRenderer skips re-init for same EGLContext and releases on new EGLContext`() {
        val ctx1 = mockk<EGLContext>(relaxed = true)
        val ctx2 = mockk<EGLContext>(relaxed = true)
        val appContext = mockk<Context>(relaxed = true)
        val renderer = FluidRenderer(appContext)

        ShadowEgl14.currentContext = ctx1
        renderer.onSurfaceCreated(null, null)
        // Same EGLContext -> must no-op (no duplicate VAO/shader creation)
        renderer.onSurfaceCreated(null, null)
        assertEquals(1, ShadowGles30.genVaoCalls)

        // New EGLContext -> must release previous resources and rebuild
        ShadowEgl14.currentContext = ctx2
        renderer.onSurfaceCreated(null, null)
        assertEquals(1, ShadowGles30.deleteVaoCalls)
        assertEquals(2, ShadowGles30.genVaoCalls)

        // Second release after first release must not double-delete VAO/VBO
        renderer.release()
        renderer.release()
        assertEquals(2, ShadowGles30.deleteVaoCalls)
    }

    @Test
    fun `TigerVortexRenderer throws on shader compile failure`() {
        ShadowGles20.compileStatus = 0
        ShadowGles20.shaderInfoLog = "vortex syntax error"

        val renderer = TigerVortexRenderer()
        try {
            renderer.onSurfaceCreated(null, null)
            fail("Expected IllegalStateException on TigerVortexRenderer shader compile failure")
        } catch (e: IllegalStateException) {
            assertTrue(e.message.orEmpty().contains("vortex syntax error"))
        }
    }

    @Test
    fun `TigerVortexRenderer throws on program link failure`() {
        ShadowGles20.linkStatus = 0
        ShadowGles20.programInfoLog = "vortex link error"

        val renderer = TigerVortexRenderer()
        try {
            renderer.onSurfaceCreated(null, null)
            fail("Expected IllegalStateException on TigerVortexRenderer program link failure")
        } catch (e: IllegalStateException) {
            assertTrue(e.message.orEmpty().contains("vortex link error"))
        }
        assertEquals(listOf(60), ShadowGles20.deletedPrograms)
    }

    @Implements(EGL14::class)
    class ShadowEgl14 {
        companion object {
            var currentContext: EGLContext? = null

            @JvmStatic
            @Implementation
            fun eglGetCurrentContext(): EGLContext? = currentContext
        }
    }

    @Implements(GLES20::class)
    class ShadowGles20 {
        companion object {
            var compileStatus: Int = GLES20.GL_TRUE
            var linkStatus: Int = GLES20.GL_TRUE
            var shaderInfoLog: String = ""
            var programInfoLog: String = ""
            val deletedPrograms = mutableListOf<Int>()

            fun reset() {
                compileStatus = GLES20.GL_TRUE
                linkStatus = GLES20.GL_TRUE
                shaderInfoLog = ""
                programInfoLog = ""
                deletedPrograms.clear()
            }

            @JvmStatic @Implementation fun glClearColor(r: Float, g: Float, b: Float, a: Float) = Unit
            @JvmStatic @Implementation fun glDisable(cap: Int) = Unit
            @JvmStatic @Implementation fun glGenTextures(n: Int, textures: IntArray, offset: Int) { textures[offset] = 10 }
            @JvmStatic @Implementation fun glBindTexture(target: Int, texture: Int) = Unit
            @JvmStatic @Implementation fun glTexImage2D(t: Int, l: Int, i: Int, w: Int, h: Int, b: Int, f: Int, ty: Int, p: Buffer?) = Unit
            @JvmStatic @Implementation fun glTexParameteri(target: Int, pname: Int, param: Int) = Unit
            @JvmStatic @Implementation fun glGenFramebuffers(n: Int, fbos: IntArray, offset: Int) { fbos[offset] = 20 }
            @JvmStatic @Implementation fun glBindFramebuffer(target: Int, fbo: Int) = Unit
            @JvmStatic @Implementation fun glFramebufferTexture2D(t: Int, a: Int, tt: Int, tex: Int, l: Int) = Unit
            @JvmStatic @Implementation fun glCheckFramebufferStatus(target: Int): Int = GLES20.GL_FRAMEBUFFER_COMPLETE
            @JvmStatic @Implementation fun glGenBuffers(n: Int, buffers: IntArray, offset: Int) { buffers[offset] = 40 }
            @JvmStatic @Implementation fun glBindBuffer(target: Int, buffer: Int) = Unit
            @JvmStatic @Implementation fun glBufferData(target: Int, size: Int, data: Buffer?, usage: Int) = Unit
            @JvmStatic @Implementation fun glEnableVertexAttribArray(index: Int) = Unit
            @JvmStatic @Implementation fun glVertexAttribPointer(i: Int, s: Int, t: Int, n: Boolean, st: Int, o: Int) = Unit
            @JvmStatic @Implementation fun glCreateShader(type: Int): Int = 50
            @JvmStatic @Implementation fun glShaderSource(shader: Int, string: String) = Unit
            @JvmStatic @Implementation fun glCompileShader(shader: Int) = Unit
            @JvmStatic @Implementation fun glGetShaderiv(shader: Int, pname: Int, params: IntArray, offset: Int) {
                if (pname == GLES20.GL_COMPILE_STATUS) params[offset] = compileStatus
            }
            @JvmStatic @Implementation fun glGetShaderInfoLog(shader: Int): String = shaderInfoLog
            @JvmStatic @Implementation fun glCreateProgram(): Int = 60
            @JvmStatic @Implementation fun glAttachShader(program: Int, shader: Int) = Unit
            @JvmStatic @Implementation fun glLinkProgram(program: Int) = Unit
            @JvmStatic @Implementation fun glGetProgramiv(program: Int, pname: Int, params: IntArray, offset: Int) {
                if (pname == GLES20.GL_LINK_STATUS) params[offset] = linkStatus
            }
            @JvmStatic @Implementation fun glGetProgramInfoLog(program: Int): String = programInfoLog
            @JvmStatic @Implementation fun glDeleteShader(shader: Int) = Unit
            @JvmStatic @Implementation fun glDeleteProgram(program: Int) { deletedPrograms += program }
            @JvmStatic @Implementation fun glDeleteTextures(n: Int, textures: IntArray, offset: Int) = Unit
            @JvmStatic @Implementation fun glDeleteFramebuffers(n: Int, fbos: IntArray, offset: Int) = Unit
            @JvmStatic @Implementation fun glDeleteBuffers(n: Int, buffers: IntArray, offset: Int) = Unit
        }
    }

    @Implements(GLES30::class)
    class ShadowGles30 {
        companion object {
            var genVaoCalls: Int = 0
            var deleteVaoCalls: Int = 0

            fun reset() {
                genVaoCalls = 0
                deleteVaoCalls = 0
            }

            @JvmStatic
            @Implementation
            fun glGenVertexArrays(n: Int, arrays: IntArray, offset: Int) {
                genVaoCalls++
                arrays[offset] = 30
            }

            @JvmStatic
            @Implementation
            fun glBindVertexArray(array: Int) = Unit

            @JvmStatic
            @Implementation
            fun glDeleteVertexArrays(n: Int, arrays: IntArray, offset: Int) {
                deleteVaoCalls++
            }
        }
    }
}
