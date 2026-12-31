package com.tigerplayer.engine

import android.content.Context
import android.media.AudioDeviceInfo
import android.media.AudioManager
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import com.tigerplayer.data.local.CrossfeedPreset
import com.tigerplayer.data.local.ReplayGainMode
import io.mockk.every
import io.mockk.mockk
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AdaptiveDspEngineTest {

    private fun mockContext(): Context {
        val context = mockk<Context>()
        val audioManager = mockk<AudioManager>()
        val builtInSpeaker = mockk<AudioDeviceInfo>()

        every { context.getSystemService(Context.AUDIO_SERVICE) } returns audioManager
        every { audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS) } returns arrayOf(builtInSpeaker)
        every { builtInSpeaker.type } returns AudioDeviceInfo.TYPE_BUILTIN_SPEAKER
        every { builtInSpeaker.productName } returns "Built-in speaker"
        return context
    }

    private fun mockHeadphonesContext(): Context {
        val context = mockk<Context>()
        val audioManager = mockk<AudioManager>()
        val wiredHeadphones = mockk<AudioDeviceInfo>()

        every { context.getSystemService(Context.AUDIO_SERVICE) } returns audioManager
        every { audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS) } returns arrayOf(wiredHeadphones)
        every { wiredHeadphones.type } returns AudioDeviceInfo.TYPE_WIRED_HEADPHONES
        every { wiredHeadphones.productName } returns "Wired Studio Headphones"
        return context
    }

    private fun buildStereoSineBuffer(sampleRate: Int, frequencyHz: Float, frames: Int, amplitude: Float): ByteBuffer {
        val buffer = ByteBuffer.allocateDirect(frames * 4).order(ByteOrder.nativeOrder())
        for (index in 0 until frames) {
            val t = index.toDouble() / sampleRate.toDouble()
            val sample = (sin(2.0 * PI * frequencyHz * t) * amplitude)
                .coerceIn(-0.98, 0.98)
            val pcm = (sample * Short.MAX_VALUE).toInt().toShort()
            buffer.putShort(pcm)
            buffer.putShort(pcm)
        }
        buffer.flip()
        return buffer
    }

    @Test
    fun queueInput_writesBoundedOutput_and_endOfStreamTransitionsToEnded() {
        val context = mockContext()
        val engine = AdaptiveDspEngine(context)

        val format = AudioFormat(48_000, 2, C.ENCODING_PCM_16BIT)
        engine.configure(format)

        val inputBytes = 8 
        val input = ByteBuffer.allocateDirect(inputBytes).order(ByteOrder.nativeOrder())
        input.putShort(1200.toShort())
        input.putShort((-1200).toShort())
        input.putShort(800.toShort())
        input.putShort((-800).toShort())
        input.flip()

        engine.queueInput(input)
        val output = engine.getOutput()

        val expectedOutputBytes = 8
        assertEquals("expected PCM 16-bit output size (2 frames * 2 channels * 2 bytes)", expectedOutputBytes, output.remaining())
        assertFalse("engine should not be ended before EOS", engine.isEnded())

        engine.queueEndOfStream()
        engine.getOutput() 

        assertTrue("engine should report ended after EOS is queued and output is drained", engine.isEnded())
    }

    @Test
    fun audioReactiveFrame_usesRealSixBandFilterBank() {
        val engine = AdaptiveDspEngine(mockContext())
        val sampleRate = 48_000
        engine.configure(AudioFormat(sampleRate, 2, C.ENCODING_PCM_16BIT))
        engine.setSpectralAnalysisActive(true)

        val lowTone = buildStereoSineBuffer(sampleRate, frequencyHz = 60f, frames = 12_288, amplitude = 0.72f)
        engine.queueInput(lowTone)
        engine.getOutput()
        val lowFrame = engine.audioReactiveFrame.value

        assertEquals("six spectral bands expected", 6, lowFrame.spectralBands.size)
        assertTrue(
            "low-tone energy should dominate low bins",
            lowFrame.spectralBands[0] > lowFrame.spectralBands[4]
        )

        engine.flush()

        val highTone = buildStereoSineBuffer(sampleRate, frequencyHz = 6_000f, frames = 12_288, amplitude = 0.72f)
        engine.queueInput(highTone)
        engine.getOutput()
        val highFrame = engine.audioReactiveFrame.value

        assertTrue(
            "high-tone energy should dominate upper bins",
            highFrame.spectralBands[4] > highFrame.spectralBands[1]
        )
        assertTrue(
            "spectral centroid should increase for high-frequency input",
            highFrame.centroid > lowFrame.centroid
        )
    }

    private fun maxOutputPeak(buffer: ByteBuffer): Float {
        var maxPeak = 0f
        val copy = buffer.duplicate().order(ByteOrder.nativeOrder())
        while (copy.remaining() >= 2) {
            val sample = abs(copy.getShort().toFloat() / 32767f)
            maxPeak = max(maxPeak, sample)
        }
        return maxPeak
    }

    @Test
    fun losslessStream_withFlatEq_experiencesZeroGainReductionAt0dBFS() {
        val engine = AdaptiveDspEngine(mockHeadphonesContext())
        val sampleRate = 48_000
        engine.configure(AudioFormat(sampleRate, 2, C.ENCODING_PCM_16BIT))
        engine.setIsLosslessStream(true)
        engine.updateAcousticNodes(emptyList())

        // Audio peaking near 0 dBFS (0.98f amplitude)
        val input = buildStereoSineBuffer(sampleRate, frequencyHz = 1_000f, frames = 2_048, amplitude = 0.98f)
        engine.queueInput(input)
        val output = engine.getOutput()

        val peak = maxOutputPeak(output)
        // With the old 0.82f (-1.72 dBFS) limiter, peak was squashed to ~0.82f.
        // With transparent lossless bypass, peak is preserved near 0.98f (0 dB gain reduction).
        assertTrue("Lossless flat stream must preserve dynamic range without compression (peak=$peak)", peak >= 0.96f)
    }

    @Test
    fun losslessStream_withNegativeEqCuts_bypassesLimiterAndPreservesDynamics() {
        val engine = AdaptiveDspEngine(mockHeadphonesContext())
        val sampleRate = 48_000
        engine.configure(AudioFormat(sampleRate, 2, C.ENCODING_PCM_16BIT))
        engine.setIsLosslessStream(true)

        // Negative cut band (-4 dB at 10 kHz)
        val cutBand = AcousticNode("cut", "Treble Cut", FilterType.HIGH_SHELF, 10_000f, -4f, 0.707f)
        engine.updateAcousticNodes(listOf(cutBand))

        // Low frequency tone (100 Hz) outside the cut region
        val input = buildStereoSineBuffer(sampleRate, frequencyHz = 100f, frames = 2_048, amplitude = 0.95f)
        engine.queueInput(input)
        val output = engine.getOutput()

        val peak = maxOutputPeak(output)
        assertTrue("Lossless stream with negative EQ cut must not trigger AGC compression (peak=$peak)", peak >= 0.93f)
    }

    @Test
    fun unboostedAudio_near0dBFS_preservesDynamicRangeWithoutPumping() {
        val engine = AdaptiveDspEngine(mockHeadphonesContext())
        val sampleRate = 48_000
        engine.configure(AudioFormat(sampleRate, 2, C.ENCODING_PCM_16BIT))
        engine.setIsLosslessStream(false) // Non-lossless stream
        engine.updateAcousticNodes(emptyList())

        // Audio peaking at 0.95f (-0.45 dBFS)
        val input = buildStereoSineBuffer(sampleRate, frequencyHz = 1_000f, frames = 2_048, amplitude = 0.95f)
        engine.queueInput(input)
        val output = engine.getOutput()

        val peak = maxOutputPeak(output)
        // Previously clamped at 0.82f. Now transparent up to 1.0f (0.0 dBFS).
        assertTrue("Signals below 1.0f (0 dBFS) must experience 0 dB gain reduction (peak=$peak)", peak >= 0.93f)
    }

    @Test
    fun positiveEqBoost_exceeding0dBFS_isCleanlyLimitedWithoutClipping() {
        val engine = AdaptiveDspEngine(mockHeadphonesContext())
        val sampleRate = 48_000
        engine.configure(AudioFormat(sampleRate, 2, C.ENCODING_PCM_16BIT))
        engine.setIsLosslessStream(true)

        // Positive EQ boost that causes imminent digital overs
        val boostBand = AcousticNode("boost", "Mid Boost", FilterType.PEAKING, 1_000f, 6f, 1.0f)
        engine.updateAcousticNodes(listOf(boostBand))

        val input = buildStereoSineBuffer(sampleRate, frequencyHz = 1_000f, frames = 2_048, amplitude = 0.98f)
        engine.queueInput(input)
        val output = engine.getOutput()

        val peak = maxOutputPeak(output)
        // Limiter catches overs cleanly: peak must not exceed 1.0f (32767)
        assertTrue("Output peak under positive boost must not exceed 1.0f ceiling (peak=$peak)", peak <= 1.0001f)
        assertTrue("Output peak must be non-zero (peak=$peak)", peak > 0.5f)
    }

    @Test
    fun limiterRelease_recoversRapidlyWithoutAudiblePumping() {
        val engine = AdaptiveDspEngine(mockHeadphonesContext())
        val sampleRate = 48_000
        engine.configure(AudioFormat(sampleRate, 2, C.ENCODING_PCM_16BIT))
        engine.setIsLosslessStream(false)

        // Apply positive boost to trigger limiter
        val boostBand = AcousticNode("boost", "Bass Boost", FilterType.PEAKING, 200f, 6f, 1.0f)
        engine.updateAcousticNodes(listOf(boostBand))

        // Burst of loud audio triggering limiter
        val loudBurst = buildStereoSineBuffer(sampleRate, frequencyHz = 200f, frames = 1_024, amplitude = 0.98f)
        engine.queueInput(loudBurst)
        engine.getOutput()

        // Remove boost (flat EQ) and feed normal 0.5f audio to verify 50ms fast recovery
        engine.updateAcousticNodes(emptyList())
        val normalAudio = buildStereoSineBuffer(sampleRate, frequencyHz = 1_000f, frames = 3_840, amplitude = 0.50f)
        engine.queueInput(normalAudio)
        val normalOutput = engine.getOutput()

        val recoveredPeak = maxOutputPeak(normalOutput)
        // Within 80ms (3840 frames @ 48kHz), gain should recover cleanly back to near 0.50f (no 250ms pumping)
        assertTrue("Limiter must rapidly release within 80ms without lingering ducking (peak=$recoveredPeak)", recoveredPeak >= 0.47f)
    }

    @Test
    fun autoHeadroom_withNonOverlappingBoosts_usesCompositePeakNotAlgebraicSum() {
        val engine = AdaptiveDspEngine(mockHeadphonesContext())
        val sampleRate = 48_000
        engine.configure(AudioFormat(sampleRate, 2, C.ENCODING_PCM_16BIT))

        // Non-overlapping +5 dB at 60 Hz and +4 dB at 12 kHz
        val subBoost = AcousticNode("sub", "Sub Bass", FilterType.PEAKING, 60f, 5.0f, 1.0f)
        val airBoost = AcousticNode("air", "Air", FilterType.PEAKING, 12000f, 4.0f, 1.0f)
        engine.updateAcousticNodes(listOf(subBoost, airBoost))

        val compositePeakDb = engine.getCompositePeakDb()
        val autoMakeupGain = engine.getAutoMakeupGain()

        // Peak should be ~5.0 dB (not 5 + 4 = 9.0 dB)
        assertTrue("Composite peak should be close to 5.0 dB (actual=$compositePeakDb)", compositePeakDb in 4.95f..5.10f)
        // Attenuation: 10^(-5.0/20) = ~0.562f (NOT 10^(-9/20) = ~0.355f)
        assertTrue("Auto makeup gain should be ~0.562f (actual=$autoMakeupGain)", autoMakeupGain in 0.55f..0.58f)
    }

    @Test
    fun autoHeadroom_withOverlappingBoosts_compoundsAccurately() {
        val engine = AdaptiveDspEngine(mockHeadphonesContext())
        val sampleRate = 48_000
        engine.configure(AudioFormat(sampleRate, 2, C.ENCODING_PCM_16BIT))

        // Overlapping +4 dB at 1000 Hz and +4 dB at 1200 Hz
        val mid1 = AcousticNode("mid1", "Mid 1", FilterType.PEAKING, 1000f, 4.0f, 1.0f)
        val mid2 = AcousticNode("mid2", "Mid 2", FilterType.PEAKING, 1200f, 4.0f, 1.0f)
        engine.updateAcousticNodes(listOf(mid1, mid2))

        val compositePeakDb = engine.getCompositePeakDb()
        val autoMakeupGain = engine.getAutoMakeupGain()

        assertTrue("Compounded peak must be greater than individual 4 dB (actual=$compositePeakDb)", compositePeakDb > 6.5f)
        assertTrue("Compounded peak must not exceed theoretical 8 dB (actual=$compositePeakDb)", compositePeakDb < 8.0f)
        assertEquals(7.73f, compositePeakDb, 0.1f)
        // Auto makeup gain: 10^(-7.73/20) ~ 0.411f
        assertTrue("Auto makeup gain must scale to compound peak (actual=$autoMakeupGain)", autoMakeupGain in 0.39f..0.43f)
    }

    @Test
    fun autoHeadroom_withBoostAndCancelingCut_yieldsZeroHeadroomAttenuation() {
        val engine = AdaptiveDspEngine(mockHeadphonesContext())
        val sampleRate = 48_000
        engine.configure(AudioFormat(sampleRate, 2, C.ENCODING_PCM_16BIT))

        // +6 dB boost and -6 dB cut at same frequency
        val boost = AcousticNode("boost", "Boost", FilterType.PEAKING, 1000f, 6.0f, 1.0f)
        val cut = AcousticNode("cut", "Cut", FilterType.PEAKING, 1000f, -6.0f, 1.0f)
        engine.updateAcousticNodes(listOf(boost, cut))

        val compositePeakDb = engine.getCompositePeakDb()
        val autoMakeupGain = engine.getAutoMakeupGain()

        assertEquals(0.0f, compositePeakDb, 0.05f)
        assertEquals(1.0f, autoMakeupGain, 0.01f)
    }

    @Test
    fun vinylWarmth_processesFullScaleAudio_withoutClippingOrWrapDiscontinuities() {
        val engine = AdaptiveDspEngine(mockHeadphonesContext())
        val sampleRate = 48_000
        engine.configure(AudioFormat(sampleRate, 2, C.ENCODING_PCM_16BIT))
        engine.setAcousticEnvironmentMode(AcousticEnvironmentMode.VINYL_WARMTH)

        // Generate 2 seconds of 440 Hz tone near full scale (0.95 amplitude)
        val frames = sampleRate * 2
        val input = buildStereoSineBuffer(sampleRate, 440f, frames, 0.95f)

        engine.queueInput(input)
        val output = engine.getOutput()

        assertEquals(frames * 4, output.remaining())

        var maxSample = 0
        var prevL = 0
        var maxDelta = 0

        while (output.hasRemaining()) {
            val sampleL = output.getShort().toInt()
            val sampleR = output.getShort().toInt()

            maxSample = maxOf(maxSample, abs(sampleL), abs(sampleR))
            val delta = abs(sampleL - prevL)
            maxDelta = maxOf(maxDelta, delta)
            prevL = sampleL

            // Ensure no samples clipped or corrupted
            assertTrue("Sample must remain in valid short range", sampleL in -32768..32767)
            assertTrue("Sample must remain in valid short range", sampleR in -32768..32767)
        }

        // Headroom scaling ensures output remains well-behaved and bounded without hard digital clipping
        assertTrue("Output should be present and audible", maxSample > 10_000)
        // Check for continuity: at 440 Hz tone, maximum sample-to-sample difference should be bounded
        // (A 23ms ring-buffer wrap spike would cause a delta > 30,000)
        assertTrue("Adjacent sample delta should be smooth without ring buffer glitch spikes (maxDelta=$maxDelta)", maxDelta < 15_000)
    }

    @Test
    fun vinylWarmth_silenceGating_attenuatesNoiseFloorOnZeroInput() {
        val engine = AdaptiveDspEngine(mockHeadphonesContext())
        val sampleRate = 48_000
        engine.configure(AudioFormat(sampleRate, 2, C.ENCODING_PCM_16BIT))
        engine.setAcousticEnvironmentMode(AcousticEnvironmentMode.VINYL_WARMTH)

        // Feed 1.5 seconds of zeros (silence)
        val frames = (sampleRate * 1.5).toInt()
        val silentBuffer = ByteBuffer.allocateDirect(frames * 4).order(ByteOrder.nativeOrder())
        silentBuffer.position(frames * 4)
        silentBuffer.flip()

        engine.queueInput(silentBuffer)
        val output = engine.getOutput()

        var maxTailSample = 0
        val skipInitialFrames = sampleRate / 2 // Skip initial envelope decay
        var frameIdx = 0

        while (output.hasRemaining()) {
            val sL = abs(output.getShort().toInt())
            val sR = abs(output.getShort().toInt())
            if (frameIdx++ > skipInitialFrames) {
                maxTailSample = maxOf(maxTailSample, sL, sR)
            }
        }

        // The dynamic silence gate should keep background noise floor virtually inaudible during silence (< 150 PCM, -46 dBFS)
        assertTrue("Noise floor during silence must be dynamically gated (maxTail=$maxTailSample)", maxTailSample < 150)
    }

    @Test
    fun vinylWarmth_flushAndReset_clearsStateCleanly() {
        val engine = AdaptiveDspEngine(mockHeadphonesContext())
        val sampleRate = 48_000
        engine.configure(AudioFormat(sampleRate, 2, C.ENCODING_PCM_16BIT))
        engine.setAcousticEnvironmentMode(AcousticEnvironmentMode.VINYL_WARMTH)

        val tone = buildStereoSineBuffer(sampleRate, 1000f, 2048, 0.8f)
        engine.queueInput(tone)
        engine.getOutput()

        // Flush and reset
        engine.flush()
        engine.reset()

        // After reset, reconfigure and ensure first sample has zero residual memory discontinuity
        engine.configure(AudioFormat(sampleRate, 2, C.ENCODING_PCM_16BIT))
        val testBuffer = ByteBuffer.allocateDirect(4).order(ByteOrder.nativeOrder())
        testBuffer.putShort(0.toShort())
        testBuffer.putShort(0.toShort())
        testBuffer.flip()

        engine.queueInput(testBuffer)
        val postResetOut = engine.getOutput()
        val outL = postResetOut.getShort().toInt()
        val outR = postResetOut.getShort().toInt()

        assertEquals("Output after flush and reset on zero input should be clean", 0, outL)
        assertEquals("Output after flush and reset on zero input should be clean", 0, outR)
    }

    @Test
    fun spectralAnalysis_whenDisabled_bypassesFftAndEmitsNoFrames() {
        val engine = AdaptiveDspEngine(mockContext())
        val sampleRate = 48_000
        engine.configure(AudioFormat(sampleRate, 2, C.ENCODING_PCM_16BIT))

        // Disable spectral analysis (e.g. screen off or visualizer inactive)
        engine.setSpectralAnalysisActive(false)
        assertFalse(engine.isSpectralAnalysisActive())

        val tone = buildStereoSineBuffer(sampleRate, frequencyHz = 60f, frames = 12_288, amplitude = 0.72f)
        engine.queueInput(tone)
        engine.getOutput()

        val frame = engine.audioReactiveFrame.value
        assertEquals("Energy should remain zero when spectral analysis is bypassed", 0f, frame.energy, 0.001f)
        assertEquals("Bass should remain zero when spectral analysis is bypassed", 0f, frame.bass, 0.001f)
        assertTrue("Spectral bands should be empty or zero", frame.spectralBands.isEmpty() || frame.spectralBands.all { it == 0f })

        // Re-enable spectral analysis
        engine.setSpectralAnalysisActive(true)
        assertTrue(engine.isSpectralAnalysisActive())

        val tone2 = buildStereoSineBuffer(sampleRate, frequencyHz = 60f, frames = 12_288, amplitude = 0.72f)
        engine.queueInput(tone2)
        engine.getOutput()

        val activeFrame = engine.audioReactiveFrame.value
        assertTrue("Energy should be computed when spectral analysis is re-enabled", activeFrame.energy > 0f)
        assertTrue("Bass should be computed when spectral analysis is re-enabled", activeFrame.bass > 0f)
    }

    @Test
    fun spectralAnalysis_defaultsOff_andRespectsIndependentHapticsGate() {
        val engine = AdaptiveDspEngine(mockContext())
        assertFalse("Spectral analysis must default to off to avoid background CPU burn", engine.isSpectralAnalysisActive())

        engine.setHapticsAnalysisActive(true)
        assertTrue("Haptics gate should enable spectral analysis in foreground", engine.isSpectralAnalysisActive())

        engine.setVisualizerActive(true)
        engine.setHapticsAnalysisActive(false)
        assertTrue("Active visualizer should keep spectral analysis running", engine.isSpectralAnalysisActive())

        engine.setVisualizerActive(false)
        assertFalse("Clearing both gates should disable spectral analysis", engine.isSpectralAnalysisActive())
    }

    private fun buildLeftPannedSineBuffer(
        sampleRate: Int,
        frequencyHz: Float,
        frames: Int,
        amplitude: Float
    ): ByteBuffer {
        val buffer = ByteBuffer.allocateDirect(frames * 4).order(ByteOrder.nativeOrder())
        for (index in 0 until frames) {
            val t = index.toDouble() / sampleRate.toDouble()
            val sample = (sin(2.0 * PI * frequencyHz * t) * amplitude).coerceIn(-0.98, 0.98)
            buffer.putShort((sample * Short.MAX_VALUE).toInt().toShort())
            buffer.putShort(0)
        }
        buffer.flip()
        return buffer
    }

    private fun measureChannelRms(buffer: ByteBuffer): Pair<Float, Float> {
        val copy = buffer.duplicate().order(ByteOrder.nativeOrder())
        var sumSqL = 0.0
        var sumSqR = 0.0
        var count = 0
        while (copy.remaining() >= 4) {
            val l = copy.getShort().toDouble() / 32768.0
            val r = copy.getShort().toDouble() / 32768.0
            sumSqL += l * l
            sumSqR += r * r
            count++
        }
        if (count == 0) return 0f to 0f
        return sqrt(sumSqL / count).toFloat() to sqrt(sumSqR / count).toFloat()
    }

    private fun mockMixedHeadphonesAndSpeakerContext(): Context {
        val context = mockk<Context>()
        val audioManager = mockk<AudioManager>()
        val speaker = mockk<AudioDeviceInfo>()
        val headphones = mockk<AudioDeviceInfo>()

        every { speaker.type } returns AudioDeviceInfo.TYPE_BUILTIN_SPEAKER
        every { speaker.productName } returns "Built-in speaker"
        every { headphones.type } returns AudioDeviceInfo.TYPE_WIRED_HEADPHONES
        every { headphones.productName } returns "Reference IEM"
        every { context.getSystemService(Context.AUDIO_SERVICE) } returns audioManager
        every { audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS) } returns arrayOf(speaker, headphones)
        return context
    }

    @Test
    fun crossfeed_isAutoBypassedOnBuiltInSpeakerOutput() {
        val engine = AdaptiveDspEngine(mockContext())
        engine.configure(AudioFormat(48_000, 2, C.ENCODING_PCM_16BIT))
        engine.setCrossfeedPreset(CrossfeedPreset.CLASSIC_STUDIO)

        assertTrue(engine.isBuiltInSpeakerOutput())
        assertFalse(engine.isCrossfeedEffectivelyActive())

        val input = buildLeftPannedSineBuffer(48_000, 200f, 4096, 0.7f)
        engine.queueInput(input)
        val output = engine.getOutput()
        val (rmsL, rmsR) = measureChannelRms(output)

        assertTrue("Left channel must remain audible (rmsL=$rmsL)", rmsL > 0.2f)
        assertTrue("Right channel must have zero crossfeed on built-in speaker (rmsR=$rmsR)", rmsR < 0.001f)
    }

    @Test
    fun crossfeed_activatesOnHeadphonesWithSpeakerPresent_andIsolatesHighFrequencies() {
        val engine = AdaptiveDspEngine(mockMixedHeadphonesAndSpeakerContext())
        engine.configure(AudioFormat(48_000, 2, C.ENCODING_PCM_16BIT))
        engine.setCrossfeedPreset(CrossfeedPreset.CLASSIC_STUDIO)

        assertFalse(engine.isBuiltInSpeakerOutput())
        assertTrue(engine.isCrossfeedEffectivelyActive())

        val lowTone = buildLeftPannedSineBuffer(48_000, 200f, 4096, 0.7f)
        engine.queueInput(lowTone)
        val (_, lowRmsR) = measureChannelRms(engine.getOutput())
        assertTrue("200 Hz hard-panned Left must crossfeed into Right channel (lowRmsR=$lowRmsR)", lowRmsR > 0.12f)

        engine.flush()
        val highTone = buildLeftPannedSineBuffer(48_000, 8000f, 4096, 0.7f)
        engine.queueInput(highTone)
        val (_, highRmsR) = measureChannelRms(engine.getOutput())
        assertTrue("8 kHz must be strongly attenuated by -6 dB/oct head-shadow filter (highRmsR=$highRmsR)", highRmsR < 0.03f)
        assertTrue("Low frequency crossfeed must significantly exceed high frequency leakage", lowRmsR > highRmsR * 5f)
    }

    @Test
    fun crossfeed_tracksLiveOutputRouteSwitchBetweenHeadphonesAndBuiltInSpeaker() {
        val context = mockk<Context>()
        val audioManager = mockk<AudioManager>()
        val speaker = mockk<AudioDeviceInfo>()
        val headphones = mockk<AudioDeviceInfo>()
        every { speaker.type } returns AudioDeviceInfo.TYPE_BUILTIN_SPEAKER
        every { speaker.productName } returns "Built-in speaker"
        every { headphones.type } returns AudioDeviceInfo.TYPE_WIRED_HEADPHONES
        every { headphones.productName } returns "Wired Headphones"
        every { context.getSystemService(Context.AUDIO_SERVICE) } returns audioManager

        var activeDevices = arrayOf(speaker, headphones)
        every { audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS) } answers { activeDevices }

        val engine = AdaptiveDspEngine(context)
        engine.configure(AudioFormat(48_000, 2, C.ENCODING_PCM_16BIT))
        engine.setCrossfeedPreset(CrossfeedPreset.SUBTLE)

        assertFalse(engine.isBuiltInSpeakerOutput())
        assertTrue(engine.isCrossfeedEffectivelyActive())

        // Switch live to built-in speaker only (unplug headphones)
        activeDevices = arrayOf(speaker)
        engine.detectAndApplyDeviceProfile()

        assertTrue(engine.isBuiltInSpeakerOutput())
        assertFalse(engine.isCrossfeedEffectivelyActive())

        // Drain 8ms smoothing ramp then verify zero crossfeed leakage
        engine.queueInput(buildLeftPannedSineBuffer(48_000, 200f, 2048, 0.7f))
        engine.getOutput()
        engine.queueInput(buildLeftPannedSineBuffer(48_000, 200f, 2048, 0.7f))
        val (_, rmsR) = measureChannelRms(engine.getOutput())
        assertTrue("Crossfeed must bypass cleanly after route switches to built-in speaker (rmsR=$rmsR)", rmsR < 0.001f)
    }

    @Test
    fun crossfeed_processes32BitFloatPcmCleanly() {
        val engine = AdaptiveDspEngine(mockHeadphonesContext())
        val frames = 2048
        engine.configure(AudioFormat(48_000, 2, C.ENCODING_PCM_FLOAT))
        engine.setCrossfeedPreset(CrossfeedPreset.CLASSIC_STUDIO)

        val floatInput = ByteBuffer.allocateDirect(frames * 8).order(ByteOrder.nativeOrder())
        for (i in 0 until frames) {
            val s = (sin(2.0 * PI * 250.0 * i / 48_000.0) * 0.75).toFloat()
            floatInput.putFloat(s)
            floatInput.putFloat(0f)
        }
        floatInput.flip()

        engine.queueInput(floatInput)
        val output = engine.getOutput()
        val (rmsL, rmsR) = measureChannelRms(output)
        assertEquals(frames * 4, output.remaining())
        assertTrue("32-bit float Left output must be audible (rmsL=$rmsL)", rmsL > 0.2f)
        assertTrue("32-bit float crossfeed Right output must be audible (rmsR=$rmsR)", rmsR > 0.12f)
    }

    @Test
    fun losslessStream_zeroLatency_preservesFirstSampleAndExactCount() {
        val engine = AdaptiveDspEngine(mockHeadphonesContext())
        val sampleRate = 48_000
        val frames = 512
        engine.configure(AudioFormat(sampleRate, 2, C.ENCODING_PCM_16BIT))
        engine.setIsLosslessStream(true)

        val input = ByteBuffer.allocateDirect(frames * 4).order(ByteOrder.nativeOrder())
        for (i in 0 until frames) {
            val sample = if (i % 2 == 0) 12_000.toShort() else (-12_000).toShort()
            input.putShort(sample)
            input.putShort(sample)
        }
        input.flip()

        engine.queueInput(input)
        val output = engine.getOutput()
        assertEquals(frames * 4, output.remaining())

        val firstLeft = output.getShort().toInt()
        assertTrue("Lossless stream must not insert leading look-ahead zeros (firstLeft=$firstLeft)", abs(firstLeft) > 8_000)
    }

    @Test
    fun bitPerfectBypass_random16BitPcm_producesBitIdenticalOutput() {
        val engine = AdaptiveDspEngine(mockHeadphonesContext())
        val frames = 512
        val byteCount = frames * 2 * 2
        val rng = Random(42)
        val inputBytes = rng.nextBytes(byteCount)
        val input = ByteBuffer.allocateDirect(byteCount).order(ByteOrder.nativeOrder())
        input.put(inputBytes)
        input.flip()

        engine.setBitPerfect(true)
        engine.configure(AudioFormat(44_100, 2, C.ENCODING_PCM_16BIT))
        assertFalse("Processor should report inactive when bit-perfect bypass is enabled", engine.isActive())

        engine.queueInput(input)
        val output = engine.getOutput()
        val outputBytes = ByteArray(output.remaining())
        output.get(outputBytes)

        assertArrayEquals("16-bit PCM output in bypass mode must be bit-identical to input", inputBytes, outputBytes)
    }

    @Test
    fun bitPerfectBypass_random24BitPcm_producesBitIdenticalOutput() {
        val engine = AdaptiveDspEngine(mockHeadphonesContext())
        val frames = 512
        val byteCount = frames * 2 * 3
        val rng = Random(282)
        val inputBytes = rng.nextBytes(byteCount)
        val input = ByteBuffer.allocateDirect(byteCount).order(ByteOrder.nativeOrder())
        input.put(inputBytes)
        input.flip()

        engine.configure(AudioFormat(96_000, 2, C.ENCODING_PCM_24BIT))
        engine.updateAcousticNodes(emptyList())
        assertFalse("Flat lossless 24-bit PCM should bypass DSP processor", engine.isActive())

        engine.queueInput(input)
        val output = engine.getOutput()
        val outputBytes = ByteArray(output.remaining())
        output.get(outputBytes)

        assertArrayEquals("24-bit PCM output in bypass mode must be bit-identical to input", inputBytes, outputBytes)
    }

    @Test
    fun isActive_reflectsFlatBypassVsActiveDspAndBitPerfectOverride() {
        val engine = AdaptiveDspEngine(mockHeadphonesContext())

        // Lossy 16-bit stream on neutral headphones with spectral analysis off bypasses DSP
        engine.configure(AudioFormat(48_000, 2, C.ENCODING_PCM_16BIT))
        assertFalse("Flat lossy stream without spectral analysis should bypass processor", engine.isActive())

        // Enabling spectral analysis activates the processor for lossy streams
        engine.setSpectralAnalysisActive(true)
        assertTrue("Lossy non-bypassed stream should keep processor active", engine.isActive())

        // Bit-perfect flag disables processor immediately
        engine.setBitPerfect(true)
        assertFalse("Bit-perfect mode must deactivate processor", engine.isActive())

        // Lossless 24-bit with empty or 0 dB flat EQ bypasses processor
        engine.setBitPerfect(false)
        engine.configure(AudioFormat(96_000, 2, C.ENCODING_PCM_24BIT))
        assertFalse("Lossless 24-bit stream with flat EQ must bypass processor", engine.isActive())

        val flatNode = AcousticNode("flat", "Flat", FilterType.PEAKING, 1_000f, 0.0f, 1.0f)
        engine.updateAcousticNodes(listOf(flatNode))
        assertFalse("All-zero dB EQ nodes must keep bypass active", engine.isActive())

        // Non-zero EQ band activates processor
        val boostNode = AcousticNode("bass", "Bass", FilterType.LOW_SHELF, 100f, 3.5f, 0.707f)
        engine.updateAcousticNodes(listOf(boostNode))
        assertTrue("Non-flat EQ band must activate processor", engine.isActive())

        // Returning to empty EQ restores bypass
        engine.updateAcousticNodes(emptyList())
        assertFalse("Clearing EQ nodes must restore bypass", engine.isActive())

        // Acoustic environment, crossfeed, and non-unity ReplayGain activate processor
        engine.setAcousticEnvironmentMode(AcousticEnvironmentMode.VINYL_WARMTH)
        assertTrue("Vinyl warmth environment must activate processor", engine.isActive())
        engine.setAcousticEnvironmentMode(AcousticEnvironmentMode.STUDIO)
        assertFalse(engine.isActive())

        engine.setCrossfeedPreset(CrossfeedPreset.CLASSIC_STUDIO)
        assertTrue("Active headphone crossfeed must activate processor", engine.isActive())
        engine.setCrossfeedPreset(CrossfeedPreset.OFF)
        assertFalse(engine.isActive())

        engine.setReplayGainConfig(
            mode = ReplayGainMode.TRACK,
            preampDb = 0f,
            preventClipping = true,
            isBitPerfect = false
        )
        engine.setReplayGainTrackData(
            trackGainDb = -4.5,
            albumGainDb = null,
            trackPeak = 0.95,
            albumPeak = null,
            isSequentialAlbumPlay = false
        )
        assertTrue("Active ReplayGain scaling must activate processor", engine.isActive())

        // Bit-perfect overrides all active DSP settings
        engine.updateAcousticNodes(listOf(boostNode))
        engine.setAcousticEnvironmentMode(AcousticEnvironmentMode.CONCERT_HALL)
        engine.setBitPerfect(true)
        assertFalse("Bit-perfect must override EQ, environment, and ReplayGain", engine.isActive())
    }

    @Test
    fun signalPathState_emitsAccurateTransitionsForFormatDspAndRoute() {
        val engine = AdaptiveDspEngine(mockHeadphonesContext())

        engine.setInputStreamInfo(codec = "FLAC", isLossless = true)
        engine.configure(AudioFormat(96_000, 2, C.ENCODING_PCM_24BIT))
        engine.updateOutputRouteState(
            routeLabel = "USB DAC",
            isDirectOutput = true,
            isOffloadActive = true
        )

        val bypassState = engine.signalPathState.value
        assertEquals("FLAC", bypassState.inputCodec)
        assertEquals(24, bypassState.inputBitDepth)
        assertEquals(96_000, bypassState.inputSampleRateHz)
        assertEquals(SignalPathDspMode.DIRECT_BIT_PERFECT_BYPASS, bypassState.dspMode)
        assertTrue(bypassState.isBitPerfectBypass)
        assertEquals(0, bypassState.activeEqBandCount)
        assertEquals(24, bypassState.outputBitDepth)
        assertEquals(96_000, bypassState.outputSampleRateHz)
        assertEquals("USB DAC", bypassState.outputRouteLabel)
        assertTrue(bypassState.isDirectOutput)
        assertTrue(bypassState.isOffloadActive)

        // Activate 2 non-flat EQ bands (plus 1 flat 0 dB band) and reconfigure for DSP output
        val bands = listOf(
            AcousticNode("b1", "Low", FilterType.LOW_SHELF, 80f, 3.0f, 0.707f),
            AcousticNode("b2", "Mid", FilterType.PEAKING, 1_000f, 0.0f, 1.0f),
            AcousticNode("b3", "High", FilterType.HIGH_SHELF, 8_000f, -2.0f, 0.707f)
        )
        engine.updateAcousticNodes(bands)
        engine.configure(AudioFormat(96_000, 2, C.ENCODING_PCM_24BIT))
        engine.updateOutputRouteState(
            routeLabel = "USB DAC",
            isDirectOutput = false,
            isOffloadActive = false
        )

        val activeState = engine.signalPathState.value
        assertEquals(SignalPathDspMode.FLOAT_32_PEQ_ACTIVE, activeState.dspMode)
        assertFalse(activeState.isBitPerfectBypass)
        assertEquals(2, activeState.activeEqBandCount)
        assertEquals(16, activeState.outputBitDepth)
        assertEquals(96_000, activeState.outputSampleRateHz)
        assertFalse(activeState.isDirectOutput)
        assertFalse(activeState.isOffloadActive)

        // Re-enable bit-perfect bypass
        engine.setBitPerfect(true)
        engine.configure(AudioFormat(96_000, 2, C.ENCODING_PCM_24BIT))
        val reBypassedState = engine.signalPathState.value
        assertEquals(SignalPathDspMode.DIRECT_BIT_PERFECT_BYPASS, reBypassedState.dspMode)
        assertTrue(reBypassedState.isBitPerfectBypass)
        assertEquals(0, reBypassedState.activeEqBandCount)
        assertEquals(24, reBypassedState.outputBitDepth)
    }

    private fun mockSpeakerPlusExternalDeviceContext(
        deviceType: Int,
        productName: String,
        extraDevices: List<Pair<Int, String>> = emptyList()
    ): Context {
        val context = mockk<Context>()
        val audioManager = mockk<AudioManager>()
        val speaker = mockk<AudioDeviceInfo>()
        every { speaker.type } returns AudioDeviceInfo.TYPE_BUILTIN_SPEAKER
        every { speaker.productName } returns "Built-in speaker"

        val primaryExternal = mockk<AudioDeviceInfo>()
        every { primaryExternal.type } returns deviceType
        every { primaryExternal.productName } returns productName

        val allDevices = buildList {
            add(speaker)
            add(primaryExternal)
            extraDevices.forEach { (type, name) ->
                val extra = mockk<AudioDeviceInfo>()
                every { extra.type } returns type
                every { extra.productName } returns name
                add(extra)
            }
        }.toTypedArray()

        every { context.getSystemService(Context.AUDIO_SERVICE) } returns audioManager
        every { audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS) } returns allDevices
        return context
    }

    @Test
    fun deviceCompensation_usbDacWithSpeakerPresent_doesNotApplyBuiltInSpeakerLowCut() {
        val sampleRate = 48_000
        // Measure sub-bass (50 Hz) steady-state RMS on USB DAC alongside built-in speaker.
        // With the old `isBuiltIn` bug, the -6 dB @ 150 Hz speaker low-shelf strongly attenuated 50 Hz.
        val usbEngine = AdaptiveDspEngine(
            mockSpeakerPlusExternalDeviceContext(AudioDeviceInfo.TYPE_USB_DEVICE, "USB-C HiFi DAC")
        )
        usbEngine.setSpectralAnalysisActive(false)
        usbEngine.setIsLosslessStream(false) // Force active DSP path so deviceCompensationFilters run
        usbEngine.configure(AudioFormat(sampleRate, 2, C.ENCODING_PCM_16BIT))

        val usbInput = buildStereoSineBuffer(sampleRate, frequencyHz = 50f, frames = 8_192, amplitude = 0.5f)
        usbEngine.queueInput(usbInput)
        val (usbRmsL, _) = measureChannelRms(usbEngine.getOutput())

        // Compare against built-in speaker alone where the -6 dB @ 150 Hz low-shelf IS expected
        val speakerEngine = AdaptiveDspEngine(mockContext())
        speakerEngine.setSpectralAnalysisActive(false)
        speakerEngine.setIsLosslessStream(false)
        speakerEngine.configure(AudioFormat(sampleRate, 2, C.ENCODING_PCM_16BIT))

        val speakerInput = buildStereoSineBuffer(sampleRate, frequencyHz = 50f, frames = 8_192, amplitude = 0.5f)
        speakerEngine.queueInput(speakerInput)
        val (speakerRmsL, _) = measureChannelRms(speakerEngine.getOutput())

        val expectedSineRms = 0.5f / sqrt(2f) // ~0.3535f
        assertEquals("USB DAC route label should be detected", "USB DAC", usbEngine.signalPathState.value.outputRouteLabel)
        assertFalse("USB DAC must not report built-in speaker output", usbEngine.isBuiltInSpeakerOutput())
        assertTrue(
            "USB DAC 50 Hz response must remain flat without speaker low-cut (usbRmsL=$usbRmsL, expected=$expectedSineRms)",
            abs(usbRmsL - expectedSineRms) < 0.01f
        )
        assertTrue(
            "USB DAC 50 Hz level must exceed built-in speaker compensated level (usb=$usbRmsL, speaker=$speakerRmsL)",
            usbRmsL > speakerRmsL * 1.25f
        )
    }

    @Test
    fun bitPerfect_withSpectralAnalysisAndEqActive_preservesInputSamplesUnmodified() {
        val sampleRate = 48_000
        val engine = AdaptiveDspEngine(
            mockSpeakerPlusExternalDeviceContext(AudioDeviceInfo.TYPE_USB_DEVICE, "USB-C HiFi DAC")
        )
        engine.setSpectralAnalysisActive(true)
        engine.setIsLosslessStream(false)
        engine.updateAcousticNodes(
            listOf(AcousticNode("boost", "Sub", FilterType.LOW_SHELF, 100f, 6.0f, 0.707f))
        )
        engine.setBitPerfect(true)
        engine.configure(AudioFormat(sampleRate, 2, C.ENCODING_PCM_16BIT))

        val input = buildLeftPannedSineBuffer(sampleRate, frequencyHz = 120f, frames = 2_048, amplitude = 0.7f)
        val expectedBytes = ByteArray(input.remaining())
        input.duplicate().get(expectedBytes)

        engine.queueInput(input)
        val output = engine.getOutput()
        val actualBytes = ByteArray(output.remaining())
        output.get(actualBytes)

        assertArrayEquals(
            "Bit-perfect mode must preserve 16-bit PCM bit-for-bit even with active EQ and spectral analysis",
            expectedBytes,
            actualBytes
        )
    }

    @Test
    fun deviceCompensation_wiredAuxWithBluetoothAndSpeakerPresent_skipsSpeakerAndBluetoothFilters() {
        val sampleRate = 48_000
        val auxEngine = AdaptiveDspEngine(
            mockSpeakerPlusExternalDeviceContext(
                deviceType = AudioDeviceInfo.TYPE_AUX_LINE,
                productName = "3.5mm AUX Out",
                extraDevices = listOf(AudioDeviceInfo.TYPE_BLUETOOTH_A2DP to "Idle BT Headphones")
            )
        )
        auxEngine.setSpectralAnalysisActive(false)
        auxEngine.setIsLosslessStream(false)
        auxEngine.configure(AudioFormat(sampleRate, 2, C.ENCODING_PCM_16BIT))

        // Test both low-bass (100 Hz - speaker cut region) and high-treble (12 kHz - BT boost region)
        val lowInput = buildStereoSineBuffer(sampleRate, frequencyHz = 100f, frames = 8_192, amplitude = 0.5f)
        auxEngine.queueInput(lowInput)
        val (lowRmsL, _) = measureChannelRms(auxEngine.getOutput())

        auxEngine.flush()
        val highInput = buildStereoSineBuffer(sampleRate, frequencyHz = 12_000f, frames = 8_192, amplitude = 0.5f)
        auxEngine.queueInput(highInput)
        val (highRmsL, _) = measureChannelRms(auxEngine.getOutput())

        val expectedSineRms = 0.5f / sqrt(2f)
        assertEquals("AUX line should resolve as Wired Headphones", "Wired Headphones", auxEngine.signalPathState.value.outputRouteLabel)
        assertTrue("AUX 100 Hz must be flat (lowRmsL=$lowRmsL)", abs(lowRmsL - expectedSineRms) < 0.01f)
        assertTrue("AUX 12 kHz must not receive Bluetooth shelf boost (highRmsL=$highRmsL)", abs(highRmsL - expectedSineRms) < 0.02f)
    }

    @Test
    fun usbDeviceAndWiredHeadset_enableHeadphoneStereoWideningWhenActiveDspEnabled() {
        val sampleRate = 48_000
        for (type in listOf(AudioDeviceInfo.TYPE_USB_DEVICE, AudioDeviceInfo.TYPE_WIRED_HEADSET)) {
            val engine = AdaptiveDspEngine(mockSpeakerPlusExternalDeviceContext(type, "External DAC"))
            engine.setSpectralAnalysisActive(false)
            engine.setIsLosslessStream(false)
            // Apply an active EQ node so the DSP pipeline runs rather than hitting flat bypass.
            engine.updateAcousticNodes(
                listOf(AcousticNode("widen_probe", "Mid", FilterType.PEAKING, 1_000f, 0.5f, 1.0f))
            )
            engine.configure(AudioFormat(sampleRate, 2, C.ENCODING_PCM_16BIT))

            val input = buildLeftPannedSineBuffer(sampleRate, 400f, 1_024, 0.7f)
            engine.queueInput(input)
            val (_, rmsR) = measureChannelRms(engine.getOutput())

            // Active DSP headphone widening introduces subtle -0.01 * L into R (R != 0)
            assertTrue("Headphone widening should recognize device type $type (rmsR=$rmsR)", rmsR > 0.002f)
        }
    }

    @Test
    fun lossyStream_flatOnNeutralHeadphonesWithoutSpectral_bypassesDspAndPreservesSamples() {
        val sampleRate = 48_000
        for (type in listOf(
            AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
            AudioDeviceInfo.TYPE_USB_DEVICE,
            AudioDeviceInfo.TYPE_WIRED_HEADPHONES
        )) {
            val engine = AdaptiveDspEngine(mockSpeakerPlusExternalDeviceContext(type, "Neutral Output"))
            engine.setSpectralAnalysisActive(false)
            engine.setIsLosslessStream(false)
            engine.configure(AudioFormat(sampleRate, 2, C.ENCODING_PCM_16BIT))

            assertFalse("Flat lossy stream without spectral analysis should bypass DSP for type=$type", engine.isActive())
            assertEquals(
                SignalPathDspMode.DIRECT_BIT_PERFECT_BYPASS,
                engine.signalPathState.value.dspMode
            )

            val input = buildLeftPannedSineBuffer(sampleRate, 400f, 1_024, 0.7f)
            val expectedBytes = ByteArray(input.remaining())
            input.duplicate().get(expectedBytes)

            engine.queueInput(input)
            val output = engine.getOutput()
            val actualBytes = ByteArray(output.remaining())
            output.get(actualBytes)

            assertArrayEquals(
                "Bypassed flat lossy stream must pass PCM bytes through unmodified for type=$type",
                expectedBytes,
                actualBytes
            )
        }
    }

    @Test
    fun lossyStream_staysActiveForBuiltInSpeakerSpectralAnalysisOrNonFlatEq() {
        val sampleRate = 48_000

        // 1. Built-in speaker has device compensation filters -> stays active
        val speakerEngine = AdaptiveDspEngine(mockContext())
        speakerEngine.setSpectralAnalysisActive(false)
        speakerEngine.setIsLosslessStream(false)
        speakerEngine.configure(AudioFormat(sampleRate, 2, C.ENCODING_PCM_16BIT))
        assertTrue("Built-in speaker device compensation must keep lossy DSP active", speakerEngine.isActive())

        // 2. Neutral headphones with active spectral analysis -> stays active and emits flow updates
        val btEngine = AdaptiveDspEngine(
            mockSpeakerPlusExternalDeviceContext(AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, "BT Headphones")
        )
        btEngine.setSpectralAnalysisActive(false)
        btEngine.setIsLosslessStream(false)
        btEngine.configure(AudioFormat(sampleRate, 2, C.ENCODING_PCM_16BIT))
        assertFalse(btEngine.isActive())
        assertFalse(btEngine.spectralAnalysisActiveFlow.value)

        btEngine.setSpectralAnalysisActive(true)
        assertTrue("Active spectral analysis must activate lossy DSP", btEngine.isActive())
        assertTrue(btEngine.spectralAnalysisActiveFlow.value)
        assertEquals(SignalPathDspMode.FLOAT_32_PEQ_ACTIVE, btEngine.signalPathState.value.dspMode)

        btEngine.setSpectralAnalysisActive(false)
        assertFalse("Disabling spectral analysis should restore flat lossy bypass", btEngine.isActive())
        assertFalse(btEngine.spectralAnalysisActiveFlow.value)

        // 3. Non-flat EQ keeps lossy DSP active
        btEngine.updateAcousticNodes(
            listOf(AcousticNode("eq1", "Bass", FilterType.LOW_SHELF, 100f, 3.0f, 0.707f))
        )
        assertTrue("Non-flat EQ must keep lossy DSP active", btEngine.isActive())
    }

    @Test
    fun userPreampDb_scalesOutputRmsAndResetsOnBypass() {
        val sampleRate = 48_000
        val engine = AdaptiveDspEngine(mockHeadphonesContext())
        engine.setSpectralAnalysisActive(false)
        engine.setIsLosslessStream(false)
        engine.configure(AudioFormat(sampleRate, 2, C.ENCODING_PCM_16BIT))

        // Baseline at 0 dB trim
        engine.setUserPreampDb(0f)
        engine.queueInput(buildStereoSineBuffer(sampleRate, 1_000f, 4_096, 0.5f))
        val (baseRms, _) = measureChannelRms(engine.getOutput())

        // -6 dB trim -> settle past 8 ms slew (~384 frames), then measure steady-state window
        engine.setUserPreampDb(-6f)
        engine.queueInput(buildStereoSineBuffer(sampleRate, 1_000f, 2_048, 0.5f))
        engine.getOutput()
        engine.queueInput(buildStereoSineBuffer(sampleRate, 1_000f, 4_096, 0.5f))
        val (trimmedRms, _) = measureChannelRms(engine.getOutput())

        val ratio = trimmedRms / baseRms.coerceAtLeast(1e-6f)
        assertEquals("User preamp -6 dB should halve output RMS", 0.501f, ratio, 0.04f)
        assertEquals(-6f, engine.getUserPreampDb(), 0.01f)

        // Lossless flat stream with non-zero user preamp trim must stay active (not bypassed)
        engine.setIsLosslessStream(true)
        engine.setUserPreampDb(-6f)
        assertTrue("Non-zero userPreampDb must keep DSP active on lossless stream", engine.isActive())
        engine.setUserPreampDb(0f)
        // Drain 8 ms slew so currentUserPreampGain settles cleanly back to unity before bypass check
        engine.queueInput(buildStereoSineBuffer(sampleRate, 1_000f, 2_048, 0.5f))
        engine.getOutput()
        assertFalse("Zero userPreampDb on flat lossless stream restores bypass", engine.isActive())
    }

    @Test
    fun autoHeadroom_poolsNegativeReplayGainToAvoidDoubleCut() {
        val sampleRate = 48_000
        val engine = AdaptiveDspEngine(mockHeadphonesContext())
        engine.configure(AudioFormat(sampleRate, 2, C.ENCODING_PCM_16BIT))

        // ReplayGain = -8 dB gives 8 dB of existing headroom
        engine.setReplayGainConfig(
            mode = ReplayGainMode.TRACK,
            preampDb = 0f,
            preventClipping = true,
            isBitPerfect = false
        )
        engine.setReplayGainTrackData(
            trackGainDb = -8.0,
            albumGainDb = null,
            trackPeak = 1.0,
            albumPeak = null,
            isSequentialAlbumPlay = false
        )

        // +6 dB EQ boost fits completely inside the 8 dB ReplayGain headroom
        val boost = AcousticNode("bass", "Bass Boost", FilterType.PEAKING, 100f, 6.0f, 1.0f)
        engine.updateAcousticNodes(listOf(boost))

        assertEquals(6.0f, engine.getCompositePeakDb(), 0.1f)
        assertEquals("Negative RG headroom must absorb +6 dB boost without double-cutting", 0.0f, engine.getEffectiveAutoMakeupDb(), 0.05f)
        assertEquals(1.0f, engine.getAutoMakeupGain(), 0.01f)

        // +10 dB EQ boost exceeds 8 dB headroom by only ~2 dB -> only -2 dB auto-cut needed
        val bigBoost = AcousticNode("bass2", "Big Bass", FilterType.PEAKING, 100f, 10.0f, 1.0f)
        engine.updateAcousticNodes(listOf(bigBoost))
        assertEquals(-2.0f, engine.getEffectiveAutoMakeupDb(), 0.15f)
    }

    @Test
    fun deviceCompensation_bluetoothIsNeutralAndSpeakerAccountsForClarityHeadroom() {
        val sampleRate = 48_000
        val btEngine = AdaptiveDspEngine(
            mockSpeakerPlusExternalDeviceContext(AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, "BT Headphones")
        )
        btEngine.setSpectralAnalysisActive(false)
        btEngine.setIsLosslessStream(false)
        btEngine.configure(AudioFormat(sampleRate, 2, C.ENCODING_PCM_16BIT))

        // Bluetooth must have zero hidden +2.5 dB @ 12 kHz treble boost
        btEngine.queueInput(buildStereoSineBuffer(sampleRate, 12_000f, 8_192, 0.5f))
        val (btRms12k, _) = measureChannelRms(btEngine.getOutput())
        val expectedSineRms = 0.5f / sqrt(2f)
        assertEquals("Bluetooth 12 kHz must stay neutral without hidden high-shelf boost", expectedSineRms, btRms12k, 0.02f)
        assertFalse("Bluetooth should report no device compensation active", btEngine.signalPathState.value.deviceCompensationActive)

        // Built-in speaker accounts for its softened +1.5 dB @ 2.8 kHz clarity filter in auto-headroom
        val speakerEngine = AdaptiveDspEngine(mockContext())
        speakerEngine.setSpectralAnalysisActive(false)
        speakerEngine.setIsLosslessStream(false)
        speakerEngine.configure(AudioFormat(sampleRate, 2, C.ENCODING_PCM_16BIT))
        assertTrue("Built-in speaker should report device compensation active", speakerEngine.signalPathState.value.deviceCompensationActive)
        assertEquals(-1.5f, speakerEngine.getEffectiveAutoMakeupDb(), 0.15f)
    }

    @Test
    fun softKneeSafetyLimiter_staysLinearBelowThresholdAndRoundsOvers() {
        val sampleRate = 48_000
        val engine = AdaptiveDspEngine(mockHeadphonesContext())
        engine.setSpectralAnalysisActive(false)
        engine.setIsLosslessStream(false)
        engine.configure(AudioFormat(sampleRate, 2, C.ENCODING_PCM_16BIT))

        // Hot boost via user preamp (+6 dB) with 0.90f sine -> transient overs must stay strictly <= 1.0f
        engine.setUserPreampDb(6f)
        engine.queueInput(buildStereoSineBuffer(sampleRate, 1_000f, 4_096, 0.90f))
        val peak = maxOutputPeak(engine.getOutput())
        assertTrue("Soft-knee safety limiter must bound boosted peaks <= 1.0f (peak=$peak)", peak <= 1.0001f)
        assertTrue("Boosted audio must remain loud and active (peak=$peak)", peak > 0.85f)
    }

    @Test
    fun tpdfDither_preservesExactZeroSilenceAndBitPerfectBypass() {
        val sampleRate = 48_000
        val engine = AdaptiveDspEngine(mockHeadphonesContext())
        engine.setSpectralAnalysisActive(false)
        engine.setIsLosslessStream(false)
        engine.configure(AudioFormat(sampleRate, 2, C.ENCODING_PCM_16BIT))

        val silence = ByteBuffer.allocateDirect(512 * 4).order(ByteOrder.nativeOrder())
        silence.position(512 * 4)
        silence.flip()
        engine.queueInput(silence)
        val out = engine.getOutput()
        while (out.hasRemaining()) {
            assertEquals("Silence-gated TPDF dither must keep digital zero at 0", 0, out.getShort().toInt())
        }
    }

    @Test
    fun autoMakeupGain_slewsSmoothlyWithoutLargeStepDiscontinuity() {
        val sampleRate = 48_000
        val engine = AdaptiveDspEngine(mockHeadphonesContext())
        engine.setSpectralAnalysisActive(false)
        engine.setIsLosslessStream(false)
        engine.configure(AudioFormat(sampleRate, 2, C.ENCODING_PCM_16BIT))

        // Helper generating a phase-continuous stereo sine segment starting at frameOffset
        fun buildPhaseContinuousSine(frameOffset: Int, frames: Int): ByteBuffer {
            val buf = ByteBuffer.allocateDirect(frames * 4).order(ByteOrder.nativeOrder())
            for (i in 0 until frames) {
                val t = (frameOffset + i).toDouble() / sampleRate.toDouble()
                val pcm = (sin(2.0 * PI * 100.0 * t) * 0.8 * Short.MAX_VALUE).toInt().toShort()
                buf.putShort(pcm)
                buf.putShort(pcm)
            }
            buf.flip()
            return buf
        }

        // Prime steady 100 Hz sine at 0.8f
        engine.queueInput(buildPhaseContinuousSine(frameOffset = 0, frames = 2_048))
        val preOut = engine.getOutput()
        var lastSample = 0
        while (preOut.remaining() >= 4) {
            lastSample = preOut.getShort().toInt()
            preOut.getShort()
        }

        // Jump suddenly to +10 dB boost (large autoMakeupGain cut) and feed phase-continuous audio
        engine.updateAcousticNodes(listOf(AcousticNode("jump", "Jump", FilterType.PEAKING, 1_000f, 10f, 1.0f)))
        engine.queueInput(buildPhaseContinuousSine(frameOffset = 2_048, frames = 1_024))
        val postOut = engine.getOutput()
        var maxDelta = 0
        while (postOut.remaining() >= 4) {
            val l = postOut.getShort().toInt()
            postOut.getShort()
            maxDelta = max(maxDelta, abs(l - lastSample))
            lastSample = l
        }
        assertTrue("Slewed autoMakeupGain transition must avoid click spikes (maxDelta=$maxDelta)", maxDelta < 1_500)
    }
}
