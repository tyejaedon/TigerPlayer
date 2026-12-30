package com.tigerplayer.engine

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.sin
import org.junit.Assert.assertTrue
import org.junit.Test

class PrismIsolatorTest {

    @Test
    fun center_only_signal_is_suppressed_when_only_instruments_enabled() {
        val prism = PrismIsolator()
        prism.configure(48_000)

        var energy = 0f
        val frames = 4096
        for (i in 0 until frames) {
            val t = i / 48_000f
            val centerVoice = sin((2.0 * PI * 1100.0 * t)).toFloat() * 0.6f
            prism.process(
                left = centerVoice,
                right = centerVoice,
                channels = 2,
                vocalsGain = 0f,
                beatsGain = 0f,
                instrumentsGain = 1f
            )
            energy += abs(prism.outL) + abs(prism.outR)
        }

        assertTrue("Center content should remain strongly suppressed in instruments-only mode", energy / frames < 0.06f)
    }

    @Test
    fun low_frequency_content_survives_when_beats_enabled() {
        val prism = PrismIsolator()
        prism.configure(48_000)

        var beatsEnergy = 0f
        val frames = 4096
        for (i in 0 until frames) {
            val t = i / 48_000f
            val bass = sin((2.0 * PI * 60.0 * t)).toFloat() * 0.75f
            prism.process(
                left = bass,
                right = bass,
                channels = 2,
                vocalsGain = 0f,
                beatsGain = 1f,
                instrumentsGain = 0f
            )
            beatsEnergy += abs(prism.outL) + abs(prism.outR)
        }

        assertTrue("Bass stem should remain audible in beats-only mode", beatsEnergy / frames > 0.12f)
    }

    @Test
    fun hot_input_stays_bounded_with_all_stems_enabled() {
        val prism = PrismIsolator()
        prism.configure(48_000)

        var peak = 0f
        val frames = 16_384
        for (i in 0 until frames) {
            val t = i / 48_000f
            val bass = sin((2.0 * PI * 60.0 * t)).toFloat() * 0.92f
            val vocal = sin((2.0 * PI * 1400.0 * t)).toFloat() * 0.88f
            val high = sin((2.0 * PI * 5200.0 * t)).toFloat() * 0.82f
            val left = (bass + vocal + high).coerceIn(-1f, 1f)
            val right = (bass + vocal - high).coerceIn(-1f, 1f)

            prism.process(
                left = left,
                right = right,
                channels = 2,
                vocalsGain = 1f,
                beatsGain = 1f,
                instrumentsGain = 1f
            )
            peak = max(peak, max(abs(prism.outL), abs(prism.outR)))
        }

        assertTrue("Prism output should stay safely bounded", peak <= 1.0f)
    }

    @Test
    fun mono_track_retains_presence_in_instruments_mode() {
        val prism = PrismIsolator()
        prism.configure(48_000)

        var energy = 0f
        val frames = 4096
        for (i in 0 until frames) {
            val t = i / 48_000f
            val mono = sin((2.0 * PI * 4200.0 * t)).toFloat() * 0.62f
            prism.process(
                left = mono,
                right = mono,
                channels = 2,
                vocalsGain = 0f,
                beatsGain = 0f,
                instrumentsGain = 1f
            )
            energy += abs(prism.outL) + abs(prism.outR)
        }

        assertTrue("Instruments mode should keep a faint mono-compatible high-band presence", energy / frames > 0.004f)
    }

    @Test
    fun unity_all_stems_preserves_near_unity_gain_without_sqrt3_drop() {
        val prism = PrismIsolator()
        prism.configure(48_000)

        val frames = 8_192
        val warmup = 2_048
        var inSumSq = 0.0
        var outSumSq = 0.0
        for (i in 0 until frames) {
            val s = sin(2.0 * PI * 1_000.0 * i / 48_000.0).toFloat() * 0.5f
            prism.process(s, s, channels = 2, vocalsGain = 1f, beatsGain = 1f, instrumentsGain = 1f)
            if (i >= warmup) {
                inSumSq += s.toDouble() * s.toDouble()
                outSumSq += prism.outL.toDouble() * prism.outL.toDouble()
            }
        }
        val gainRatio = kotlin.math.sqrt(outSumSq / inSumSq.coerceAtLeast(1e-18))
        // Previously 1/sqrt(3) = 0.577 (-4.8 dB); tuned LR4 normalization keeps unity above 0.72 (-2.8 dB).
        assertTrue("All-stem unity gain ratio should stay well above legacy 0.577 (actual=$gainRatio)", gainRatio > 0.72)
    }
}

