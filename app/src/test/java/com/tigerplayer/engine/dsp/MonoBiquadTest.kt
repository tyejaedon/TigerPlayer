package com.tigerplayer.engine.dsp

import com.tigerplayer.engine.MonoBiquad
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import org.junit.Assert.assertTrue
import org.junit.Test

class MonoBiquadTest {

    private fun measureRms(freqHz: Float, filter: MonoBiquad, sampleRate: Int = 48_000): Float {
        filter.reset()
        val warmup = 4_096
        val measure = 4_096
        var sumSq = 0.0
        for (i in 0 until warmup + measure) {
            val x = sin(2.0 * PI * freqHz * i / sampleRate).toFloat()
            val y = filter.process(x)
            assertTrue("Filter output must remain finite", y.isFinite())
            if (i >= warmup) {
                sumSq += y * y
            }
        }
        return kotlin.math.sqrt(sumSq / measure).toFloat()
    }

    @Test
    fun `configureBandPass passes center frequency and attenuates out-of-band frequencies stably`() {
        val biquad = MonoBiquad()
        biquad.configureBandPass(sampleRate = 48_000f, centerHz = 1_000f, q = 1.35f)

        val passbandRms = measureRms(1_000f, biquad)
        val lowStopRms = measureRms(60f, biquad)
        val highStopRms = measureRms(12_000f, biquad)

        // Pure 0dBFS sine wave has RMS ~0.707; 0dB bandpass center should preserve ~0.707
        assertTrue("Passband RMS expected ~0.707, got $passbandRms", passbandRms in 0.65f..0.75f)
        assertTrue("Low frequency should be strongly attenuated ($lowStopRms)", lowStopRms < 0.08f)
        assertTrue("High frequency should be strongly attenuated ($highStopRms)", highStopRms < 0.08f)
    }
}
