package com.tigerplayer.engine.dsp

import com.tigerplayer.engine.FilterType
import com.tigerplayer.engine.StateVariableFilter
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import kotlin.math.PI
import kotlin.math.sin
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StateVariableFilterTest {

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
}
