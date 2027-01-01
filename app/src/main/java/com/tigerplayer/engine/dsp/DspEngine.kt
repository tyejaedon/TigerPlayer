package com.tigerplayer.engine

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import androidx.core.content.ContextCompat
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import androidx.media3.common.util.UnstableApi
import com.tigerplayer.data.local.CrossfeedPreset
import com.tigerplayer.data.local.ReplayGainMode
import com.tigerplayer.utils.BiquadDesigner
import dagger.hilt.android.qualifiers.ApplicationContext
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.atomic.AtomicInteger
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.*



/**
 * 🎛️ High-Performance Adaptive DSP Engine
 *
 * AndroidX Media3 [AudioProcessor] pipeline executing real-time studio-grade audio processing:
 * 1. Headphone Mid/Side stereo widening.
 * 2. Parametric Equalizer via Cytotoxic State Variable Filters (SVF).
 * 3. Acoustic Environment modeling (Studio Bypass, Vinyl Warmth with Wow/LFO, Concert Hall Schroeder Reverb).
 * 4. Prism 3-stem isolator (Linkwitz-Riley 4th order crossovers separating Vocals, Beats, and Instruments).
 * 5. Sample-rate aware zero-latency true-peak limiter and AGC prevent clipping.
 * 6. Real-time 6-band bandpass/FFT spectral analysis emitting [AudioReactiveFrame] via StateFlow.
 *
 * @param context Application context used for querying hardware audio output routes.
 */
