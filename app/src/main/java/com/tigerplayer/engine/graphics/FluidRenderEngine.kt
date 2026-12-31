package com.tigerplayer.engine

import android.content.Context
import android.opengl.EGL14
import android.opengl.EGLContext
import android.opengl.GLES30
import android.opengl.GLSurfaceView
import android.util.Log
import com.tigerplayer.engine.graphics.FrameBuffer
import com.tigerplayer.engine.graphics.GlCapabilityPolicy
import com.tigerplayer.engine.graphics.PingPongBuffer
import com.tigerplayer.engine.graphics.Shader
import com.tigerplayer.engine.graphics.FluidMathUtils
import com.tigerplayer.utils.FluidShaders
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.max

/**
 * Configuration parameters and physical tuning constants for audio-reactive fluid dynamics.
 * Centralizes dissipation rates, vorticity confinement, splat radii, and texture internal formats.
 */
object FluidConfig {
    /** Velocity dissipation rate per frame (closer to 1.0 retains momentum longer). */
    const val VELOCITY_DISSIPATION = 0.990f
    /** Density dissipation rate per frame governing smoke/color fade speed. */
    const val DENSITY_DISSIPATION = 0.992f
    /** Vorticity confinement strength maintaining swirling eddy details. */
    const val VORTICITY_CONFINEMENT = 26.0f

    /** Base radius for bass-reactive fluid splats scaled for screen margin containment. */
    const val BASS_SPLAT_RADIUS_BASE = 0.11f
    /** Scale factor multiplying bass energy to expand splat radius within bounded margins. */
    const val BASS_SPLAT_RADIUS_SCALE = 0.18f
    /** Power scale multiplying bass energy for HDR brightness impact. */
    const val BASS_SPLAT_POWER_SCALE = 12.0f
    /** Base force for rotational swirl injection. */
    const val SWIRL_FORCE_BASE = 6.0f
    /** Scale factor multiplying high-mid energy for rotational force. */
    const val SWIRL_FORCE_SCALE = 16.0f

    /** Bandwidth-optimized internal texture format for scalar simulation fields (R16F). */
    const val SCALAR_INTERNAL_FORMAT = GLES30.GL_R16F
    /** Pixel data format corresponding to scalar fields. */
    const val SCALAR_FORMAT = GLES30.GL_RED
}

/**
 * GPU-accelerated fluid dynamics renderer implementing real-time Navier-Stokes simulations
 * driven by audio frequency band energies.
 *
 * Implements [GLSurfaceView.Renderer] to execute ping-pong advection, diffusion, vorticity,
 * pressure projection, and post-processing bloom effects on OpenGL ES 3.0.
 *
 * @property context Application context injected by Hilt.
 */
