package com.tigerplayer.engine

import android.content.Context
import android.graphics.PixelFormat
import android.opengl.GLSurfaceView
import android.util.AttributeSet
import android.util.Log
import com.tigerplayer.engine.graphics.GlCapabilityPolicy
import com.tigerplayer.engine.graphics.SafeEglConfigChooser

/**
 * A specialized [GLSurfaceView] configured for hole-punching transparency and BLASTBufferQueue lifecycles,
 * hosting the real-time audio-reactive fluid visualizer surface.
 *
 * Configures an OpenGL ES 3.0 context with fallback-aware EGL config selection and safe lifecycle teardown.
 */
class FluidVortexView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : GLSurfaceView(context, attrs) {

    private var renderer: FluidRenderer? = null
    private val ownerToken: Int = System.identityHashCode(this)
    private val gles30Supported: Boolean = GlCapabilityPolicy.isGles30Supported(context)

    init {
        if (gles30Supported) {
            setEGLContextClientVersion(3)
            setEGLConfigChooser(SafeEglConfigChooser())
            // Ensure surface sits behind UI elements while maintaining media overlay layer support
            setZOrderMediaOverlay(true)
            holder.setFormat(PixelFormat.TRANSLUCENT)
        } else {
            Log.w(TAG, "OpenGL ES 3.0 not supported; FluidVortexView will remain inert")
        }
    }

    /**
     * Attaches and initializes the [FluidRenderer] for continuous physics advection rendering.
     *
     * @param renderer The [FluidRenderer] instance to render into this surface.
     */
    fun setFluidRenderer(renderer: FluidRenderer) {
        if (!gles30Supported || this.renderer != null) return
        this.renderer = renderer
        renderer.registerOwner(ownerToken)
        setRenderer(renderer)
        // Physics advection requires continuous 60fps rendering
        renderMode = RENDERMODE_CONTINUOUSLY
    }

    /**
     * Toggles whether the physics advection runs continuously or is paused to save GPU resources.
     */
    fun setRenderingActive(active: Boolean) {
        if (!gles30Supported || renderer == null) return
        renderMode = if (active) {
            RENDERMODE_CONTINUOUSLY
        } else {
            RENDERMODE_WHEN_DIRTY
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (gles30Supported) {
            // Re-enforce translucent surface format in case Android resets it on attach
            holder.setFormat(PixelFormat.TRANSLUCENT)
        }
    }

    override fun onDetachedFromWindow() {
        // Release GPU textures and FBO resources on the EGL render thread context only if still owned
        val r = renderer
        if (r != null && gles30Supported) {
            runCatching {
                queueEvent {
                    r.releaseIfOwner(ownerToken)
                }
            }
            renderer = null
        }
        super.onDetachedFromWindow()
    }

    private companion object {
        const val TAG = "FluidVortexView"
    }
}
