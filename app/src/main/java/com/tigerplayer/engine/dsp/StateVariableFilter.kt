package com.tigerplayer.engine

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.tan

/**
 * 🎨 STATE VARIABLE FILTER (SVF)
 * The Gold Standard for real-time studio equipment.
 * Inherently stable, perfectly coherent, and allows smooth parameter sweeps
 * without the "zipper noise" or "pops" of standard Biquads.
 *
 * Implements Cytomic SVF topology by Andrew Simper.
 *
 * @param type Filter topology type ([FilterType]).
 * @param sampleRate Sampling rate in Hz.
 * @param initialFreq Initial center frequency in Hz.
 * @param initialGain Initial gain boost/cut in dB.
 * @param initialQ Initial quality factor.
 */
class StateVariableFilter(
    @Volatile var type: FilterType,
    val sampleRate: Int,
    initialFreq: Float,
    initialGain: Float,
    initialQ: Float
) {
    private class FilterTargets(
        val g: Float,
        val k: Float,
        val a: Float
    )

    // Published atomically from UI/main threads and consumed lock-free by the audio thread.
    @Volatile
    private var targetParams: FilterTargets = computeTargets(initialFreq, initialGain, initialQ, sampleRate)

    private var appliedTargets: FilterTargets = targetParams
    private var g = targetParams.g
    private var k = targetParams.k
    private var a = targetParams.a

    // Cached coefficients to avoid per-sample division overhead
    private var cachedA1 = 1f / (1f + g * (g + k))
    private var cachedA2 = g * cachedA1
    private var cachedA3 = g * cachedA2
    private var isTransitioning = false

    // Internal state (integrators) per channel; grows only if >2ch audio is encountered.
    private var ic1eq = FloatArray(2)
    private var ic2eq = FloatArray(2)

    private fun computeTargets(freq: Float, gainDb: Float, q: Float, sampleRate: Int): FilterTargets {
        val safeRate = sampleRate.coerceAtLeast(8_000)
        val f = freq.coerceIn(20f, (safeRate / 2f) * 0.9f)
        val qVal = q.coerceIn(0.1f, 10f)
        val gain = 10f.pow(gainDb / 40f)
        return FilterTargets(
            g = tan(PI.toFloat() * f / safeRate.toFloat()),
            k = 1f / qVal,
            a = gain
        )
    }

    /**
     * Sets target filter parameters for smooth coefficient interpolation.
     *
     * @param freq Cutoff/Center frequency in Hz.
     * @param gainDb Gain boost/cut in dB.
     * @param q Quality factor Q.
     * @param sampleRate Sample rate in Hz.
     */
    fun updateParameters(freq: Float, gainDb: Float, q: Float, sampleRate: Int) {
        targetParams = computeTargets(freq, gainDb, q, sampleRate)
    }

    private fun ensureChannelCapacity(channel: Int) {
        if (channel < ic1eq.size) return
        val newSize = channel + 1
        ic1eq = ic1eq.copyOf(newSize)
        ic2eq = ic2eq.copyOf(newSize)
    }

    /**
     * Filters a single audio sample for the specified channel (0=Left, 1=Right, etc.).
     *
     * @param sample Input audio sample.
     * @param channel Channel index.
     * @return Filtered output sample.
     */
    fun process(sample: Float, channel: Int): Float {
        if (channel < 0) return sample
        ensureChannelCapacity(channel)

        val latest = targetParams
        if (latest !== appliedTargets) {
            appliedTargets = latest
            isTransitioning = true
        }

        // Only calculate heavy math (like divisions) if parameters are changing
        if (isTransitioning) {
            val smooth = 0.003f
            g += (latest.g - g) * smooth
            k += (latest.k - k) * smooth
            a += (latest.a - a) * smooth

            // Lock parameters when close enough to bypass math overhead completely
            if (abs(latest.g - g) < 0.0001f && abs(latest.k - k) < 0.0001f && abs(latest.a - a) < 0.0001f) {
                g = latest.g
                k = latest.k
                a = latest.a
                isTransitioning = false
            }

            cachedA1 = 1f / (1f + g * (g + k))
            cachedA2 = g * cachedA1
            cachedA3 = g * cachedA2
        }

        val v3 = sample - ic2eq[channel]
        val v1 = cachedA1 * ic1eq[channel] + cachedA2 * v3
        val v2 = ic2eq[channel] + cachedA2 * ic1eq[channel] + cachedA3 * v3

        ic1eq[channel] = 2f * v1 - ic1eq[channel]
        ic2eq[channel] = 2f * v2 - ic2eq[channel]

        return when (type) {
            FilterType.LOW_SHELF -> {
                sample + (a - 1f) * v2
            }
            FilterType.PEAKING -> {
                sample + k * (a - 1f) * v1
            }
            FilterType.HIGH_SHELF -> {
                val hp = sample - k * v1 - v2
                sample + (a - 1f) * hp
            }
        }
    }

    /**
     * Clears internal integrator memory buffers.
     */
    fun reset() {
        ic1eq.fill(0f)
        ic2eq.fill(0f)
    }
}