@Singleton
open class FluidRenderer @Inject constructor(
    @ApplicationContext private val context: Context
) : GLSurfaceView.Renderer {

    /** Represents a localized touch or audio node force input field. */
    data class NodeField(val x: Float, val y: Float, val intensity: Float)

    /** Internal simulation grid width (power of 2 for GPU texture efficiency). */
    private val simWidth = 128
    /** Internal simulation grid height (power of 2 for GPU texture efficiency). */
    private val simHeight = 128
    /** Current surface viewport width in pixels. */
    private var screenWidth = 0
    /** Current surface viewport height in pixels. */
    private var screenHeight = 0

    /** Active EGL context tracked to detect context loss and avoid stale GL handle reuse. */
    private val currentEglContext = AtomicReference<EGLContext?>(null)
    private val activeOwnerToken = AtomicInteger(0)

    private var _glFailureState: MutableStateFlow<Boolean>? = null
    private val mutableGlFailureState: MutableStateFlow<Boolean>
        get() = _glFailureState ?: MutableStateFlow(false).also { _glFailureState = it }
    val glFailureState: StateFlow<Boolean>
        get() = mutableGlFailureState.asStateFlow()

    @Volatile private var isGlReady = false
    @Volatile private var hasGlFailure = false
    private var rgbaFboSpec = GlCapabilityPolicy.RGBA_16F
    private var scalarFboSpec = GlCapabilityPolicy.R_16F

    // Thread-safe atomic references for asynchronous audio engine inputs
    private var _currentEnergy: AtomicReference<List<Float>>? = null
    private val currentEnergy: AtomicReference<List<Float>>
        get() = _currentEnergy ?: AtomicReference(List(6) { 0f }).also { _currentEnergy = it }

    private var _currentNodes: AtomicReference<List<NodeField>>? = null
    private val currentNodes: AtomicReference<List<NodeField>>
        get() = _currentNodes ?: AtomicReference<List<NodeField>>(emptyList()).also { _currentNodes = it }

    private var _currentTimeline: AtomicReference<Pair<Float, Float>>? = null
    private val currentTimeline: AtomicReference<Pair<Float, Float>>
        get() = _currentTimeline ?: AtomicReference(Pair(0f, 0f)).also { _currentTimeline = it }

    private var _customPalette: AtomicReference<List<FloatArray>?>? = null
    private val customPalette: AtomicReference<List<FloatArray>?>
        get() = _customPalette ?: AtomicReference<List<FloatArray>?>(null).also { _customPalette = it }

    private var _sensitivity: AtomicReference<Float>? = null
    private val sensitivity: AtomicReference<Float>
        get() = _sensitivity ?: AtomicReference(1.0f).also { _sensitivity = it }

    private var _paletteMode: AtomicReference<com.tigerplayer.data.local.VisualizerPaletteMode>? = null
    private val paletteMode: AtomicReference<com.tigerplayer.data.local.VisualizerPaletteMode>
        get() = _paletteMode ?: AtomicReference(com.tigerplayer.data.local.VisualizerPaletteMode.ALBUM_ART).also { _paletteMode = it }

    // Simulation ping-pong and FBO resources
    private var velocityRes: PingPongBuffer? = null
    private var densityRes: PingPongBuffer? = null
    private var pressureRes: PingPongBuffer? = null
    private var divergenceRes: FrameBuffer? = null
    private var curlRes: FrameBuffer? = null

    // Post-processing framebuffers for HDR scene rendering and bloom
    private var sceneRes: FrameBuffer? = null
    private var bloomPrefilterRes: FrameBuffer? = null
    private var bloomPingRes: FrameBuffer? = null
    private var bloomPongRes: FrameBuffer? = null

    // Shader program handles
    private var advectionShader: Shader? = null
    private var curlShader: Shader? = null
    private var vorticityShader: Shader? = null
    private var divergenceShader: Shader? = null
    private var pressureShader: Shader? = null
    private var gradientSubtractShader: Shader? = null
    private var splatShader: Shader? = null
    private var displayShader: Shader? = null
    private var bloomPrefilterShader: Shader? = null
    private var blurShader: Shader? = null
    private var bloomCompositeShader: Shader? = null

    /** Vertex array object ID for full-screen quad rendering. */
    private var quadVao: Int = 0
    /** Vertex buffer object ID for full-screen quad rendering. */
    private var quadVbo: Int = 0
    /** Timestamp of the previous frame in nanoseconds for delta-time calculation. */
    private var lastFrameTime = System.nanoTime()
    /** Monotonically accumulated animation seconds for ambient idle breathing. */
    private var ambientTimeSec = 0f
    /** Consecutive idle / silence frame count for energy decay gating. */
    private var idleFrameCount = 0

    companion object {
        private const val TAG = "FluidRenderer"
        /** Fallback RGB color tokens pre-allocated to prevent render-loop GC churn. */
        private val DEFAULT_C1 = floatArrayOf(0.8f, 0.3f, 0.1f)
        private val DEFAULT_C2 = floatArrayOf(0.6f, 0.15f, 0.9f)
        private val DEFAULT_C3 = floatArrayOf(0.1f, 0.7f, 0.8f)
    }

    /** Registers the active host view token so a detaching stale view cannot release live GPU state. */
    fun registerOwner(token: Int) {
        activeOwnerToken.set(token)
    }

    /** Releases GPU resources only if [token] is still the active owner of this singleton renderer. */
    fun releaseIfOwner(token: Int) {
        if (activeOwnerToken.compareAndSet(token, 0)) {
            release()
        }
    }

    /** Updates the audio frequency band energies driving fluid forces. */
    fun updateEnergyField(bands: List<Float>) { currentEnergy.set(bands) }
    /** Updates interactive node fields. */
    fun updateNodeField(nodes: List<NodeField>) { currentNodes.set(nodes) }
    /** Updates timeline progress and amplitude metrics. */
    fun updateTimelineEnergy(progress: Float, amp: Float) { currentTimeline.set(Pair(progress, amp)) }
    /** Updates custom RGB palette colors extracted from album artwork or themes. */
    fun updatePaletteColors(colors: List<FloatArray>?) { customPalette.set(colors) }
    /** Sets visualizer reaction sensitivity scale (0.5x to 2.0x). */
    fun setSensitivity(scale: Float) { sensitivity.set(scale.coerceIn(0.5f, 2.0f)) }
    /** Sets palette selection mode (ALBUM_ART vs DEFAULT_NEON). */
    fun setPaletteMode(mode: com.tigerplayer.data.local.VisualizerPaletteMode) { paletteMode.set(mode) }

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        val eglContext = EGL14.eglGetCurrentContext()
        val previousContext = currentEglContext.get()
        if (eglContext != null && eglContext != EGL14.EGL_NO_CONTEXT && eglContext == previousContext && isGlReady) {
            return
        }
        if (previousContext != null && previousContext != EGL14.EGL_NO_CONTEXT) {
            // The previous EGLContext was replaced/lost; never call glDelete* with stale handles
            // against the new context (which causes driver crashes on PowerVR/Mali GPUs).
            resetHandlesForLostContext()
        }
        currentEglContext.set(eglContext)
        isGlReady = false
        hasGlFailure = false
        mutableGlFailureState.value = false

        try {
            GLES30.glClearColor(0f, 0f, 0f, 0f)
            GLES30.glDisable(GLES30.GL_DEPTH_TEST)

            val extensions = runCatching { GLES30.glGetString(GLES30.GL_EXTENSIONS) }.getOrNull()
            rgbaFboSpec = GlCapabilityPolicy.selectRgbaFboFormat(extensions)
            scalarFboSpec = GlCapabilityPolicy.selectScalarFboFormat(extensions)

            // Initialize simulation ping-pong buffers and FBOs
            velocityRes = PingPongBuffer(simWidth, simHeight, rgbaFboSpec.internalFormat, rgbaFboSpec.format, rgbaFboSpec.type)
            densityRes = PingPongBuffer(simWidth, simHeight, rgbaFboSpec.internalFormat, rgbaFboSpec.format, rgbaFboSpec.type)
            pressureRes = PingPongBuffer(simWidth, simHeight, scalarFboSpec.internalFormat, scalarFboSpec.format, scalarFboSpec.type)
            divergenceRes = FrameBuffer(simWidth, simHeight, scalarFboSpec.internalFormat, scalarFboSpec.format, scalarFboSpec.type)
            curlRes = FrameBuffer(simWidth, simHeight, scalarFboSpec.internalFormat, scalarFboSpec.format, scalarFboSpec.type)

            val allSimBuffersComplete =
                velocityRes?.isComplete == true &&
                    densityRes?.isComplete == true &&
                    pressureRes?.isComplete == true &&
                    divergenceRes?.isComplete == true &&
                    curlRes?.isComplete == true
            if (!allSimBuffersComplete) {
                throw IllegalStateException("One or more simulation FBOs failed completeness even after 8-bit fallback")
            }

            // Compile and link simulation and post-processing shaders
            advectionShader = Shader(FluidShaders.vert, FluidShaders.advectionFrag)
            curlShader = Shader(FluidShaders.vert, FluidShaders.curlFrag)
            vorticityShader = Shader(FluidShaders.vert, FluidShaders.vorticityFrag)
            divergenceShader = Shader(FluidShaders.vert, FluidShaders.divergenceFrag)
            pressureShader = Shader(FluidShaders.vert, FluidShaders.pressureFrag)
            gradientSubtractShader = Shader(FluidShaders.vert, FluidShaders.gradientSubtractFrag)
            splatShader = Shader(FluidShaders.vert, FluidShaders.splatFrag)
            displayShader = Shader(FluidShaders.vert, FluidShaders.displayFrag)
            bloomPrefilterShader = Shader(FluidShaders.vert, FluidShaders.bloomPrefilterFrag)
            blurShader = Shader(FluidShaders.vert, FluidShaders.blurFrag)
            bloomCompositeShader = Shader(FluidShaders.vert, FluidShaders.bloomCompositeFrag)

            setupQuad()
            if (screenWidth > 0 && screenHeight > 0) {
                rebuildPostFxBuffers(screenWidth, screenHeight)
            }
            lastFrameTime = System.nanoTime()
            isGlReady = true
        } catch (e: RuntimeException) {
            Log.e(TAG, "FluidRenderer initialization failed; disabling GPU visualizer safely", e)
            hasGlFailure = true
            mutableGlFailureState.value = true
            isGlReady = false
            runCatching { release() }
        }
    }

    /** Sets up the vertex array object and vertex buffer object for rendering a full-screen quad. */
    private fun setupQuad() {
        val vao = IntArray(1)
        val vbo = IntArray(1)
        GLES30.glGenVertexArrays(1, vao, 0)
        GLES30.glGenBuffers(1, vbo, 0)
        quadVao = vao[0]
        quadVbo = vbo[0]

        GLES30.glBindVertexArray(quadVao)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, quadVbo)
        val quad = FluidMathUtils.fullScreenQuad
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, quad.capacity() * 4, quad, GLES30.GL_STATIC_DRAW)
        GLES30.glEnableVertexAttribArray(0)
        GLES30.glVertexAttribPointer(0, 2, GLES30.GL_FLOAT, false, 0, 0)
        GLES30.glBindVertexArray(0)
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
        screenWidth = width
        screenHeight = height
        if (!isGlReady || hasGlFailure) return
        try {
            rebuildPostFxBuffers(width, height)
        } catch (e: RuntimeException) {
            Log.e(TAG, "FluidRenderer failed to rebuild post-FX buffers; disabling GPU visualizer safely", e)
            hasGlFailure = true
            mutableGlFailureState.value = true
            isGlReady = false
            runCatching { release() }
        }
    }

    override fun onDrawFrame(gl: GL10?) {
        if (!isGlReady || hasGlFailure) return
        try {
            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
            GLES30.glClearColor(0.0f, 0.0f, 0.0f, 0.0f)
            GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT)

            val currentTime = System.nanoTime()
            val dt = ((currentTime - lastFrameTime) / 1_000_000_000f).coerceIn(0.008f, 0.022f)
            lastFrameTime = currentTime
            ambientTimeSec += dt

            injectForces()
            stepSimulation(dt)
            renderToDisplay()
        } catch (e: RuntimeException) {
            Log.e(TAG, "FluidRenderer draw failure; disabling GPU visualizer safely", e)
            hasGlFailure = true
            mutableGlFailureState.value = true
            isGlReady = false
            runCatching { release() }
        }
    }

    /** Injects audio-reactive forces and density splats into the velocity and density fields. */
    private fun injectForces() {
        val bands = currentEnergy.get()
        val sens = sensitivity.get()
        val pMode = paletteMode.get()

        GLES30.glViewport(0, 0, simWidth, simHeight)
        GLES30.glBindVertexArray(quadVao)

        val timeSec = ambientTimeSec
        val bass = if (bands.isNotEmpty()) ((bands[0] + bands[1]) * 0.5f * sens) else 0f
        val mid = if (bands.size > 3) ((bands[2] + bands[3]) * 0.5f * sens) else 0f
        val treble = if (bands.size > 5) ((bands[4] + bands[5]) * 0.5f * sens) else 0f

        val orbitalAngleA = timeSec * 0.8f
        val orbitalAngleB = timeSec * -0.6f + 2.094f
        val orbitalAngleC = timeSec * 0.5f + 4.188f

        val dynamicRadius = (FluidConfig.BASS_SPLAT_RADIUS_BASE + bass * FluidConfig.BASS_SPLAT_RADIUS_SCALE).coerceIn(0.10f, 0.22f)
        val clampedPower = (bass * FluidConfig.BASS_SPLAT_POWER_SCALE).coerceIn(1.5f, 14.0f)

        val palette = if (pMode == com.tigerplayer.data.local.VisualizerPaletteMode.ALBUM_ART) customPalette.get() else null
        val c1 = palette?.getOrNull(0) ?: DEFAULT_C1
        val c2 = palette?.getOrNull(1) ?: DEFAULT_C2
        val c3 = palette?.getOrNull(2) ?: DEFAULT_C3

        if (bass > 0.02f || mid > 0.02f || treble > 0.02f) {
            idleFrameCount = 0

            // 1. Center-Lower Bass Core (orbital radius 0.07f)
            val bassX = 0.5f + (kotlin.math.cos(orbitalAngleA.toDouble()) * 0.07).toFloat()
            val bassY = 0.5f + (kotlin.math.sin(orbitalAngleA.toDouble()) * 0.07).toFloat()
            applySplat(bassX, bassY, dynamicRadius, c1[0] * clampedPower, c1[1] * clampedPower, c1[2] * clampedPower, true)

            // 2. Mid Frequency Side Splat (orbital radius 0.15f)
            val midX = 0.5f + (kotlin.math.cos(orbitalAngleB.toDouble()) * 0.15).toFloat()
            val midY = 0.5f + (kotlin.math.sin(orbitalAngleB.toDouble()) * 0.15).toFloat()
            val midPower = (mid * 8f).coerceIn(0.8f, 7.0f)
            applySplat(midX, midY, dynamicRadius * 0.85f, c2[0] * midPower, c2[1] * midPower, c2[2] * midPower, true)

            // 3. Treble Edge Splat (orbital radius 0.21f)
            val trebleX = 0.5f + (kotlin.math.cos(orbitalAngleC.toDouble()) * 0.21).toFloat()
            val trebleY = 0.5f + (kotlin.math.sin(orbitalAngleC.toDouble()) * 0.21).toFloat()
            val treblePower = (treble * 6f).coerceIn(0.6f, 5.0f)
            applySplat(trebleX, trebleY, dynamicRadius * 0.7f, c3[0] * treblePower, c3[1] * treblePower, c3[2] * treblePower, true)

            // Centrifugal velocity swirl vectors (angular velocity + radial outward momentum Fc = m*w^2*r)
            val swirlForce = FluidConfig.SWIRL_FORCE_BASE + (mid * FluidConfig.SWIRL_FORCE_SCALE)
            val radBassX = (bassX - 0.5f) * swirlForce * 0.45f
            val radBassY = (bassY - 0.5f) * swirlForce * 0.45f
            val radMidX = (midX - 0.5f) * swirlForce * 0.35f
            val radMidY = (midY - 0.5f) * swirlForce * 0.35f

            applySplat(bassX, bassY, dynamicRadius * 1.3f, swirlForce + radBassX, -swirlForce + radBassY, 0f, false)
            applySplat(midX, midY, dynamicRadius * 1.15f, -swirlForce * 0.7f + radMidX, swirlForce * 0.7f + radMidY, 0f, false)
        } else {
            // Ambient idle breathing swirl distributed across screen
            idleFrameCount = (idleFrameCount + 1).coerceAtMost(600)
            // After ~180 frames (~3s at 60fps), smoothly decay idle swirl energy down to 35%
            val idleDecay = when {
                idleFrameCount < 180 -> 1.0f
                idleFrameCount < 360 -> 1.0f - ((idleFrameCount - 180) / 180f) * 0.65f
                else -> 0.35f
            }

            val ambientCycle = (kotlin.math.sin(timeSec.toDouble() * 0.8) * 0.5 + 0.5).toFloat()
            val ambientX = 0.5f + (kotlin.math.cos(timeSec.toDouble() * 0.5) * 0.14).toFloat()
            val ambientY = 0.5f + (kotlin.math.sin(timeSec.toDouble() * 0.5) * 0.14).toFloat()
            val ambientRadius = FluidConfig.BASS_SPLAT_RADIUS_BASE * (1.1f + ambientCycle * 0.35f)
            val ambientPower = (1.2f + ambientCycle * 1.5f) * idleDecay
            val ambientSwirl = 2.5f * idleDecay

            applySplat(ambientX, ambientY, ambientRadius, c1[0] * ambientPower, c1[1] * ambientPower, c1[2] * ambientPower, true)
            applySplat(1.0f - ambientX, 1.0f - ambientY, ambientRadius * 0.9f, c2[0] * ambientPower, c2[1] * ambientPower, c2[2] * ambientPower, true)
            applySplat(ambientX, ambientY, ambientRadius * 1.25f, ambientSwirl, -ambientSwirl, 0f, false)
        }
        GLES30.glBindVertexArray(0)
    }

    /** Applies a single force or density splat at given normalized coordinates. */
    private fun applySplat(
        x: Float,
        y: Float,
        r: Float,
        rVal: Float,
        gVal: Float,
        bVal: Float,
        isDensity: Boolean
    ) {
        val shader = splatShader ?: return
        shader.use()
        shader.setUniform("uPoint", x, y)
        shader.setUniform("uColor", rVal, gVal, bVal)
        shader.setUniform("uRadius", r)

        val target = if (isDensity) densityRes else velocityRes
        target?.let {
            GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, it.readTexture)
            shader.setUniform("uTarget", 0)

            it.write(shader, false)
            it.swap()
        }
    }

    /** Advances the Navier-Stokes fluid simulation by one time step ([dt]). */
    private fun stepSimulation(dt: Float) {
        val bands = currentEnergy.get()
        val kick = bands.getOrElse(0) { 0f }.coerceIn(0f, 1f)
        val lowEnergy = (bands.getOrElse(0) { 0f } + bands.getOrElse(1) { 0f } + bands.getOrElse(2) { 0f }) / 3f
        val highEnergy = (bands.getOrElse(3) { 0f } + bands.getOrElse(4) { 0f } + bands.getOrElse(5) { 0f }) / 3f
        val expansion = ((lowEnergy - highEnergy) * 0.08f).coerceIn(-0.09f, 0.09f)
        val flowSpeed = (0.90f + lowEnergy * 0.42f + kick * 0.33f).coerceIn(0.75f, 1.75f)
        val turbulence = (0.08f + highEnergy * 0.26f + kick * 0.18f).coerceIn(0.04f, 0.55f)
        val texelX = 1f / simWidth.toFloat()
        val texelY = 1f / simHeight.toFloat()
        val timeSec = ambientTimeSec

        GLES30.glViewport(0, 0, simWidth, simHeight)
        GLES30.glBindVertexArray(quadVao)

        // 1. Advection
        advectionShader?.let { shader ->
            shader.use()
            shader.setUniform("uDt", dt)
            shader.setUniform("uKick", kick)
            shader.setUniform("uExpansion", expansion)
            shader.setUniform("uFlowSpeed", flowSpeed)
            shader.setUniform("uTurbulence", turbulence)
            shader.setUniform("uTime", timeSec)

            bindTexture(0, velocityRes?.readTexture ?: 0)
            shader.setUniform("uVelocity", 0)

            bindTexture(1, velocityRes?.readTexture ?: 0)
            shader.setUniform("uSource", 1)
            shader.setUniform("uDissipation", FluidConfig.VELOCITY_DISSIPATION)
            velocityRes?.write(shader, false)
            velocityRes?.swap()

            bindTexture(0, velocityRes?.readTexture ?: 0)
            bindTexture(1, densityRes?.readTexture ?: 0)
            shader.setUniform("uSource", 1)
            shader.setUniform("uDissipation", FluidConfig.DENSITY_DISSIPATION)
            densityRes?.write(shader, false)
            densityRes?.swap()
        }

        // Curl and Vorticity Confinement
        curlShader?.let { curlS ->
            curlS.use()
            bindTexture(0, velocityRes?.readTexture ?: 0)
            curlS.setUniform("uVelocity", 0)
            curlS.setUniform("uTexelSize", texelX, texelY)
            curlRes?.write(curlS, false)
        }

        vorticityShader?.let { vortS ->
            vortS.use()
            bindTexture(0, velocityRes?.readTexture ?: 0)
            bindTexture(1, curlRes?.texture ?: 0)
            vortS.setUniform("uVelocity", 0)
            vortS.setUniform("uCurl", 1)
            vortS.setUniform("uTexelSize", texelX, texelY)
            vortS.setUniform("uDt", dt)
            vortS.setUniform("uCurlStrength", FluidConfig.VORTICITY_CONFINEMENT * (1f + kick * 0.35f))
            velocityRes?.write(vortS, false)
            velocityRes?.swap()
        }

        // Pressure Projection
        divergenceShader?.let { divS ->
            divS.use()
            bindTexture(0, velocityRes?.readTexture ?: 0)
            divS.setUniform("uVelocity", 0)
            divS.setUniform("uExpansion", expansion)
            divS.setUniform("uTexelSize", texelX, texelY)
            divergenceRes?.write(divS, false)
        }

        pressureShader?.let { presS ->
            presS.use()
            bindTexture(1, divergenceRes?.texture ?: 0)
            presS.setUniform("uDivergence", 1)
            presS.setUniform("uExpansion", expansion)
            presS.setUniform("uTexelSize", texelX, texelY)
            repeat(20) {
                bindTexture(0, pressureRes?.readTexture ?: 0)
                presS.setUniform("uPressure", 0)
                pressureRes?.write(presS, false)
                pressureRes?.swap()
            }
        }

        gradientSubtractShader?.let { gradS ->
            gradS.use()
            bindTexture(0, pressureRes?.readTexture ?: 0)
            bindTexture(1, velocityRes?.readTexture ?: 0)
            gradS.setUniform("uPressure", 0)
            gradS.setUniform("uVelocity", 1)
            gradS.setUniform("uTexelSize", texelX, texelY)
            velocityRes?.write(gradS, false)
            velocityRes?.swap()
        }

        GLES30.glBindVertexArray(0)
    }

    /** Renders the final fluid simulation combined with HDR bloom post-processing to the screen. */
    private fun renderToDisplay() {
        val shader = displayShader ?: return
        val density = densityRes ?: return
        val scene = sceneRes ?: return
        val prefilter = bloomPrefilterRes ?: return
        val bloomA = bloomPingRes ?: return
        val bloomB = bloomPongRes ?: return
        val prefilterShader = bloomPrefilterShader ?: return
        val blur = blurShader ?: return
        val composite = bloomCompositeShader ?: return
        val bands = currentEnergy.get()

        val low0 = bands.getOrElse(0) { 0f }
        val low1 = bands.getOrElse(1) { 0f }
        val low2 = bands.getOrElse(2) { 0f }
        val high0 = bands.getOrElse(3) { 0f }
        val high1 = bands.getOrElse(4) { 0f }
        val high2 = bands.getOrElse(5) { 0f }
        val avgEnergy = (low0 + low1 + low2 + high0 + high1 + high2) / 6f

        GLES30.glBindVertexArray(quadVao)

        // Pass 1: Render density to chromatic HDR scene
        shader.use()
        bindTexture(0, density.readTexture)
        shader.setUniform("uDensity", 0)
        shader.setUniform("uBandsLow", low0, low1, low2)
        shader.setUniform("uBandsHigh", high0, high1, high2)
        scene.write(shader, false)

        // Pass 2: Bright-pass prefilter for bloom
        prefilterShader.use()
        bindTexture(0, scene.texture)
        prefilterShader.setUniform("uSource", 0)
        prefilterShader.setUniform("uThreshold", (0.68f - avgEnergy * 0.2f).coerceIn(0.38f, 0.75f))
        prefilter.write(prefilterShader, false)

        // Pass 3: Separable blur (horizontal and vertical passes)
        blur.use()
        bindTexture(0, prefilter.texture)
        blur.setUniform("uTexture", 0)
        blur.setUniform("uTexelDir", 1.0f / prefilter.width, 0.0f)
        bloomA.write(blur, false)

        blur.use()
        bindTexture(0, bloomA.texture)
        blur.setUniform("uTexture", 0)
        blur.setUniform("uTexelDir", 0.0f, 1.0f / prefilter.height)
        bloomB.write(blur, false)

        // Pass 4: Composite scene and bloom onto the display framebuffer
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
        GLES30.glViewport(0, 0, screenWidth, screenHeight)
        GLES30.glEnable(GLES30.GL_BLEND)
        GLES30.glBlendFunc(GLES30.GL_SRC_ALPHA, GLES30.GL_ONE_MINUS_SRC_ALPHA)

        composite.use()
        bindTexture(0, scene.texture)
        bindTexture(1, bloomB.texture)
        composite.setUniform("uScene", 0)
        composite.setUniform("uBloom", 1)
        composite.setUniform("uBloomStrength", (0.92f + avgEnergy * 1.4f).coerceIn(0.9f, 2.2f))

        GLES30.glDrawArrays(GLES30.GL_TRIANGLE_STRIP, 0, 4)
        GLES30.glDisable(GLES30.GL_BLEND)
        GLES30.glBindVertexArray(0)
    }

    /** Binds a texture ID to the specified texture unit. */
    private fun bindTexture(unit: Int, textureId: Int) {
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0 + unit)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, textureId)
    }

    /** Rebuilds post-processing framebuffers when the surface dimensions change. */
    private fun rebuildPostFxBuffers(width: Int, height: Int) {
        if (width <= 0 || height <= 0) return

        sceneRes?.release()
        bloomPrefilterRes?.release()
        bloomPingRes?.release()
        bloomPongRes?.release()

        sceneRes = FrameBuffer(width, height, rgbaFboSpec.internalFormat, rgbaFboSpec.format, rgbaFboSpec.type)
        val bloomW = max(1, width / 2)
        val bloomH = max(1, height / 2)
        bloomPrefilterRes = FrameBuffer(bloomW, bloomH, rgbaFboSpec.internalFormat, rgbaFboSpec.format, rgbaFboSpec.type)
        bloomPingRes = FrameBuffer(bloomW, bloomH, rgbaFboSpec.internalFormat, rgbaFboSpec.format, rgbaFboSpec.type)
        bloomPongRes = FrameBuffer(bloomW, bloomH, rgbaFboSpec.internalFormat, rgbaFboSpec.format, rgbaFboSpec.type)
    }

    /** Drops references to handles belonging to a lost EGLContext without calling glDelete* on the new context. */
    private fun resetHandlesForLostContext() {
        quadVao = 0
        quadVbo = 0
        velocityRes = null
        densityRes = null
        pressureRes = null
        divergenceRes = null
        curlRes = null
        sceneRes = null
        bloomPrefilterRes = null
        bloomPingRes = null
        bloomPongRes = null
        advectionShader = null
        curlShader = null
        vorticityShader = null
        divergenceShader = null
        pressureShader = null
        gradientSubtractShader = null
        splatShader = null
        displayShader = null
        bloomPrefilterShader = null
        blurShader = null
        bloomCompositeShader = null
        isGlReady = false
    }

    /** Releases all GPU resources, shaders, and FBOs. */
    fun release() {
        isGlReady = false
        if (quadVao != 0) {
            GLES30.glDeleteVertexArrays(1, intArrayOf(quadVao), 0)
            quadVao = 0
        }
        if (quadVbo != 0) {
            GLES30.glDeleteBuffers(1, intArrayOf(quadVbo), 0)
            quadVbo = 0
        }
        velocityRes?.release(); velocityRes = null
        densityRes?.release(); densityRes = null
        pressureRes?.release(); pressureRes = null
        divergenceRes?.release(); divergenceRes = null
        curlRes?.release(); curlRes = null
        sceneRes?.release(); sceneRes = null
        bloomPrefilterRes?.release(); bloomPrefilterRes = null
        bloomPingRes?.release(); bloomPingRes = null
        bloomPongRes?.release(); bloomPongRes = null

        advectionShader?.release(); advectionShader = null
        curlShader?.release(); curlShader = null
        vorticityShader?.release(); vorticityShader = null
        divergenceShader?.release(); divergenceShader = null
        pressureShader?.release(); pressureShader = null
        gradientSubtractShader?.release(); gradientSubtractShader = null
        splatShader?.release(); splatShader = null
        displayShader?.release(); displayShader = null
        bloomPrefilterShader?.release(); bloomPrefilterShader = null
        blurShader?.release(); blurShader = null
        bloomCompositeShader?.release(); bloomCompositeShader = null

        currentEglContext.set(null)
    }
}
