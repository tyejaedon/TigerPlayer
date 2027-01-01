package com.tigerplayer.ui.player

import com.tigerplayer.engine.SignalPathDspMode
import com.tigerplayer.engine.SignalPathState
import com.tigerplayer.utils.BluetoothDeviceInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SignalPathFormatterTest {

    @Test
    fun `lossless direct bypassed stream reports BIT_PERFECT`() {
        val state = SignalPathState(
            inputCodec = "FLAC",
            inputBitDepth = 24,
            inputSampleRateHz = 96_000,
            inputChannelCount = 2,
            isLosslessInput = true,
            dspMode = SignalPathDspMode.DIRECT_BIT_PERFECT_BYPASS,
            isBitPerfectBypass = true,
            outputBitDepth = 24,
            outputSampleRateHz = 96_000,
            outputEncodingLabel = "24-bit PCM",
            outputRouteLabel = "USB DAC",
            decoderPathLabel = "Direct Hi-Res PCM",
            isDirectOutput = true,
            isOffloadActive = false
        )

        val summary = SignalPathFormatter.format(state)

        assertTrue(state.isBitPerfect)
        assertEquals(SignalPathTier.BIT_PERFECT, summary.tier)
        assertEquals("BIT-PERFECT", summary.badgeLabel)
        assertEquals("FLAC 24/96", summary.sourceLabel)
        assertEquals(4, summary.chainNodes.size)
        assertEquals("Bypassed", summary.chainNodes[2].title)
        assertNull(summary.halWorkaroundNote)
    }

    @Test
    fun `active DSP lists processors and is never bit-perfect`() {
        val state = SignalPathState(
            inputCodec = "FLAC",
            inputBitDepth = 16,
            inputSampleRateHz = 44_100,
            isLosslessInput = true,
            dspMode = SignalPathDspMode.FLOAT_32_PEQ_ACTIVE,
            activeEqBandCount = 5,
            activeProcessors = listOf("PEQ (5 bands)", "Crossfeed (BAUER)"),
            isBitPerfectBypass = false,
            outputBitDepth = 16,
            outputSampleRateHz = 44_100,
            outputEncodingLabel = "16-bit PCM",
            decoderPathLabel = "Software PCM Mixer",
            isDirectOutput = false,
            isOffloadActive = false,
            autoHeadroomDb = -2.5f
        )

        val summary = SignalPathFormatter.format(state)

        assertFalse(state.isBitPerfect)
        assertEquals(SignalPathTier.DSP_ACTIVE, summary.tier)
        assertEquals("32-BIT DSP", summary.badgeLabel)
        assertTrue(summary.chainNodes[2].detail.contains("PEQ (5 bands)"))
        assertTrue(summary.chainNodes[2].detail.contains("Crossfeed (BAUER)"))
        assertTrue(summary.chainNodes[2].detail.contains("-2.5 dB headroom"))
    }

    @Test
    fun `lossy offloaded stream reports OFFLOAD and never BIT_PERFECT`() {
        val state = SignalPathState(
            inputCodec = "MP3",
            inputBitrateKbps = 320,
            inputSampleRateHz = 44_100,
            isLosslessInput = false,
            isBitPerfectBypass = true,
            isOffloadActive = true,
            decoderPathLabel = "Hardware Offload"
        )

        val summary = SignalPathFormatter.format(state)

        assertFalse(state.isBitPerfect)
        assertEquals(SignalPathTier.OFFLOAD, summary.tier)
        assertEquals("OFFLOAD", summary.badgeLabel)
        assertEquals("MP3 320k", summary.sourceLabel)
    }

    @Test
    fun `resampled lossless stream is not bit-perfect`() {
        val state = SignalPathState(
            inputCodec = "FLAC",
            inputBitDepth = 24,
            inputSampleRateHz = 96_000,
            isLosslessInput = true,
            isBitPerfectBypass = true,
            outputSampleRateHz = 48_000,
            isDirectOutput = true
        )

        assertFalse(state.isBitPerfect)
    }

    @Test
    fun `Samsung HAL workaround note and Bluetooth device metadata are surfaced`() {
        val state = SignalPathState(
            inputCodec = "FLAC",
            inputBitDepth = 24,
            inputSampleRateHz = 48_000,
            isLosslessInput = true,
            isBitPerfectBypass = true,
            isOffloadActive = true,
            isFloatOutputDisabledForHal = true
        )
        val bt = BluetoothDeviceInfo(
            isConnected = true,
            name = "Sony WH-1000XM5",
            codec = "LDAC"
        )

        val summary = SignalPathFormatter.format(state, bluetoothDevice = bt)

        assertNotNull(summary.halWorkaroundNote)
        assertTrue(summary.halWorkaroundNote!!.contains("Samsung HAL"))
        assertEquals("Sony WH-1000XM5", summary.chainNodes[3].title)
        assertTrue(summary.chainNodes[3].detail.contains("LDAC"))
        assertTrue(summary.chainNodes[3].detail.contains("Integer PCM (HAL safe)"))
    }
}