@UnstableApi
@Singleton
class AdaptiveDspEngine @Inject constructor(
    @ApplicationContext private val context: Context
) : AudioProcessor {

    companion object {
        private const val TRUE_PEAK_THRESHOLD = 1.0f
        private const val SOFT_KNEE_START = 0.90f // -0.91 dBFS knee for C1-continuous transient safety ceiling
        @Deprecated("Replaced with transparent true-peak ceiling at 1.0f (0.0 dBFS)", ReplaceWith("TRUE_PEAK_THRESHOLD"))
        private const val LIMITER_THRESHOLD = 1.0f
        private const val LIMITER_ATTACK_SEC = 0.0008f // ~0.8ms settling attack
        private const val LIMITER_RELEASE_SEC = 0.150f // 150ms release prevents <60 Hz bass modulation distortion
        private const val REPLAY_GAIN_RAMP_SEC = 0.005f // 5ms slew-rate ramp for click-free ReplayGain transitions
        private const val AUTO_MAKEUP_RAMP_SEC = 0.008f // 8ms slew-rate ramp matched to SVF coefficient smoothing
        private const val USER_PREAMP_RAMP_SEC = 0.008f // 8ms slew-rate ramp for click-free preamp trim adjustments
    }

    @Volatile private var isActive = false
    @Volatile private var isConfigured = false
    private var inputEnded = false
    @Volatile private var autoMakeupGain = 1.0f
    private val autoMakeupTargetBits = AtomicInteger(java.lang.Float.floatToRawIntBits(1.0f))
    private var currentAutoMakeupGain = 1.0f
    @Volatile private var effectiveAutoMakeupDb = 0.0f
    @Volatile private var userPreampDb = 0.0f
    private val userPreampTargetBits = AtomicInteger(java.lang.Float.floatToRawIntBits(1.0f))
    private var currentUserPreampGain = 1.0f
    private val replayGainTargetBits = AtomicInteger(java.lang.Float.floatToRawIntBits(1.0f))
    private var currentReplayGain = 1.0f
    @Volatile private var replayGainMode = ReplayGainMode.SMART
    @Volatile private var replayGainPreampDb = 0.0f
    @Volatile private var replayGainPreventClipping = true
    @Volatile private var replayGainTrackDb: Double? = null
    @Volatile private var replayGainAlbumDb: Double? = null
    @Volatile private var replayGainTrackPeak: Double? = null
    @Volatile private var replayGainAlbumPeak: Double? = null
    @Volatile private var isSequentialAlbumPlay = false
    @Volatile private var isBitPerfect = false
    @Volatile private var isLosslessStream = false
    @Volatile private var hasPositiveEqBoost = false
    @Volatile private var compositePeakDb = 0.0f
    @Volatile private var activeEqBandCount = 0
    @Volatile private var inputCodecLabel = ""
    @Volatile private var inputBitrateKbps = 0
    @Volatile private var outputRouteLabel = "Built-in Speaker"
    @Volatile private var isDirectOutputActive = false
    @Volatile private var isOffloadActive = false
    @Volatile private var isFloatOutputDisabledForHal = false

    private val _signalPathState = MutableStateFlow(SignalPathState())
    /** StateFlow emitting live signal-path telemetry (format, DSP mode, output route). */
    val signalPathState: StateFlow<SignalPathState> = _signalPathState.asStateFlow()

    private val _autoEqParseWarnings = MutableStateFlow<List<String>>(emptyList())
    /** Per-line diagnostic warnings emitted when parsing an AutoEq PEQ profile (issue #73). */
    val autoEqParseWarnings: StateFlow<List<String>> = _autoEqParseWarnings.asStateFlow()

    fun setAutoEqParseWarnings(warnings: List<String>) {
        _autoEqParseWarnings.value = warnings
    }

    private var buffer: ByteBuffer = AudioProcessor.EMPTY_BUFFER
    private var outputBuffer: ByteBuffer = AudioProcessor.EMPTY_BUFFER

    @Volatile private var inputAudioFormat = AudioFormat.NOT_SET
    @Volatile private var outputAudioFormat = AudioFormat.NOT_SET
    @Volatile private var lastInputFormat = AudioFormat.NOT_SET

    @Volatile private var activeFilters: List<StateVariableFilter> = emptyList()
    @Volatile private var deviceCompensationFilters: List<StateVariableFilter> = emptyList()
    @Volatile private var deviceCompensationNodes: List<AcousticNode> = emptyList()

    private var ditherSeedL = 0x5A3C9E17
    private var ditherSeedR = 0x3C6EF372

    private var isHeadphones = false
    private var agcEnvelope = 0f
    private var agcAttackCoef = 0.01f
    private var agcReleaseCoef = 0.00005f

    @Volatile private var pendingNodes: List<AcousticNode> = emptyList()
    @Volatile private var acousticEnvironmentMode: AcousticEnvironmentMode = AcousticEnvironmentMode.STUDIO
    @Volatile private var crossfeedPreset: CrossfeedPreset = CrossfeedPreset.OFF
    @Volatile private var isBuiltInSpeakerOutput: Boolean = false
    private val _isBuiltInSpeakerOutputFlow = MutableStateFlow(false)
    /** StateFlow indicating whether audio output is currently routed solely to built-in speakers. */
    val isBuiltInSpeakerOutputFlow: StateFlow<Boolean> = _isBuiltInSpeakerOutputFlow.asStateFlow()
    private val crossfeedProcessor = BinauralCrossfeedProcessor()
    @Volatile private var prismMode: PrismMode = PrismMode.BYPASS
    @Volatile private var prismTargetMix = PrismMixLevels()
    @Volatile private var spectralAnalysisMode: SpectralAnalysisMode = SpectralAnalysisMode.FFT

    private var prismCurrentVocals = 1f
    private var prismCurrentBeats = 1f
    private var prismCurrentInstruments = 1f
    private val prismIsolator = PrismIsolator()

    private val _audioReactiveFrame = MutableStateFlow(AudioReactiveFrame())
    /** StateFlow emitting real-time audio spectral dynamics for visualizer consumption. */
    val audioReactiveFrame: StateFlow<AudioReactiveFrame> = _audioReactiveFrame.asStateFlow()

    private var vinylNoiseSeedL = 0x13579BDF
    private var vinylNoiseSeedR = 0x2468ACE0
    private var vinylNoiseLpL = 0f
    private var vinylNoiseLpR = 0f
    private var vinylRumblePhase = 0f
    private var vinylSignalEnvelope = 0f
    private var vinylOutL = 0f
    private var vinylOutR = 0f
    private val hallProcessor = SchroederHallProcessor()

    // VINYL WOW LFO (~0.55 Hz rotation, ~33 1/3 RPM)
    private var vinylWowPhase = 0f
    private val vinylWowFreq = 0.55f
    private val vinylWowBufferL = FloatArray(1024)
    private val vinylWowBufferR = FloatArray(1024)
    private var vinylWowIndex = 0

    // VINYL RIAA SHELF (SVF)
    private val vinylShelf = StateVariableFilter(FilterType.LOW_SHELF, 44100, 350f, 2.5f, 0.5f)

    // Real-time 6-band analyzer (band-pass filter bank).
    private val spectralBandCenters = floatArrayOf(60f, 250f, 1_000f, 2_500f, 6_000f, 12_000f)
    private val spectralBandQ = floatArrayOf(1.1f, 1.2f, 1.35f, 1.45f, 1.6f, 1.8f)
    private val spectralBandFilters = Array(6) { MonoBiquad() }
    private val spectralBandAccumulators = FloatArray(6)
    private val spectralBandNormalization = FloatArray(6) { 0.04f }
    private val fftSpectralAnalyzer = FftSpectralAnalyzer(windowSize = 1024)

    private var prevEnergy = 0f
    private val rawBandEnergies = FloatArray(6)
    private val normalizedBandEnergies = FloatArray(6)
    private var analysisFrameCounter = 0
    private var energyAccumulator = 0f
    private var analysisCostMicrosSmoothed = 0f

    @Volatile private var isAppInForeground = true
    @Volatile private var hasActiveVisualizer = false
    @Volatile private var hasActiveHaptics = false
    @Volatile private var isSpectralAnalysisActive = false

    private val processLifecycleObserver = object : DefaultLifecycleObserver {
        override fun onStart(owner: LifecycleOwner) {
            isAppInForeground = true
            updateSpectralAnalysisState()
        }

        override fun onStop(owner: LifecycleOwner) {
            isAppInForeground = false
            updateSpectralAnalysisState()
        }
    }

    init {
        try {
            ContextCompat.getMainExecutor(context).execute {
                ProcessLifecycleOwner.get().lifecycle.addObserver(processLifecycleObserver)
            }
        } catch (_: Exception) {
            // JVM unit test fallback where ProcessLifecycleOwner is not initialized
        }
    }

    /**
     * Toggles whether audio-reactive visualizers are actively displayed on screen.
     * When false or when the app is backgrounded, spectral FFT analysis is bypassed to conserve CPU and battery.
     */
    fun setVisualizerActive(active: Boolean) {
        hasActiveVisualizer = active
        updateSpectralAnalysisState()
    }

    /**
     * Toggles whether audio-reactive haptics on the active full player need spectral frames.
     */
    fun setHapticsAnalysisActive(active: Boolean) {
        hasActiveHaptics = active
        updateSpectralAnalysisState()
    }

    /**
     * Directly controls whether spectral FFT analysis and audio-reactive frame emissions are active.
     */
    fun setSpectralAnalysisActive(active: Boolean) {
        if (isSpectralAnalysisActive != active) {
            isSpectralAnalysisActive = active
            _spectralAnalysisActiveFlow.value = active
            if (!active) {
                fftSpectralAnalyzer.reset()
                analysisFrameCounter = 0
                energyAccumulator = 0f
                spectralBandAccumulators.fill(0f)
                _audioReactiveFrame.value = AudioReactiveFrame()
            }
            publishSignalPathState()
        }
    }

    fun isSpectralAnalysisActive(): Boolean = isSpectralAnalysisActive

    private val _spectralAnalysisActiveFlow = MutableStateFlow(isSpectralAnalysisActive)
    val spectralAnalysisActiveFlow: StateFlow<Boolean> = _spectralAnalysisActiveFlow.asStateFlow()

    private fun updateSpectralAnalysisState() {
        val shouldRun = isAppInForeground && (hasActiveVisualizer || hasActiveHaptics)
        setSpectralAnalysisActive(shouldRun)
    }

    /**
     * Clamps float value [v] into range [0.0, 1.0].
     *
     * @param v Raw float value.
     * @return Clamped float in [0.0, 1.0].
     */
    private fun clamp01(v: Float): Float = v.coerceIn(0f, 1f)

    /**
     * Generates white noise sample for Left channel using a fast linear congruential pseudo-random generator.
     *
     * @return Pseudo-random float sample in range [-1.0, 1.0].
     */
    private fun nextNoiseL(): Float {
        vinylNoiseSeedL = vinylNoiseSeedL * 1664525 + 1013904223
        val normalized = ((vinylNoiseSeedL ushr 8) and 0x00FFFFFF) / 16777215f
        return normalized * 2f - 1f
    }

    /**
     * Generates white noise sample for Right channel using a separate PRNG seed for stereo decorrelation.
     *
     * @return Pseudo-random float sample in range [-1.0, 1.0].
     */
    private fun nextNoiseR(): Float {
        vinylNoiseSeedR = vinylNoiseSeedR * 1664525 + 1013904223
        val normalized = ((vinylNoiseSeedR ushr 8) and 0x00FFFFFF) / 16777215f
        return normalized * 2f - 1f
    }

    private fun nextDitherLsbL(): Float {
        ditherSeedL = ditherSeedL * 1664525 + 1013904223
        val r1 = ((ditherSeedL ushr 8) and 0x00FFFFFF) / 16777215f
        ditherSeedL = ditherSeedL * 1664525 + 1013904223
        val r2 = ((ditherSeedL ushr 8) and 0x00FFFFFF) / 16777215f
        return r1 - r2
    }

    private fun nextDitherLsbR(): Float {
        ditherSeedR = ditherSeedR * 1664525 + 1013904223
        val r1 = ((ditherSeedR ushr 8) and 0x00FFFFFF) / 16777215f
        ditherSeedR = ditherSeedR * 1664525 + 1013904223
        val r2 = ((ditherSeedR ushr 8) and 0x00FFFFFF) / 16777215f
        return r1 - r2
    }

    /**
     * C1-continuous soft-knee safety ceiling mapping [0.90, +inf) asymptotically into [0.90, 1.0).
     * Strictly linear (zero harmonic coloration) for |x| <= 0.90 (-0.91 dBFS).
     */
    private fun softLimitSample(x: Float): Float {
        val ax = abs(x)
        if (ax <= SOFT_KNEE_START) return x
        val kneeWidth = 1.0f - SOFT_KNEE_START
        val excess = (ax - SOFT_KNEE_START) / kneeWidth
        val shaped = SOFT_KNEE_START + kneeWidth * tanh(excess)
        return if (x >= 0f) shaped else -shaped
    }

    private fun getTargetAutoMakeupGain(): Float =
        java.lang.Float.intBitsToFloat(autoMakeupTargetBits.get())

    private fun getTargetUserPreampGain(): Float =
        java.lang.Float.intBitsToFloat(userPreampTargetBits.get())

    /**
     * Smooth, continuous cubic soft saturator with continuous first derivative:
     * f(x) = x - x^3 / 6.75 for |x| <= 1.5, smoothly saturated to sgn(x) * 1.0.
     * Guaranteed zero foldback and no step discontinuities at the saturation boundary.
     *
     * @param x Input drive sample.
     * @return Saturated output sample.
     */
    private fun softSaturate(x: Float): Float {
        val clamped = x.coerceIn(-1.5f, 1.5f)
        return clamped - (clamped * clamped * clamped) / 6.75f
    }

    /**
     * Applies analog vinyl record characteristics:
     * 1. 0.55 Hz wow LFO (sample-rate aware ~2-3 cents pitch modulation with glitch-free fractional interpolation).
     * 2. Continuous soft saturation non-linearity adding subtle 2nd and 3rd harmonics.
     * 3. Spatially decorrelated vinyl surface noise, low-frequency rumble, and dynamic silence gating.
     * 4. RIAA low-shelf warmth filter (+2.5 dB at 350 Hz) with -2.5 dB pre-attenuation auto-headroom.
     * Writes into pre-allocated [vinylOutL] and [vinylOutR] fields to avoid per-sample allocations.
     *
     * @param sampleL Left channel input sample.
     * @param sampleR Right channel input sample.
     * @param channels Channel count (1 for Mono, 2 for Stereo).
     * @param sampleRate Current sampling rate in Hz.
     */
    private fun applyVinylWarmth(sampleL: Float, sampleR: Float, channels: Int, sampleRate: Int) {
        // 1. WOW LFO (Continuous Fractional Delay Pitch Modulation)
        vinylWowPhase += (2f * PI.toFloat() * vinylWowFreq) / sampleRate.toFloat()
        if (vinylWowPhase > 2f * PI.toFloat()) vinylWowPhase -= 2f * PI.toFloat()

        // Scaled to produce ~2-3 cents of authentic analog wow (~0.15% frequency shift)
        val wowExcursion = (sampleRate * 0.000433f).coerceIn(8f, 32f)
        val delay = 48.0f + sin(vinylWowPhase) * wowExcursion

        vinylWowBufferL[vinylWowIndex] = sampleL
        vinylWowBufferR[vinylWowIndex] = if (channels == 2) sampleR else sampleL

        val delayInt = delay.toInt()
        val frac = delay - delayInt.toFloat()

        val idx0 = (vinylWowIndex - delayInt + 1024) and 1023
        val idx1 = (idx0 - 1 + 1024) and 1023

        val wowL = vinylWowBufferL[idx0] * (1f - frac) + vinylWowBufferL[idx1] * frac
        val wowR = if (channels == 2) {
            vinylWowBufferR[idx0] * (1f - frac) + vinylWowBufferR[idx1] * frac
        } else {
            wowL
        }
        vinylWowIndex = (vinylWowIndex + 1) and 1023

        // 2. ANALOG SATURATION (Continuous 2nd/3rd Harmonic Warmth)
        val drive = 1.08f
        val drivenL = wowL * drive
        val drivenR = wowR * drive
        // Slight quadratic bias introduces musical 2nd harmonic warmth alongside cubic 3rd harmonic
        val satL = softSaturate(drivenL + 0.03f * drivenL * drivenL)
        val satR = softSaturate(drivenR + 0.03f * drivenR * drivenR)

        // 3. STEREO DECORRELATED SURFACE NOISE & RUMBLE WITH SILENCE GATING
        val inMag = max(abs(sampleL), abs(sampleR))
        vinylSignalEnvelope += (inMag - vinylSignalEnvelope) * 0.002f
        val gate = (vinylSignalEnvelope * 30f).coerceIn(0f, 1f)

        // Low-pass filtered surface texture (soft broadband warmth instead of harsh static)
        vinylNoiseLpL += (nextNoiseL() * 0.0006f - vinylNoiseLpL) * 0.15f
        vinylNoiseLpR += (nextNoiseR() * 0.0006f - vinylNoiseLpR) * 0.15f

        // Turntable platter rumble (~28 Hz)
        vinylRumblePhase += (2f * PI.toFloat() * 28f) / sampleRate.toFloat()
        if (vinylRumblePhase > 2f * PI.toFloat()) vinylRumblePhase -= 2f * PI.toFloat()
        val rumble = sin(vinylRumblePhase) * 0.0003f

        val noiseL = (vinylNoiseLpL + rumble) * gate
        val noiseR = (vinylNoiseLpR - rumble * 0.5f) * gate

        // 4. MIX & RIAA LOW-SHELF WITH HEADROOM PRE-ATTENUATION
        // Pre-attenuate by -2.5 dB (~0.75f) to accommodate the +2.5 dB shelf boost without clipping
        val headroom = 0.75f
        val mixL = (wowL * 0.85f + satL * 0.15f + noiseL) * headroom
        val mixR = (wowR * 0.85f + satR * 0.15f + noiseR) * headroom

        vinylOutL = vinylShelf.process(mixL, 0)
        vinylOutR = if (channels == 2) vinylShelf.process(mixR, 1) else vinylOutL
    }

    init {
        detectAndApplyDeviceProfile()
    }

    /**
     * Inspects active output audio routes (built-in speaker, Bluetooth A2DP, wired headphones,
     * USB DACs, and Samsung Galaxy Buds) and dynamically configures device compensation filters.
     */
    fun detectAndApplyDeviceProfile() {
        val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
        val devices = audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS) ?: emptyArray()
        val activeDevices = resolveActiveMediaOutputDevices(audioManager, devices)

        isBuiltInSpeakerOutput = detectBuiltInSpeakerOutput(activeDevices, devices)
        _isBuiltInSpeakerOutputFlow.value = isBuiltInSpeakerOutput

        val hasWiredOrUsbRoute = activeDevices.any { isWiredOrUsbHeadphoneDevice(it.type) }
        val isBluetoothHeadphoneRoute = activeDevices.any { isBluetoothHeadphoneDevice(it.type) }

        isHeadphones = hasWiredOrUsbRoute || isBluetoothHeadphoneRoute

        val sampleRate = getSampleRate()
        updateLimiterCoefficients(sampleRate)

        // Built-in speaker uses a softened, fatigue-free clarity lift accounted in auto-headroom.
        // Bluetooth stays neutral (no hidden +2.5 dB 12 kHz boost accentuating A2DP hiss/sibilance).
        val newDeviceNodes = if (isBuiltInSpeakerOutput) {
            listOf(
                AcousticNode("dev_spk_low", "Speaker Low Cut", FilterType.LOW_SHELF, 150f, -6f, 0.707f),
                AcousticNode("dev_spk_mid", "Speaker Clarity", FilterType.PEAKING, 2800f, 1.5f, 0.707f)
            )
        } else {
            emptyList()
        }

        deviceCompensationNodes = newDeviceNodes
        deviceCompensationFilters = newDeviceNodes.map { node ->
            StateVariableFilter(node.filterType, sampleRate, node.frequency, node.gainDb, node.qFactor)
        }
        outputRouteLabel = resolveOutputRouteLabel(activeDevices, isBuiltInSpeakerOutput)
        recomputeAutoMakeupGain()
        publishSignalPathState()
    }

    private fun resolveActiveMediaOutputDevices(
        audioManager: AudioManager,
        allOutputs: Array<AudioDeviceInfo>
    ): Array<AudioDeviceInfo> {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val routed = runCatching {
                val attrs = AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build()
                audioManager.getAudioDevicesForAttributes(attrs)
            }.getOrNull()
            if (!routed.isNullOrEmpty()) {
                return routed.toTypedArray()
            }
        }
        return allOutputs
    }

    private fun isWiredOrUsbHeadphoneDevice(type: Int): Boolean {
        return type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES ||
            type == AudioDeviceInfo.TYPE_WIRED_HEADSET ||
            type == AudioDeviceInfo.TYPE_USB_HEADSET ||
            type == AudioDeviceInfo.TYPE_USB_DEVICE ||
            type == AudioDeviceInfo.TYPE_USB_ACCESSORY ||
            type == AudioDeviceInfo.TYPE_LINE_ANALOG ||
            type == AudioDeviceInfo.TYPE_LINE_DIGITAL ||
            type == AudioDeviceInfo.TYPE_AUX_LINE
    }

    private fun isBluetoothAudioDevice(type: Int): Boolean {
        return type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP ||
            type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO ||
            (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                (type == AudioDeviceInfo.TYPE_BLE_HEADSET ||
                    type == AudioDeviceInfo.TYPE_BLE_SPEAKER))
    }

    private fun isBluetoothHeadphoneDevice(type: Int): Boolean {
        return type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP ||
            type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO ||
            (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                type == AudioDeviceInfo.TYPE_BLE_HEADSET)
    }

    private fun resolveOutputRouteLabel(
        devices: Array<AudioDeviceInfo>,
        builtInSpeakerOnly: Boolean
    ): String {
        if (devices.any {
                it.type == AudioDeviceInfo.TYPE_USB_DEVICE ||
                    it.type == AudioDeviceInfo.TYPE_USB_HEADSET ||
                    it.type == AudioDeviceInfo.TYPE_USB_ACCESSORY
            }
        ) {
            return "USB DAC"
        }
        if (devices.any {
                it.type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES ||
                    it.type == AudioDeviceInfo.TYPE_WIRED_HEADSET ||
                    it.type == AudioDeviceInfo.TYPE_LINE_ANALOG ||
                    it.type == AudioDeviceInfo.TYPE_LINE_DIGITAL ||
                    it.type == AudioDeviceInfo.TYPE_AUX_LINE
            }
        ) {
            return "Wired Headphones"
        }
        if (devices.any { isBluetoothAudioDevice(it.type) }) {
            return "Bluetooth"
        }
        return if (builtInSpeakerOnly) "Built-in Speaker" else "Audio Output"
    }

    private fun isSpeakerLikeDevice(type: Int): Boolean {
        return type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER ||
            (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER_SAFE)
    }

    private fun detectBuiltInSpeakerOutput(
        activeDevices: Array<AudioDeviceInfo>,
        allOutputs: Array<AudioDeviceInfo>
    ): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && activeDevices !== allOutputs) {
            return activeDevices.all { isSpeakerLikeDevice(it.type) }
        }

        val hasExternalRoute = allOutputs.any { device ->
            isWiredOrUsbHeadphoneDevice(device.type) ||
                isBluetoothAudioDevice(device.type) ||
                device.type == AudioDeviceInfo.TYPE_HEARING_AID
        }
        val hasBuiltInSpeaker = allOutputs.any { isSpeakerLikeDevice(it.type) }
        return hasBuiltInSpeaker && !hasExternalRoute
    }

    /**
     * Recalculates sample-rate aware attack and release coefficients for true-peak look-ahead limiter.
     */
    private fun updateLimiterCoefficients(sampleRate: Int) {
        val rate = sampleRate.coerceAtLeast(8000)
        agcAttackCoef = 1f - exp(-1f / (rate * LIMITER_ATTACK_SEC))
        agcReleaseCoef = 1f - exp(-1f / (rate * LIMITER_RELEASE_SEC))
    }

    private fun getTargetReplayGain(): Float =
        java.lang.Float.intBitsToFloat(replayGainTargetBits.get())

    /**
     * Determines whether digital overs exceeding 0 dBFS (1.0f) are physically imminent due to positive
     * EQ boosts, reverb tail summing, stem boosting, or positive ReplayGain scaling.
     */
    private fun isDigitalOverImminent(): Boolean {
        return hasPositiveEqBoost ||
            acousticEnvironmentMode == AcousticEnvironmentMode.CONCERT_HALL ||
            isCrossfeedEffectivelyActive() ||
            (prismMode == PrismMode.ISOLATION && (prismTargetMix.vocals > 1.0f || prismTargetMix.beats > 1.0f || prismTargetMix.instruments > 1.0f)) ||
            getTargetReplayGain() > 1.001f ||
            currentReplayGain > 1.001f
    }

    /**
     * Enables or disables lossless stream mode (FLAC, ALAC, WAV, AIFF, and 24-bit/32-bit Float PCM).
     * When active and EQ bands have zero or negative boost, dynamic AGC gain reduction is completely bypassed.
     */
    fun setIsLosslessStream(isLossless: Boolean) {
        this.isLosslessStream = isLossless
        publishSignalPathState()
    }

    /** Updates input stream codec label, lossless flag, and optional bitrate for signal-path telemetry. */
    fun setInputStreamInfo(codec: String, isLossless: Boolean, bitrateKbps: Int = 0) {
        this.inputCodecLabel = codec
        this.isLosslessStream = isLossless
        this.inputBitrateKbps = bitrateKbps.coerceAtLeast(0)
        publishSignalPathState()
    }

    /** Updates output sink route label, direct PCM status, offload state, and HAL float workaround flag for telemetry. */
    fun updateOutputRouteState(
        routeLabel: String,
        isDirectOutput: Boolean,
        isOffloadActive: Boolean,
        isFloatOutputDisabledForHal: Boolean = this.isFloatOutputDisabledForHal
    ) {
        if (routeLabel.isNotBlank()) {
            this.outputRouteLabel = routeLabel
        }
        this.isDirectOutputActive = isDirectOutput
        this.isOffloadActive = isOffloadActive
        this.isFloatOutputDisabledForHal = isFloatOutputDisabledForHal
        publishSignalPathState()
    }

    /** Returns whether the current stream is flagged as lossless audio. */
    fun isLosslessStream(): Boolean = isLosslessStream

    /** Updates bit-perfect DSP bypass state. */
    fun setBitPerfect(enabled: Boolean) {
        this.isBitPerfect = enabled
        recalculateReplayGain()
    }

    /** Returns whether bit-perfect DSP bypass is active. */
    fun isBitPerfect(): Boolean = isBitPerfect

    /** Returns true if applying [nodes] would leave the processor in bit-perfect bypass mode. */
    fun wouldBypassWithNodes(nodes: List<AcousticNode>): Boolean = shouldBypassDsp(nodes)

    private fun isEqEffectivelyFlat(nodes: List<AcousticNode> = pendingNodes): Boolean {
        return nodes.all { abs(it.gainDb) <= 0.001f }
    }

    private fun shouldBypassDsp(nodes: List<AcousticNode> = pendingNodes): Boolean {
        if (isBitPerfect) return true
        val eqFlat = isEqEffectivelyFlat(nodes)
        val envBypassed = acousticEnvironmentMode == AcousticEnvironmentMode.STUDIO
        val crossfeedBypassed = crossfeedPreset == CrossfeedPreset.OFF || isBuiltInSpeakerOutput
        val prismBypassed = prismMode == PrismMode.BYPASS
        val replayGainBypassed = abs(getTargetReplayGain() - 1.0f) <= 0.0001f &&
            abs(currentReplayGain - 1.0f) <= 0.0001f
        val preampBypassed = abs(userPreampDb) <= 0.001f &&
            abs(currentUserPreampGain - 1.0f) <= 0.0001f
        val deviceCompBypassed = isLosslessStream || deviceCompensationNodes.isEmpty()
        val spectralBypassed = isLosslessStream || !isSpectralAnalysisActive
        return eqFlat &&
            envBypassed &&
            crossfeedBypassed &&
            prismBypassed &&
            replayGainBypassed &&
            preampBypassed &&
            deviceCompBypassed &&
            spectralBypassed
    }

    private fun bitDepthForEncoding(encoding: Int): Int = when (encoding) {
        C.ENCODING_PCM_16BIT -> 16
        C.ENCODING_PCM_24BIT -> 24
        C.ENCODING_PCM_32BIT, C.ENCODING_PCM_FLOAT -> 32
        else -> 0
    }

    private fun encodingLabelFor(encoding: Int): String = when (encoding) {
        C.ENCODING_PCM_16BIT -> "16-bit PCM"
        C.ENCODING_PCM_24BIT -> "24-bit PCM"
        C.ENCODING_PCM_32BIT -> "32-bit PCM"
        C.ENCODING_PCM_FLOAT -> "32-bit Float"
        else -> ""
    }

    private fun publishSignalPathState() {
        val inputFmt = inputAudioFormat
        val hasFormat = isConfigured && inputFmt != AudioFormat.NOT_SET
        val bypass = shouldBypassDsp()
        val inBits = if (hasFormat) bitDepthForEncoding(inputFmt.encoding) else 0
        val inRate = if (hasFormat) inputFmt.sampleRate else 0
        val inChannels = if (hasFormat) inputFmt.channelCount else 0
        val resolvedCodec = inputCodecLabel.ifBlank {
            if (hasFormat) "PCM" else ""
        }
        val outEncoding = when {
            !hasFormat -> C.ENCODING_INVALID
            bypass -> inputFmt.encoding
            else -> C.ENCODING_PCM_16BIT
        }
        val outBits = if (hasFormat) bitDepthForEncoding(outEncoding) else 0
        val outLabel = if (hasFormat) encodingLabelFor(outEncoding) else ""
        val dspMode = if (bypass) {
            SignalPathDspMode.DIRECT_BIT_PERFECT_BYPASS
        } else {
            SignalPathDspMode.FLOAT_32_PEQ_ACTIVE
        }
        val activeProcessors = if (bypass) {
            emptyList()
        } else {
            buildList {
                if (!isEqEffectivelyFlat()) add("PEQ ($activeEqBandCount bands)")
                if (deviceCompensationNodes.isNotEmpty() && !isLosslessStream) add("Device AutoEQ")
                if (acousticEnvironmentMode != AcousticEnvironmentMode.STUDIO) {
                    add("Acoustic Env (${acousticEnvironmentMode.name.replace('_', ' ')})")
                }
                if (isCrossfeedEffectivelyActive()) add("Crossfeed (${crossfeedPreset.name})")
                if (prismMode == PrismMode.ISOLATION) add("Prism Isolator")
                if (abs(getTargetReplayGain() - 1.0f) > 0.0001f || abs(currentReplayGain - 1.0f) > 0.0001f) {
                    add("ReplayGain")
                }
                if (abs(userPreampDb) > 0.001f) add("Preamp")
            }
        }
        val decoderPathLabel = when {
            isOffloadActive -> "Hardware Offload"
            isDirectOutputActive -> "Direct Hi-Res PCM"
            bypass -> "PCM Passthrough"
            else -> "Software PCM Mixer"
        }
        _signalPathState.value = SignalPathState(
            inputCodec = resolvedCodec,
            inputBitDepth = inBits,
            inputSampleRateHz = inRate,
            inputChannelCount = inChannels,
            inputBitrateKbps = inputBitrateKbps,
            isLosslessInput = isLosslessStream,
            dspMode = dspMode,
            activeEqBandCount = if (bypass) 0 else activeEqBandCount,
            activeProcessors = activeProcessors,
            isBitPerfectBypass = bypass,
            outputBitDepth = outBits,
            outputSampleRateHz = inRate,
            outputEncodingLabel = outLabel,
            outputRouteLabel = outputRouteLabel,
            decoderPathLabel = decoderPathLabel,
            isDirectOutput = isDirectOutputActive,
            isOffloadActive = isOffloadActive,
            isFloatOutputDisabledForHal = isFloatOutputDisabledForHal,
            autoHeadroomDb = if (bypass) 0f else effectiveAutoMakeupDb,
            deviceCompensationActive = !bypass && deviceCompensationNodes.isNotEmpty()
        )
    }

    /** Returns the current auto-makeup headroom gain multiplier [0.0, 1.0]. */
    fun getAutoMakeupGain(): Float = autoMakeupGain

    /** Returns the effective auto-makeup headroom attenuation in dB (<= 0f) after ReplayGain pooling. */
    fun getEffectiveAutoMakeupDb(): Float = effectiveAutoMakeupDb

    /** Returns the maximum composite peak boost in dB calculated across active EQ bands. */
    fun getCompositePeakDb(): Float = compositePeakDb

    /** Returns the current user EQ preamp trim offset in dB. */
    fun getUserPreampDb(): Float = userPreampDb

    /**
     * Sets the user EQ preamp trim offset in dB (clamped to [-15.0, +6.0] dB).
     * Applied lock-free on the audio thread with an 8 ms slew-rate ramp on top of pooled auto-headroom.
     */
    fun setUserPreampDb(preampDb: Float) {
        val safeDb = if (preampDb.isFinite()) preampDb.coerceIn(-15f, 6f) else 0f
        userPreampDb = safeDb
        val linear = if (abs(safeDb) <= 0.001f) 1.0f else 10f.pow(safeDb / 20f)
        userPreampTargetBits.set(java.lang.Float.floatToRawIntBits(linear))
        recomputeAutoMakeupGain()
        publishSignalPathState()
    }

    /**
     * Pools negative ReplayGain attenuation into the EQ + device-compensation peak headroom budget
     * so tracks already attenuated by ReplayGain are not double-cut when positive EQ boosts are applied.
     */
    private fun recomputeAutoMakeupGain() {
        val sampleRate = getSampleRate().toFloat()
        val eqPeakDb = BiquadDesigner.calculateCompositePeakGainDb(pendingNodes, sampleRate)
        compositePeakDb = eqPeakDb

        val localDeviceNodes = deviceCompensationNodes
        val combinedPeakDb = if (localDeviceNodes.isEmpty()) {
            eqPeakDb
        } else {
            BiquadDesigner.calculateCompositePeakGainDb(pendingNodes + localDeviceNodes, sampleRate)
        }

        val targetRg = getTargetReplayGain()
        val rgHeadroomDb = if (targetRg > 0f && targetRg < 1.0f) {
            20f * log10(targetRg)
        } else {
            0f
        }

        val pooledCutDb = max(0f, combinedPeakDb + rgHeadroomDb)
        effectiveAutoMakeupDb = -pooledCutDb
        val makeupLinear = if (pooledCutDb > 0.001f) {
            10f.pow(-pooledCutDb / 20f)
        } else {
            1.0f
        }
        autoMakeupGain = makeupLinear
        autoMakeupTargetBits.set(java.lang.Float.floatToRawIntBits(makeupLinear))
        hasPositiveEqBoost = combinedPeakDb > 0.001f || userPreampDb > 0.001f
    }

    /**
     * Updates active parametric Equalizer bands and recalculates pooled auto-makeup gain attenuation.
     *
     * Calculates the true maximum positive peak of the composite filter response curve across
     * the audible spectrum (20 Hz - 20 kHz) using [BiquadDesigner.calculateCompositePeakGainDb]
     * rather than naively summing band gains algebraically. Negative ReplayGain headroom is pooled
     * in so tracks are not double-attenuated.
     *
     * @param nodes List of [AcousticNode] defining filter type, frequency, gain, and Q factor per band.
     */
    fun updateAcousticNodes(nodes: List<AcousticNode>) {
        pendingNodes = nodes
        activeEqBandCount = nodes.count { abs(it.gainDb) > 0.001f }
        val sampleRate = getSampleRate()

        recomputeAutoMakeupGain()

        // Thread-safe filter recreation or parameter dispatch
        if (activeFilters.size == nodes.size) {
            nodes.forEachIndexed { index, node ->
                activeFilters[index].updateParameters(node.frequency, node.gainDb, node.qFactor, sampleRate)
            }
        } else {
            activeFilters = nodes.map { node ->
                // Start newly inserted filters at 0 dB and slew to target so enabling EQ or
                // changing band counts never produces an audible single-sample step click.
                StateVariableFilter(node.filterType, sampleRate, node.frequency, 0f, node.qFactor).apply {
                    updateParameters(node.frequency, node.gainDb, node.qFactor, sampleRate)
                }
            }
        }
        publishSignalPathState()
    }

    /**
     * Sets acoustic environment processing mode.
     *
     * @param mode Selected [AcousticEnvironmentMode] (STUDIO, VINYL_WARMTH, or CONCERT_HALL).
     */
    fun setAcousticEnvironmentMode(mode: AcousticEnvironmentMode) {
        acousticEnvironmentMode = mode
        publishSignalPathState()
    }

    /**
     * Configures the stereophonic-to-binaural Crossfeed preset (Bauer / Linkwitz model).
     */
    fun setCrossfeedPreset(preset: CrossfeedPreset) {
        crossfeedPreset = preset
        publishSignalPathState()
    }

    /** Returns the currently configured [CrossfeedPreset]. */
    fun getCrossfeedPreset(): CrossfeedPreset = crossfeedPreset

    /** Returns true when output is routed exclusively to built-in speakers. */
    fun isBuiltInSpeakerOutput(): Boolean = isBuiltInSpeakerOutput

    /** Returns true when binaural crossfeed is actively processing headphone output. */
    fun isCrossfeedEffectivelyActive(): Boolean {
        return crossfeedPreset != CrossfeedPreset.OFF && !isBuiltInSpeakerOutput && !isBitPerfect
    }


    /**
     * Gets current processing sample rate in Hz.
     *
     * @return Sample rate in Hz (defaults to 48000 if unset).
     */
    fun getSampleRate(): Int = if (inputAudioFormat.sampleRate != AudioFormat.NOT_SET.sampleRate) inputAudioFormat.sampleRate else 48000

    /**
     * Sets Prism stem isolator state.
     *
     * @param mode Target [PrismMode] (BYPASS or ISOLATION).
     */
    fun setPrismMode(mode: PrismMode) {
        prismMode = mode
        publishSignalPathState()
    }

    /**
     * Updates target stem mix multipliers for Prism isolation.
     *
     * @param vocals Vocal stem level [0.0, 1.0].
     * @param beats Beat stem level [0.0, 1.0].
     * @param instruments Instrument stem level [0.0, 1.0].
     */
    fun updatePrismMix(vocals: Float, beats: Float, instruments: Float) {
        prismTargetMix = PrismMixLevels(
            vocals = vocals.coerceIn(0f, 1f),
            beats = beats.coerceIn(0f, 1f),
            instruments = instruments.coerceIn(0f, 1f)
        )
        publishSignalPathState()
    }

    /**
     * Updates ReplayGain engine configuration.
     *
     * @param mode Active [ReplayGainMode].
     * @param preampDb Manual preamp offset in dB.
     * @param preventClipping True to enable automatic peak attenuation preventing overload.
     * @param isBitPerfect True to bypass ReplayGain scaling for bit-perfect output.
     */
    fun setReplayGainConfig(
        mode: ReplayGainMode,
        preampDb: Float,
        preventClipping: Boolean,
        isBitPerfect: Boolean
    ) {
        this.replayGainMode = mode
        this.replayGainPreampDb = preampDb
        this.replayGainPreventClipping = preventClipping
        this.isBitPerfect = isBitPerfect
        recalculateReplayGain()
    }

    /**
     * Updates track and album ReplayGain metadata for current media item.
     *
     * @param trackGainDb Track gain adjustment in dB.
     * @param albumGainDb Album gain adjustment in dB.
     * @param trackPeak Track peak amplitude factor.
     * @param albumPeak Album peak amplitude factor.
     * @param isSequentialAlbumPlay True if playing sequentially within the same album.
     */
    fun setReplayGainTrackData(
        trackGainDb: Double?,
        albumGainDb: Double?,
        trackPeak: Double?,
        albumPeak: Double?,
        isSequentialAlbumPlay: Boolean
    ) {
        this.replayGainTrackDb = trackGainDb
        this.replayGainAlbumDb = albumGainDb
        this.replayGainTrackPeak = trackPeak
        this.replayGainAlbumPeak = albumPeak
        this.isSequentialAlbumPlay = isSequentialAlbumPlay
        recalculateReplayGain()
    }

    /**
     * Recalculates effective linear gain based on current ReplayGain config and track metadata.
     */
    private fun recalculateReplayGain() {
        val linearGain = ReplayGainCalculator.calculateEffectiveLinearGain(
            mode = replayGainMode,
            preampDb = replayGainPreampDb,
            preventClipping = replayGainPreventClipping,
            trackGainDb = replayGainTrackDb,
            albumGainDb = replayGainAlbumDb,
            trackPeak = replayGainTrackPeak,
            albumPeak = replayGainAlbumPeak,
            isSequentialAlbumPlay = isSequentialAlbumPlay,
            isBitPerfect = isBitPerfect
        )
        replayGainTargetBits.set(java.lang.Float.floatToRawIntBits(linearGain))
        recomputeAutoMakeupGain()
        publishSignalPathState()
    }

    /**
     * Sets spectral analysis backend mode for real-time audio visualization.
     *
     * @param mode Target [SpectralAnalysisMode] (BANDPASS filterbank or FFT).
     */
    fun setSpectralAnalysisMode(mode: SpectralAnalysisMode) {
        spectralAnalysisMode = mode
    }

    /**
     * Configures 6-band bandpass biquad filterbank and FFT spectral analyzer for given sample rate.
     *
     * @param sampleRate Sampling rate in Hz.
     */
    private fun configureSpectralAnalyzer(sampleRate: Int) {
        val safeRate = sampleRate.coerceAtLeast(8_000)
        spectralBandFilters.indices.forEach { index ->
            spectralBandFilters[index].configureBandPass(
                sampleRate = safeRate.toFloat(),
                centerHz = spectralBandCenters[index],
                q = spectralBandQ[index]
            )
        }
        fftSpectralAnalyzer.configure(sampleRate = safeRate, bandCentersHz = spectralBandCenters)
    }

    /**
     * Configures audio processor format. Supports 16-bit PCM, 24-bit PCM, and 32-bit Float PCM.
     * Always configures output format to 16-bit PCM for downstream Media3 processor compatibility.
     *
     * @param inputAudioFormat Incoming audio format.
     * @return Negotiated output [AudioFormat] (16-bit PCM).
     */
    override fun configure(inputAudioFormat: AudioFormat): AudioFormat {
        // AUDIOPHILE UPGRADE: Support 16-bit, 24-bit (via 32-bit float), and Float PCM
        val isSupported = inputAudioFormat.encoding == C.ENCODING_PCM_16BIT ||
                inputAudioFormat.encoding == C.ENCODING_PCM_24BIT ||
                inputAudioFormat.encoding == C.ENCODING_PCM_FLOAT

        if (!isSupported) {
            isConfigured = false
            isActive = false
            lastInputFormat = AudioFormat.NOT_SET
            this.inputAudioFormat = AudioFormat.NOT_SET
            this.outputAudioFormat = AudioFormat.NOT_SET
            publishSignalPathState()
            return inputAudioFormat
        }

        if (inputAudioFormat.encoding == C.ENCODING_PCM_24BIT ||
            inputAudioFormat.encoding == C.ENCODING_PCM_FLOAT
        ) {
            isLosslessStream = true
        }

        val bypassNow = shouldBypassDsp()

        // Short-circuit identical format and active state so Media3 reuses DefaultAudioSink without flushing.
        if (isConfigured &&
            isActive == !bypassNow &&
            outputAudioFormat != AudioFormat.NOT_SET &&
            lastInputFormat == inputAudioFormat
        ) {
            return if (isActive) outputAudioFormat else AudioFormat.NOT_SET
        }

        // Preserve identical output AudioFormat and continuous DSP state when sample rate and
        // channel count match (e.g., 16-bit to 24-bit FLAC track transitions) while active.
        if (isConfigured &&
            !bypassNow &&
            isActive &&
            outputAudioFormat != AudioFormat.NOT_SET &&
            lastInputFormat.sampleRate == inputAudioFormat.sampleRate &&
            lastInputFormat.channelCount == inputAudioFormat.channelCount
        ) {
            this.inputAudioFormat = inputAudioFormat
            this.lastInputFormat = inputAudioFormat
            publishSignalPathState()
            return outputAudioFormat
        }

        val isInitialConfigure = lastInputFormat == AudioFormat.NOT_SET
        val isNewSampleRate = this.inputAudioFormat.sampleRate != inputAudioFormat.sampleRate
        this.inputAudioFormat = inputAudioFormat
        this.lastInputFormat = inputAudioFormat
        this.isConfigured = true
        this.isActive = !bypassNow
        // Keep internal math in float when active, emitting PCM_16BIT for downstream compatibility;
        // when bypassed, preserve inputAudioFormat untouched.
        this.outputAudioFormat = if (bypassNow) {
            inputAudioFormat
        } else {
            AudioFormat(
                inputAudioFormat.sampleRate,
                inputAudioFormat.channelCount,
                C.ENCODING_PCM_16BIT
            )
        }

        detectAndApplyDeviceProfile()
        updateLimiterCoefficients(inputAudioFormat.sampleRate)
        val safeRate = inputAudioFormat.sampleRate.coerceAtLeast(8000)
        hallProcessor.configure(safeRate)
        crossfeedProcessor.configure(safeRate)
        prismIsolator.configure(safeRate)
        vinylShelf.updateParameters(350f, 2.5f, 0.5f, safeRate)
        configureSpectralAnalyzer(inputAudioFormat.sampleRate)

        // FIXED: Re-apply current EQ nodes if track changes sample rates
        if (isNewSampleRate && pendingNodes.isNotEmpty()) {
            updateAcousticNodes(pendingNodes)
        }

        if (isInitialConfigure) {
            currentReplayGain = getTargetReplayGain()
            currentAutoMakeupGain = getTargetAutoMakeupGain()
            currentUserPreampGain = getTargetUserPreampGain()
        }

        publishSignalPathState()
        return if (isActive()) outputAudioFormat else AudioFormat.NOT_SET
    }

    /**
     * Indicates whether the processor is configured and actively modifying audio.
     * Returns false when bit-perfect bypass or flat lossless bypass is active so Media3
     * can drop the processor and route directly to hardware offload / direct PCM.
     */
    override fun isActive(): Boolean = isConfigured && !shouldBypassDsp()

    /**
     * Reallocates or clears internal direct ByteBuffer for output frame storage.
     *
     * @param count Capacity requirement in bytes.
     * @return Prepared [ByteBuffer].
     */
    private fun replaceOutputBuffer(count: Int): ByteBuffer {
        if (buffer.capacity() < count) {
            buffer = ByteBuffer.allocateDirect(count).order(ByteOrder.nativeOrder())
        } else {
            buffer.clear()
        }
        outputBuffer = buffer
        return buffer
    }

    /**
     * Main real-time audio processing callback. Decodes 16-bit, 24-bit, or Float PCM input frames,
     * processes stereo widening, SVF EQ, environmental modeling, stem isolation, look-ahead limiting,
     * and spectral analysis, writing 16-bit PCM frames to the output buffer.
     *
     * @param inputBuffer Incoming raw audio PCM sample byte buffer.
     */
    override fun queueInput(inputBuffer: ByteBuffer) {
        val remaining = inputBuffer.remaining()
        if (remaining == 0) return

        val channels = inputAudioFormat.channelCount
        val inputEncoding = inputAudioFormat.encoding

        val inputFrameSize = when (inputEncoding) {
            C.ENCODING_PCM_16BIT -> channels * 2
            C.ENCODING_PCM_24BIT -> channels * 3
            C.ENCODING_PCM_FLOAT -> channels * 4
            else -> channels * 2
        }

        val framesToProcess = remaining / inputFrameSize
        if (framesToProcess == 0) return

        // Zero-allocation, zero-float-conversion byte-copy fast path when bypass is active
        // and output encoding matches input encoding.
        val bypassNow = shouldBypassDsp()
        if (bypassNow &&
            (outputAudioFormat == AudioFormat.NOT_SET || inputEncoding == outputAudioFormat.encoding)
        ) {
            val alignedBytes = framesToProcess * inputFrameSize
            val outBuffer = replaceOutputBuffer(alignedBytes)
            if (alignedBytes == remaining) {
                outBuffer.put(inputBuffer)
            } else {
                val oldLimit = inputBuffer.limit()
                inputBuffer.limit(inputBuffer.position() + alignedBytes)
                outBuffer.put(inputBuffer)
                inputBuffer.limit(oldLimit)
                inputBuffer.position(oldLimit)
            }
            outBuffer.flip()
            return
        }

        // Output is PCM_16BIT (2 bytes per sample) when active or converting mid-stream before reconfigure
        val requiredOutputBytes = framesToProcess * channels * 2
        val outBuffer = replaceOutputBuffer(requiredOutputBytes)

        val localDeviceFilters = deviceCompensationFilters
        val localActiveFilters = activeFilters
        val localEnvironmentMode = acousticEnvironmentMode
        val localCrossfeedPreset = crossfeedPreset
        val localBuiltInSpeaker = isBuiltInSpeakerOutput
        val localBitPerfect = isBitPerfect
        val localCrossfeedActive = localCrossfeedPreset != CrossfeedPreset.OFF && !localBuiltInSpeaker && !localBitPerfect
        val localPrismMode = prismMode
        val localPrismTargetMix = prismTargetMix
        val localSpectralMode = spectralAnalysisMode
        val sampleRate = inputAudioFormat.sampleRate.coerceAtLeast(8000)
        val prismMixSmoothing = (36f / sampleRate).coerceIn(0.0008f, 0.05f)
        val targetReplayGain = getTargetReplayGain()
        val maxReplayGainStep = 1f / (sampleRate * REPLAY_GAIN_RAMP_SEC).coerceAtLeast(1f)
        val targetAutoMakeupGain = getTargetAutoMakeupGain()
        val maxAutoMakeupStep = 1f / (sampleRate * AUTO_MAKEUP_RAMP_SEC).coerceAtLeast(1f)
        val targetUserPreampGain = getTargetUserPreampGain()
        val maxUserPreampStep = 1f / (sampleRate * USER_PREAMP_RAMP_SEC).coerceAtLeast(1f)
        val localLosslessStream = isLosslessStream
        val baseOverImminent = hasPositiveEqBoost ||
            targetUserPreampGain > 1.001f ||
            localEnvironmentMode == AcousticEnvironmentMode.CONCERT_HALL ||
            localCrossfeedActive ||
            (localPrismMode == PrismMode.ISOLATION && (localPrismTargetMix.vocals > 1.0f || localPrismTargetMix.beats > 1.0f || localPrismTargetMix.instruments > 1.0f))

        repeat(framesToProcess) {
            var sampleL = 0f
            var sampleR = 0f

            when (inputEncoding) {
                C.ENCODING_PCM_16BIT -> {
                    sampleL = inputBuffer.getShort().toFloat() / 32768f
                    sampleR = if (channels == 2) inputBuffer.getShort().toFloat() / 32768f else sampleL
                }
                C.ENCODING_PCM_24BIT -> {
                    val b1 = inputBuffer.get().toInt() and 0xFF
                    val b2 = inputBuffer.get().toInt() and 0xFF
                    val b3 = inputBuffer.get().toInt()
                    val valL = (b1 shl 8) or (b2 shl 16) or (b3 shl 24)
                    sampleL = valL.toFloat() / 2147483648f

                    if (channels == 2) {
                        val rb1 = inputBuffer.get().toInt() and 0xFF
                        val rb2 = inputBuffer.get().toInt() and 0xFF
                        val rb3 = inputBuffer.get().toInt()
                        val valR = (rb1 shl 8) or (rb2 shl 16) or (rb3 shl 24)
                        sampleR = valR.toFloat() / 2147483648f
                    } else {
                        sampleR = sampleL
                    }
                }
                C.ENCODING_PCM_FLOAT -> {
                    sampleL = inputBuffer.getFloat()
                    sampleR = if (channels == 2) inputBuffer.getFloat() else sampleL
                }

                else -> {
                    sampleL = 0f
                    sampleR = 0f
                }
            }

            // 1. HEADPHONE WIDENING (Optimized for transparency; skipped during bypass)
            if (!bypassNow && isHeadphones && channels == 2 && !localCrossfeedActive) {
                val mid = (sampleL + sampleR) * 0.5f
                val side = (sampleL - sampleR) * 0.5f
                val widenedSide = side * 1.02f
                sampleL = mid + widenedSide
                sampleR = mid - widenedSide
            }

            if (!bypassNow) {
                // 2. APPLY SLEWED GAIN STAGING (Pooled auto-headroom, user preamp trim, ReplayGain)
                // before linear SVF banks to prevent zipper clicks and intermediate filter overs.
                val replayGainDiff = targetReplayGain - currentReplayGain
                if (abs(replayGainDiff) <= maxReplayGainStep) {
                    currentReplayGain = targetReplayGain
                } else {
                    currentReplayGain += if (replayGainDiff > 0f) maxReplayGainStep else -maxReplayGainStep
                }
                val autoMakeupDiff = targetAutoMakeupGain - currentAutoMakeupGain
                if (abs(autoMakeupDiff) <= maxAutoMakeupStep) {
                    currentAutoMakeupGain = targetAutoMakeupGain
                } else {
                    currentAutoMakeupGain += if (autoMakeupDiff > 0f) maxAutoMakeupStep else -maxAutoMakeupStep
                }
                val userPreampDiff = targetUserPreampGain - currentUserPreampGain
                if (abs(userPreampDiff) <= maxUserPreampStep) {
                    currentUserPreampGain = targetUserPreampGain
                } else {
                    currentUserPreampGain += if (userPreampDiff > 0f) maxUserPreampStep else -maxUserPreampStep
                }

                val totalInputGain = currentAutoMakeupGain * currentUserPreampGain * currentReplayGain
                sampleL *= totalInputGain
                sampleR *= totalInputGain

                for (i in localDeviceFilters.indices) {
                    sampleL = localDeviceFilters[i].process(sampleL, 0)
                    if (channels == 2) sampleR = localDeviceFilters[i].process(sampleR, 1)
                }

                for (i in localActiveFilters.indices) {
                    sampleL = localActiveFilters[i].process(sampleL, 0)
                    if (channels == 2) sampleR = localActiveFilters[i].process(sampleR, 1)
                }

                // 3. ACOUSTIC ENVIRONMENTS
                when (localEnvironmentMode) {
                    AcousticEnvironmentMode.STUDIO -> Unit
                    AcousticEnvironmentMode.VINYL_WARMTH -> {
                        applyVinylWarmth(sampleL, sampleR, channels, sampleRate)
                        sampleL = vinylOutL
                        sampleR = vinylOutR
                    }
                    AcousticEnvironmentMode.CONCERT_HALL -> {
                        hallProcessor.process(sampleL, sampleR, channels, isBuiltInSpeaker = localBuiltInSpeaker)
                        sampleL = hallProcessor.outL
                        sampleR = hallProcessor.outR
                    }
                }

                // 3.5. BINAURAL CROSSFEED (Linear-phase Bauer / Linkwitz, auto-bypassed on built-in speakers)
                crossfeedProcessor.process(
                    inputL = sampleL,
                    inputR = sampleR,
                    channels = channels,
                    preset = localCrossfeedPreset,
                    bypassForSpeaker = localBuiltInSpeaker,
                    isBitPerfect = localBitPerfect
                )
                sampleL = crossfeedProcessor.outL
                sampleR = crossfeedProcessor.outR

                // 4. PRISM ISOLATION (Linkwitz-Riley)
                if (localPrismMode == PrismMode.ISOLATION) {
                    prismCurrentVocals += (localPrismTargetMix.vocals - prismCurrentVocals) * prismMixSmoothing
                    prismCurrentBeats += (localPrismTargetMix.beats - prismCurrentBeats) * prismMixSmoothing
                    prismCurrentInstruments += (localPrismTargetMix.instruments - prismCurrentInstruments) * prismMixSmoothing

                    prismIsolator.process(
                        left = sampleL,
                        right = sampleR,
                        channels = channels,
                        vocalsGain = prismCurrentVocals,
                        beatsGain = prismCurrentBeats,
                        instrumentsGain = prismCurrentInstruments
                    )
                    sampleL = prismIsolator.outL
                    sampleR = prismIsolator.outR
                }

                // 5. ZERO-LATENCY TRUE-PEAK & SOFT-KNEE SAFETY LIMITER (preserves sample-accurate gapless alignment)
                val isOverImminent = baseOverImminent ||
                    currentReplayGain > 1.001f ||
                    targetReplayGain > 1.001f ||
                    currentUserPreampGain > 1.001f
                val shouldBypassLimiter = (localLosslessStream && !isOverImminent) || localBitPerfect

                val reduction = if (shouldBypassLimiter) {
                    1.0f
                } else {
                    val currentPeak = max(abs(sampleL), abs(sampleR))
                    if (currentPeak > agcEnvelope) {
                        agcEnvelope += agcAttackCoef * (currentPeak - agcEnvelope)
                    } else {
                        agcEnvelope += agcReleaseCoef * (currentPeak - agcEnvelope)
                    }
                    val effectivePeak = max(agcEnvelope, currentPeak)
                    if (effectivePeak > TRUE_PEAK_THRESHOLD) TRUE_PEAK_THRESHOLD / effectivePeak else 1.0f
                }

                sampleL *= reduction
                sampleR *= reduction
                if (!shouldBypassLimiter && isOverImminent) {
                    // Round residual phase-shift/transient overs smoothly instead of hard-clipping.
                    sampleL = softLimitSample(sampleL)
                    sampleR = softLimitSample(sampleR)
                }
                sampleL = sampleL.coerceIn(-1.0f, 1.0f)
                sampleR = sampleR.coerceIn(-1.0f, 1.0f)

                // 6. REAL-TIME ANALYSIS (Gated by screen / visualizer visibility to save CPU and battery)
                if (isSpectralAnalysisActive) {
                    val mono = (sampleL + sampleR) * 0.5f
                    val energy = abs(mono)

                    if (localSpectralMode == SpectralAnalysisMode.BANDPASS) {
                        for (index in spectralBandFilters.indices) {
                            val filtered = spectralBandFilters[index].process(mono)
                            spectralBandAccumulators[index] += abs(filtered)
                        }
                    } else {
                        fftSpectralAnalyzer.pushSample(mono)
                    }

                    energyAccumulator += energy
                    analysisFrameCounter += 1

                    if (analysisFrameCounter >= 1024) {
                        val analysisStartNs = System.nanoTime()
                        val inv = 1f / analysisFrameCounter.toFloat()
                        val energyAvg = (energyAccumulator * inv * 3.2f)

                        var rawSum = 0f
                        if (localSpectralMode == SpectralAnalysisMode.BANDPASS) {
                            for (index in 0 until 6) {
                                val raw = spectralBandAccumulators[index] * inv
                                rawBandEnergies[index] = raw
                                rawSum += raw
                            }
                        } else {
                            val fftBands = fftSpectralAnalyzer.getLatestBandEnergies()
                            for (index in 0 until 6) {
                                val raw = fftBands[index]
                                rawBandEnergies[index] = raw
                                rawSum += raw
                            }
                        }

                        val energyGate = clamp01(energyAvg)
                        var bandSum = 0f
                        for (index in 0 until 6) {
                            val raw = rawBandEnergies[index]
                            val targetNorm = (raw * 14f).coerceAtLeast(0f)
                            val currentNorm = spectralBandNormalization[index]
                            val coeff = if (targetNorm > currentNorm) 0.16f else 0.04f
                            spectralBandNormalization[index] = currentNorm + (targetNorm - currentNorm) * coeff

                            val ratio = if (rawSum > 1e-6f) raw / rawSum else 0f
                            val normalized = (ratio * 6f * energyGate).coerceIn(0f, 1f)
                            val adaptive = (raw / (spectralBandNormalization[index] + 1e-5f)).coerceIn(0f, 1f)
                            val value = (normalized * 0.55f + adaptive * 0.45f).coerceIn(0f, 1f)
                            normalizedBandEnergies[index] = value
                            bandSum += value
                        }

                        val bassAvg = (normalizedBandEnergies[0] * 0.72f + normalizedBandEnergies[1] * 0.28f).coerceIn(0f, 1f)
                        val midAvg = (normalizedBandEnergies[2] * 0.56f + normalizedBandEnergies[3] * 0.44f).coerceIn(0f, 1f)
                        val trebleAvg = (normalizedBandEnergies[4] * 0.58f + normalizedBandEnergies[5] * 0.42f).coerceIn(0f, 1f)

                        val weightedCentroid =
                            normalizedBandEnergies[0] * 0.05f +
                            normalizedBandEnergies[1] * 0.18f +
                            normalizedBandEnergies[2] * 0.38f +
                            normalizedBandEnergies[3] * 0.58f +
                            normalizedBandEnergies[4] * 0.78f +
                            normalizedBandEnergies[5] * 0.95f
                        val centroid = if (bandSum > 1e-5f) weightedCentroid / bandSum else 0.5f
                        val flux = max(0f, energyAvg - prevEnergy) * 2.2f
                        prevEnergy += (energyAvg - prevEnergy) * 0.2f

                        val elapsedMicros = (System.nanoTime() - analysisStartNs) / 1_000f
                        val profileSmoothing = if (elapsedMicros > analysisCostMicrosSmoothed) 0.24f else 0.08f
                        analysisCostMicrosSmoothed +=
                            (elapsedMicros - analysisCostMicrosSmoothed) * profileSmoothing

                        _audioReactiveFrame.value = AudioReactiveFrame(
                            bass = clamp01(bassAvg),
                            mid = clamp01(midAvg),
                            treble = clamp01(trebleAvg),
                            energy = clamp01(energyAvg),
                            centroid = clamp01(centroid),
                            flux = clamp01(flux),
                            spectralBands = normalizedBandEnergies.toList(),
                            analysisMode = localSpectralMode,
                            analysisCostMicros = analysisCostMicrosSmoothed.coerceAtLeast(0f)
                        )

                        analysisFrameCounter = 0
                        spectralBandAccumulators.fill(0f)
                        energyAccumulator = 0f
                    }
                }
            }

            // 7. OUTPUT STAGE: convert float domain back to PCM_16BIT with silence-gated TPDF dither.
            val pcmL = if (!bypassNow && abs(sampleL) > 1e-7f) {
                (sampleL.coerceIn(-1f, 1f) * 32767f + nextDitherLsbL()).roundToInt().coerceIn(-32768, 32767)
            } else {
                (sampleL.coerceIn(-1f, 1f) * 32767f).roundToInt()
            }
            outBuffer.putShort(pcmL.toShort())
            if (channels == 2) {
                val pcmR = if (!bypassNow && abs(sampleR) > 1e-7f) {
                    (sampleR.coerceIn(-1f, 1f) * 32767f + nextDitherLsbR()).roundToInt().coerceIn(-32768, 32767)
                } else {
                    (sampleR.coerceIn(-1f, 1f) * 32767f).roundToInt()
                }
                outBuffer.putShort(pcmR.toShort())
            }
        }

        // inputBuffer position is already advanced by framesToProcess * inputFrameSize.
        // We only skip partial frames if they exist.
        if (inputBuffer.hasRemaining()) {
            inputBuffer.position(inputBuffer.limit())
        }
        outBuffer.flip()
    }

    /**
     * Signals end of audio input stream.
     */
    override fun queueEndOfStream() {
        inputEnded = true
    }

    /**
     * Retrieves processed audio output buffer.
     *
     * @return [ByteBuffer] containing processed PCM_16BIT sample data.
     */
    override fun getOutput(): ByteBuffer {
        val output = outputBuffer
        outputBuffer = AudioProcessor.EMPTY_BUFFER
        return output
    }

    /**
     * Checks whether processing has completed for the current stream.
     *
     * @return True if input stream ended and output buffer consumed.
     */
    override fun isEnded(): Boolean {
        return inputEnded && outputBuffer === AudioProcessor.EMPTY_BUFFER
    }

    /**
     * Flushes internal processor state (filters, delay buffers, reverb, and AGC envelope).
     */
    @Suppress("DEPRECATION", "OVERRIDE_DEPRECATION")
    override fun flush() {
        outputBuffer = AudioProcessor.EMPTY_BUFFER
        inputEnded = false
        activeFilters.forEach { it.reset() }
        deviceCompensationFilters.forEach { it.reset() }
        agcEnvelope = 0f // FIXED: Clear AGC volume reduction upon seeking/re-buffering
        currentReplayGain = getTargetReplayGain()
        currentAutoMakeupGain = getTargetAutoMakeupGain()
        currentUserPreampGain = getTargetUserPreampGain()
        vinylNoiseSeedL = 0x13579BDF
        vinylNoiseSeedR = 0x2468ACE0
        vinylNoiseLpL = 0f
        vinylNoiseLpR = 0f
        vinylRumblePhase = 0f
        vinylSignalEnvelope = 0f
        vinylShelf.reset()
        hallProcessor.reset()
        crossfeedProcessor.reset()
        prismIsolator.reset()
        prismCurrentVocals = prismTargetMix.vocals
        prismCurrentBeats = prismTargetMix.beats
        prismCurrentInstruments = prismTargetMix.instruments
        prevEnergy = 0f
        analysisFrameCounter = 0
        spectralBandFilters.forEach { it.reset() }
        spectralBandAccumulators.fill(0f)
        spectralBandNormalization.fill(0.04f)
        fftSpectralAnalyzer.reset()
        energyAccumulator = 0f
        analysisCostMicrosSmoothed = 0f

        vinylWowPhase = 0f
        vinylWowBufferL.fill(0f)
        vinylWowBufferR.fill(0f)
        vinylWowIndex = 0
        _audioReactiveFrame.value = AudioReactiveFrame()
    }

    /**
     * Resets processor and clears output memory buffer.
     */
    override fun reset() {
        flush()
        buffer = AudioProcessor.EMPTY_BUFFER
        isConfigured = false
        isActive = false
        inputAudioFormat = AudioFormat.NOT_SET
        outputAudioFormat = AudioFormat.NOT_SET
        lastInputFormat = AudioFormat.NOT_SET
        publishSignalPathState()
    }
}
