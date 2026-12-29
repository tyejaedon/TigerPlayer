package com.tigerplayer.engine.dsp

import com.tigerplayer.engine.FilterType
import com.tigerplayer.engine.StateVariableFilter
import com.tigerplayer.utils.BiquadDesigner
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import kotlin.math.PI
import kotlin.math.log10
import kotlin.math.sin
import kotlin.math.sqrt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StateVariableFilterTest {

    private fun measureSteadyStateGainDb(
        type: FilterType,
        sampleRate: Int,
        cutoffHz: Float,
        gainDb: Float,
        q: Float,
        testFreqHz: Float
    ): Float {
        val svf = StateVariableFilter(type, sampleRate, cutoffHz, gainDb, q)
        val warmup = sampleRate / 2
        val measure = sampleRate / 2
        var inSumSq = 0.0
        var outSumSq = 0.0

        for (i in 0 until warmup + measure) {
            val sample = sin(2.0 * PI * testFreqHz * i / sampleRate).toFloat() * 0.25f
            val out = svf.process(sample, 0)
            if (i >= warmup) {
                inSumSq += sample.toDouble() * sample.toDouble()
                outSumSq += out.toDouble() * out.toDouble()
            }
        }

        val ratio = sqrt(outSumSq / inSumSq.coerceAtLeast(1e-18))
        return (20.0 * log10(ratio.coerceAtLeast(1e-12))).toFloat()
    }

    @Test
    fun `peaking filter matches BiquadDesigner full dB gain at center frequency`() {
        val sampleRate = 48_000
        for (gainDb in listOf(-6f, 0f, 6f, 12f)) {
            val measured = measureSteadyStateGainDb(FilterType.PEAKING, sampleRate, 1_000f, gainDb, 1.41f, 1_000f)
            val expected = BiquadDesigner.magnitudeAt(
                1_000f,
                BiquadDesigner.design(FilterType.PEAKING, 1_000f, gainDb, 1.41f, sampleRate.toFloat()),
                sampleRate.toFloat()
            )
            assertEquals("PEAKING at 1kHz for ${gainDb}dB", expected, measured, 0.15f)
        }
    }

    @Test
    fun `low shelf matches BiquadDesigner full dB gain in passband`() {
        val sampleRate = 48_000
        for (gainDb in listOf(-6f, 0f, 6f)) {
            val measured = measureSteadyStateGainDb(FilterType.LOW_SHELF, sampleRate, 350f, gainDb, 0.707f, 30f)
            val expected = BiquadDesigner.magnitudeAt(
                30f,
                BiquadDesigner.design(FilterType.LOW_SHELF, 350f, gainDb, 0.707f, sampleRate.toFloat()),
                sampleRate.toFloat()
            )
            assertEquals("LOW_SHELF at 30Hz for ${gainDb}dB", expected, measured, 0.2f)
        }
    }

    @Test
    fun `high shelf matches BiquadDesigner full dB gain in passband`() {
        val sampleRate = 48_000
        for (gainDb in listOf(-6f, 0f, 6f)) {
            val measured = measureSteadyStateGainDb(FilterType.HIGH_SHELF, sampleRate, 2_000f, gainDb, 0.707f, 16_000f)
            val expected = BiquadDesigner.magnitudeAt(
                16_000f,
                BiquadDesigner.design(FilterType.HIGH_SHELF, 2_000f, gainDb, 0.707f, sampleRate.toFloat()),
                sampleRate.toFloat()
            )
            assertEquals("HIGH_SHELF at 16kHz for ${gainDb}dB", expected, measured, 0.2f)
        }
    }

    @Test
    fun `process handles 6-channel surround audio without throwing or leaking NaN`() {
        val svf = StateVariableFilter(FilterType.PEAKING, 48_000, 1_000f, 4.5f, 1.41f)

        for (frame in 0 until 2_048) {
            for (ch in 0 until 6) {
                val sample = sin(2.0 * PI * 440.0 * frame / 48_000.0).toFloat() * 0.5f
                val out = svf.process(sample, ch)
                assertTrue("Channel $ch sample $frame must be finite", out.isFinite())
            }
        }
    }

    @Test
    fun `concurrent updateParameters and process stays finite without race exceptions`() {
        val svf = StateVariableFilter(FilterType.LOW_SHELF, 48_000, 150f, 0f, 0.707f)
        val latch = CountDownLatch(1)
        var writerError: Throwable? = null
        var readerError: Throwable? = null

        val writer = thread {
            try {
                latch.await()
                for (i in 0 until 5_000) {
                    val freq = 80f + (i % 500) * 10f
                    val gain = ((i % 24) - 12).toFloat()
                    svf.updateParameters(freq, gain, 1.0f, 48_000)
                }
            } catch (t: Throwable) {
                writerError = t
            }
        }

        val reader = thread {
            try {
                latch.await()
                for (i in 0 until 20_000) {
                    val x = sin(2.0 * PI * 300.0 * i / 48_000.0).toFloat() * 0.4f
                    val yL = svf.process(x, 0)
                    val yR = svf.process(x, 1)
                    assertFalse("Left output became non-finite at $i", !yL.isFinite())
                    assertFalse("Right output became non-finite at $i", !yR.isFinite())
                }
            } catch (t: Throwable) {
                readerError = t
            }
        }

        latch.countDown()
        writer.join(TimeUnit.SECONDS.toMillis(10))
        reader.join(TimeUnit.SECONDS.toMillis(10))

        assertTrue("Writer error: $writerError", writerError == null)
        assertTrue("Reader error: $readerError", readerError == null)
    }

    @Test
    fun `smoothing time constant stays consistent across 44_1kHz and 192kHz`() {
        fun steadyRatioAfterMs(sampleRate: Int, ms: Float): Float {
            val svf = StateVariableFilter(FilterType.PEAKING, sampleRate, 1_000f, 0f, 1.0f)
            // Warm up at 0 dB
            val warmupFrames = (sampleRate * 0.02f).toInt()
            for (i in 0 until warmupFrames) {
                svf.process(sin(2.0 * PI * 1_000.0 * i / sampleRate).toFloat() * 0.25f, 0)
            }
            svf.updateParameters(1_000f, 6f, 1.0f, sampleRate)
            val transitionFrames = (sampleRate * ms / 1000f).toInt()
            var lastInSq = 0.0
            var lastOutSq = 0.0
            val measureFrames = (sampleRate * 0.005f).toInt()
            for (i in 0 until transitionFrames + measureFrames) {
                val x = sin(2.0 * PI * 1_000.0 * (warmupFrames + i) / sampleRate).toFloat() * 0.25f
                val y = svf.process(x, 0)
                if (i >= transitionFrames) {
                    lastInSq += x.toDouble() * x.toDouble()
                    lastOutSq += y.toDouble() * y.toDouble()
                }
            }
            return sqrt(lastOutSq / lastInSq.coerceAtLeast(1e-18)).toFloat()
        }

        val r44 = steadyRatioAfterMs(44_100, 6f)
        val r192 = steadyRatioAfterMs(192_000, 6f)
        assertEquals("6 ms smoothing progress must match across 44.1 kHz and 192 kHz", r44, r192, 0.15f)
    }
}
