package com.yaan.feature.voice.audio

import kotlin.math.sqrt

enum class SilenceDetectorState {
    RECORDING,
    PAUSED,
}

/**
 * Evaluates incoming PCM frames via RMS amplitude to auto-pause prolonged silence (#87).
 */
class RmsSilenceAnalyzer(
    val silenceThresholdRms: Float = DEFAULT_SILENCE_THRESHOLD_RMS,
    val silenceDurationThresholdMs: Long = DEFAULT_SILENCE_DURATION_MS,
) {
    private var silenceStartedMs: Long? = null
    private var currentState: SilenceDetectorState = SilenceDetectorState.RECORDING

    fun computeRms(samples: FloatArray): Float {
        if (samples.isEmpty()) return 0f
        var sumSquares = 0.0
        for (sample in samples) {
            if (sample.isFinite()) {
                sumSquares += (sample * sample).toDouble()
            }
        }
        return sqrt(sumSquares / samples.size).toFloat()
    }

    fun evaluateFrame(samples: FloatArray, timestampMs: Long): SilenceDetectorState {
        val rms = computeRms(samples)
        if (rms >= silenceThresholdRms) {
            silenceStartedMs = null
            currentState = SilenceDetectorState.RECORDING
            return currentState
        }

        val started = silenceStartedMs
        if (started == null) {
            silenceStartedMs = timestampMs
            currentState = SilenceDetectorState.RECORDING
        } else if (timestampMs - started >= silenceDurationThresholdMs) {
            currentState = SilenceDetectorState.PAUSED
        }
        return currentState
    }

    fun reset() {
        silenceStartedMs = null
        currentState = SilenceDetectorState.RECORDING
    }

    companion object {
        const val DEFAULT_SILENCE_THRESHOLD_RMS: Float = 0.015f
        const val DEFAULT_SILENCE_DURATION_MS: Long = 5_000L
    }
}
