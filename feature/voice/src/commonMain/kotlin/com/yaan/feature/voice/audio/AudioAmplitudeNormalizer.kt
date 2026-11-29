package com.yaan.feature.voice.audio

import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.sign
import kotlin.math.sqrt
import kotlin.math.tanh

/**
 * Normalizes voice waveform PCM amplitude toward -14 LUFS with a soft-knee peak limiter (#105).
 */
class AudioAmplitudeNormalizer(
    val targetLufs: Float = DEFAULT_TARGET_LUFS,
    val peakCeiling: Float = DEFAULT_PEAK_CEILING,
    val maxGain: Float = DEFAULT_MAX_GAIN,
) {
    fun normalize(samples: FloatArray): FloatArray {
        if (samples.isEmpty()) return FloatArray(0)

        var sumSquares = 0.0
        for (sample in samples) {
            if (sample.isFinite()) {
                sumSquares += (sample * sample).toDouble()
            }
        }
        val rms = sqrt(sumSquares / samples.size).toFloat()
        if (rms <= 1e-6f) {
            return FloatArray(samples.size) { 0f }
        }

        val targetRms = 10f.pow(targetLufs / 20f)
        val gain = (targetRms / rms).coerceIn(0.1f, maxGain)
        val knee = peakCeiling * 0.8f
        val headroom = (peakCeiling - knee).coerceAtLeast(1e-4f)

        return FloatArray(samples.size) { idx ->
            val raw = samples[idx]
            if (!raw.isFinite()) return@FloatArray 0f
            val gained = raw * gain
            val magnitude = abs(gained)
            if (magnitude <= knee) {
                gained
            } else {
                val excess = (magnitude - knee) / headroom
                val limitedMag = knee + headroom * tanh(excess.toDouble()).toFloat()
                gained.sign * limitedMag.coerceAtMost(peakCeiling)
            }
        }
    }

    companion object {
        const val DEFAULT_TARGET_LUFS: Float = -14.0f
        const val DEFAULT_PEAK_CEILING: Float = 0.89125f
        const val DEFAULT_MAX_GAIN: Float = 8.0f
    }
}
