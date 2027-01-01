package com.tigerplayer.engine.graphics

import android.app.ActivityManager
import android.content.Context
import android.opengl.GLES30
import android.opengl.GLSurfaceView
import android.util.Log
import javax.microedition.khronos.egl.EGL10
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.egl.EGLDisplay

/**
 * Pure capability and fallback policy for OpenGL ES 3.0 visualizers (issue #603).
 *
 * Budget GPUs such as PowerVR GE8320 (e.g. Samsung Galaxy A04) often reject 16-bit depth +
 * translucent RGBA8888 EGL configs or lack half-float color-renderable FBO extensions.
 */
object GlCapabilityPolicy {

    const val MIN_GLES_30_VERSION = 0x30000
    private const val TAG = "GlCapabilityPolicy"

    data class FboFormatSpec(
        val internalFormat: Int,
        val format: Int,
        val type: Int
    )

    val RGBA_16F = FboFormatSpec(GLES30.GL_RGBA16F, GLES30.GL_RGBA, GLES30.GL_HALF_FLOAT)
    val RGBA_8 = FboFormatSpec(GLES30.GL_RGBA8, GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE)
    val R_16F = FboFormatSpec(GLES30.GL_R16F, GLES30.GL_RED, GLES30.GL_HALF_FLOAT)
    val R_8 = FboFormatSpec(GLES30.GL_R8, GLES30.GL_RED, GLES30.GL_UNSIGNED_BYTE)

    fun isGles30Supported(reqGlEsVersion: Int): Boolean = reqGlEsVersion >= MIN_GLES_30_VERSION

    fun isGles30Supported(context: Context): Boolean {
        return runCatching {
            val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
                ?: return false
            isGles30Supported(am.deviceConfigurationInfo.reqGlEsVersion)
        }.getOrDefault(false)
    }

    /**
     * In OpenGL ES 3.0 core, GL_RGBA16F / GL_R16F textures are filterable with GL_LINEAR,
     * but rendering into them as FBO color attachments requires EXT_color_buffer_float or
     * EXT_color_buffer_half_float.
     */
    fun supportsHalfFloatColorBuffer(extensions: String?): Boolean {
        if (extensions.isNullOrBlank()) return false
        val tokens = extensions.split(' ')
        return tokens.any {
            it == "GL_EXT_color_buffer_float" || it == "GL_EXT_color_buffer_half_float"
        }
    }

    fun selectRgbaFboFormat(extensions: String?): FboFormatSpec {
        return if (supportsHalfFloatColorBuffer(extensions)) RGBA_16F else RGBA_8
    }

    fun selectScalarFboFormat(extensions: String?): FboFormatSpec {
        return if (supportsHalfFloatColorBuffer(extensions)) R_16F else R_8
    }

    fun fallbackFormatFor(format: Int): FboFormatSpec {
        return if (format == GLES30.GL_RED) R_8 else RGBA_8
    }
}

/**
 * Fallback-aware [GLSurfaceView.EGLConfigChooser] that prefers translucent RGBA8888 without an
 * unnecessary depth buffer (fluid/vortex shaders are 2D full-screen quads) and gracefully falls
 * back to simpler configs instead of crashing with `IllegalArgumentException: No config chosen`.
 */
class SafeEglConfigChooser : GLSurfaceView.EGLConfigChooser {

    override fun chooseConfig(egl: EGL10, display: EGLDisplay): EGLConfig {
        val candidates = arrayOf(
            // 1. Preferred: 8-bit RGBA translucent, no depth/stencil (ideal for 2D shaders)
            intArrayOf(
                EGL10.EGL_RED_SIZE, 8,
                EGL10.EGL_GREEN_SIZE, 8,
                EGL10.EGL_BLUE_SIZE, 8,
                EGL10.EGL_ALPHA_SIZE, 8,
                EGL10.EGL_DEPTH_SIZE, 0,
                EGL10.EGL_STENCIL_SIZE, 0,
                EGL10.EGL_RENDERABLE_TYPE, EGL_OPENGL_ES2_BIT,
                EGL10.EGL_NONE
            ),
            // 2. Fallback: 8-bit RGBA with 16-bit depth
            intArrayOf(
                EGL10.EGL_RED_SIZE, 8,
                EGL10.EGL_GREEN_SIZE, 8,
                EGL10.EGL_BLUE_SIZE, 8,
                EGL10.EGL_ALPHA_SIZE, 8,
                EGL10.EGL_DEPTH_SIZE, 16,
                EGL10.EGL_STENCIL_SIZE, 0,
                EGL10.EGL_RENDERABLE_TYPE, EGL_OPENGL_ES2_BIT,
                EGL10.EGL_NONE
            ),
            // 3. Fallback: opaque RGB888
            intArrayOf(
                EGL10.EGL_RED_SIZE, 8,
                EGL10.EGL_GREEN_SIZE, 8,
                EGL10.EGL_BLUE_SIZE, 8,
                EGL10.EGL_RENDERABLE_TYPE, EGL_OPENGL_ES2_BIT,
                EGL10.EGL_NONE
            ),
            // 4. Fallback: RGB565
            intArrayOf(
                EGL10.EGL_RED_SIZE, 5,
                EGL10.EGL_GREEN_SIZE, 6,
                EGL10.EGL_BLUE_SIZE, 5,
                EGL10.EGL_RENDERABLE_TYPE, EGL_OPENGL_ES2_BIT,
                EGL10.EGL_NONE
            ),
            // 5. Last resort: any EGL config supported by display
            intArrayOf(EGL10.EGL_NONE)
        )

        val numConfig = IntArray(1)
        val configs = arrayOfNulls<EGLConfig>(1)
        for (spec in candidates) {
            if (egl.eglChooseConfig(display, spec, configs, 1, numConfig) &&
                numConfig[0] > 0 &&
                configs[0] != null
            ) {
                return configs[0]!!
            }
        }
        Log.e(TAG, "No compatible EGLConfig found on display")
        throw IllegalArgumentException("No compatible EGLConfig found")
    }

    private companion object {
        const val TAG = "SafeEglConfigChooser"
        const val EGL_OPENGL_ES2_BIT = 4
    }
}
