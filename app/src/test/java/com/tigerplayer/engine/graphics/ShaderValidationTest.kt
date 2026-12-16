package com.tigerplayer.engine.graphics

import android.opengl.GLES20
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
@Config(sdk = [34], shadows = [ShaderValidationTest.ShadowGles20::class])
class ShaderValidationTest {

    @Before
    fun setUp() {
        ShadowGles20.reset()
    }

    @Test
    fun `Shader throws and deletes vertex shader when vertex compilation fails`() {
        ShadowGles20.vertexCompileStatus = 0
        ShadowGles20.shaderInfoLog = "syntax error at line 3"

        try {
            Shader("bad vertex", "frag")
            fail("Expected IllegalStateException on vertex shader compilation failure")
        } catch (e: IllegalStateException) {
            assertTrue(e.message.orEmpty().contains("VERTEX"))
            assertTrue(e.message.orEmpty().contains("syntax error at line 3"))
        }

        assertEquals(listOf(11), ShadowGles20.deletedShaders)
        assertEquals(0, ShadowGles20.createProgramCalls)
    }

    @Test
    fun `Shader cleans up vertex shader when fragment compilation fails`() {
        ShadowGles20.vertexCompileStatus = GLES20.GL_TRUE
        ShadowGles20.fragmentCompileStatus = 0
        ShadowGles20.shaderInfoLog = "undeclared identifier uFoo"

        try {
            Shader("ok vertex", "bad frag")
            fail("Expected IllegalStateException on fragment shader compilation failure")
        } catch (e: IllegalStateException) {
            assertTrue(e.message.orEmpty().contains("FRAGMENT"))
            assertTrue(e.message.orEmpty().contains("undeclared identifier uFoo"))
        }

        assertEquals(listOf(12, 11), ShadowGles20.deletedShaders)
        assertEquals(0, ShadowGles20.createProgramCalls)
    }

    @Test
    fun `Shader throws and deletes program when linking fails`() {
        ShadowGles20.linkStatus = 0
        ShadowGles20.programInfoLog = "varying mismatch"

        try {
            Shader("ok vertex", "ok frag")
            fail("Expected IllegalStateException on program link failure")
        } catch (e: IllegalStateException) {
            assertTrue(e.message.orEmpty().contains("linking failed"))
            assertTrue(e.message.orEmpty().contains("varying mismatch"))
        }

        assertEquals(listOf(11, 12), ShadowGles20.deletedShaders)
        assertEquals(listOf(99), ShadowGles20.deletedPrograms)
    }

    @Test
    fun `Shader succeeds and retains programId when compile and link pass`() {
        val shader = Shader("ok vertex", "ok frag")
        assertEquals(99, shader.programId)
        assertEquals(listOf(11, 12), ShadowGles20.deletedShaders)
        assertTrue(ShadowGles20.deletedPrograms.isEmpty())
    }

    @Implements(GLES20::class)
    class ShadowGles20 {
        companion object {
            var vertexCompileStatus: Int = GLES20.GL_TRUE
            var fragmentCompileStatus: Int = GLES20.GL_TRUE
            var linkStatus: Int = GLES20.GL_TRUE
            var shaderInfoLog: String = ""
            var programInfoLog: String = ""
            var createProgramCalls: Int = 0
            val deletedShaders = mutableListOf<Int>()
            val deletedPrograms = mutableListOf<Int>()

            fun reset() {
                vertexCompileStatus = GLES20.GL_TRUE
                fragmentCompileStatus = GLES20.GL_TRUE
                linkStatus = GLES20.GL_TRUE
                shaderInfoLog = ""
                programInfoLog = ""
                createProgramCalls = 0
                deletedShaders.clear()
                deletedPrograms.clear()
            }

            @JvmStatic
            @Implementation
            fun glCreateShader(type: Int): Int =
                if (type == GLES20.GL_VERTEX_SHADER) 11 else 12

            @JvmStatic
            @Implementation
            fun glShaderSource(shader: Int, string: String) = Unit

            @JvmStatic
            @Implementation
            fun glCompileShader(shader: Int) = Unit

            @JvmStatic
            @Implementation
            fun glGetShaderiv(shader: Int, pname: Int, params: IntArray, offset: Int) {
                if (pname == GLES20.GL_COMPILE_STATUS) {
                    params[offset] = if (shader == 11) vertexCompileStatus else fragmentCompileStatus
                }
            }

            @JvmStatic
            @Implementation
            fun glGetShaderInfoLog(shader: Int): String = shaderInfoLog

            @JvmStatic
            @Implementation
            fun glDeleteShader(shader: Int) {
                deletedShaders += shader
            }

            @JvmStatic
            @Implementation
            fun glCreateProgram(): Int {
                createProgramCalls++
                return 99
            }

            @JvmStatic
            @Implementation
            fun glAttachShader(program: Int, shader: Int) = Unit

            @JvmStatic
            @Implementation
            fun glLinkProgram(program: Int) = Unit

            @JvmStatic
            @Implementation
            fun glGetProgramiv(program: Int, pname: Int, params: IntArray, offset: Int) {
                if (pname == GLES20.GL_LINK_STATUS) {
                    params[offset] = linkStatus
                }
            }

            @JvmStatic
            @Implementation
            fun glGetProgramInfoLog(program: Int): String = programInfoLog

            @JvmStatic
            @Implementation
            fun glDeleteProgram(program: Int) {
                deletedPrograms += program
            }
        }
    }
}
