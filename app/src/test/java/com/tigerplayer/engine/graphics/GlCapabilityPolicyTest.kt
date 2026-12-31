package com.tigerplayer.engine.graphics

import android.opengl.GLES30
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GlCapabilityPolicyTest {

    @Test
    fun isGles30Supported_requiresVersion0x30000OrHigher() {
        assertFalse(GlCapabilityPolicy.isGles30Supported(0x20000))
        assertFalse(GlCapabilityPolicy.isGles30Supported(0x2FFFF))
        assertTrue(GlCapabilityPolicy.isGles30Supported(0x30000))
        assertTrue(GlCapabilityPolicy.isGles30Supported(0x30002))
    }

    @Test
    fun supportsHalfFloatColorBuffer_detectsRequiredExtensions() {
        assertFalse(GlCapabilityPolicy.supportsHalfFloatColorBuffer(null))
        assertFalse(GlCapabilityPolicy.supportsHalfFloatColorBuffer(""))
        // PowerVR GE8320 style extension list without half-float color-renderable support
        assertFalse(
            GlCapabilityPolicy.supportsHalfFloatColorBuffer(
                "GL_OES_EGL_image GL_OES_texture_half_float_linear GL_EXT_discard_framebuffer"
            )
        )
        assertTrue(
            GlCapabilityPolicy.supportsHalfFloatColorBuffer(
                "GL_OES_EGL_image GL_EXT_color_buffer_half_float GL_EXT_texture_filter_anisotropic"
            )
        )
        assertTrue(
            GlCapabilityPolicy.supportsHalfFloatColorBuffer(
                "GL_OES_EGL_image GL_EXT_color_buffer_float"
            )
        )
    }

    @Test
    fun selectFboFormats_fallsBackTo8BitWhenHalfFloatUnsupported() {
        val powerVrExtensions = "GL_OES_EGL_image GL_IMG_texture_compression_pvrtc"
        assertEquals(GlCapabilityPolicy.RGBA_8, GlCapabilityPolicy.selectRgbaFboFormat(powerVrExtensions))
        assertEquals(GlCapabilityPolicy.R_8, GlCapabilityPolicy.selectScalarFboFormat(powerVrExtensions))

        val adrenoExtensions = "GL_OES_EGL_image GL_EXT_color_buffer_float"
        assertEquals(GlCapabilityPolicy.RGBA_16F, GlCapabilityPolicy.selectRgbaFboFormat(adrenoExtensions))
        assertEquals(GlCapabilityPolicy.R_16F, GlCapabilityPolicy.selectScalarFboFormat(adrenoExtensions))
    }

    @Test
    fun fallbackFormatFor_returnsMatching8BitFormat() {
        assertEquals(GlCapabilityPolicy.R_8, GlCapabilityPolicy.fallbackFormatFor(GLES30.GL_RED))
        assertEquals(GlCapabilityPolicy.RGBA_8, GlCapabilityPolicy.fallbackFormatFor(GLES30.GL_RGBA))
    }
}
