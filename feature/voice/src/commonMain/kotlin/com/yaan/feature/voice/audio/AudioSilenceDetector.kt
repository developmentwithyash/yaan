package com.yaan.feature.voice.audio

import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.sqrt

/**
 * Outcome of leading/trailing dead-air detection and trimming across a PCM audio buffer (#174).
 */
data class SilenceTrimResult(
    val trimmedSamples: FloatArray,
    val startSampleIndex: Int,
    val endSampleIndexExclusive: Int,
    val leadingTrimmedCount: Int,
    val trailingTrimmedCount: Int,
    val isAllSilence: Boolean,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is SilenceTrimResult) return false
        return trimmedSamples.contentEquals(other.trimmedSamples) &&
            startSampleIndex == other.startSampleIndex &&
            endSampleIndexExclusive == other.endSampleIndexExclusive &&
            leadingTrimmedCount == other.leadingTrimmedCount &&
            trailingTrimmedCount == other.trailingTrimmedCount &&
            isAllSilence == other.isAllSilence
    }

    override fun hashCode(): Int {
        var result = trimmedSamples.contentHashCode()
        result = 31 * result + startSampleIndex
        result = 31 * result + endSampleIndexExclusive
        result = 31 * result + leadingTrimmedCount
        result = 31 * result + trailingTrimmedCount
        result = 31 * result + isAllSilence.hashCode()
        return result
    }
}

/**
 * Detects and trims leading and trailing dead air from recorded PCM audio buffers
 * before speech-to-text submission using sliding-window RMS energy against a dBFS threshold (#174).
 */
class AudioSilenceDetector(
    val silenceThresholdDb: Float = DEFAULT_SILENCE_THRESHOLD_DB,
    val windowSizeSamples: Int = DEFAULT_WINDOW_SIZE_SAMPLES,
    val hopSizeSamples: Int = windowSizeSamples,
    val paddingSamples: Int = 0,
) {
    init {
        require(silenceThresholdDb.isFinite() && silenceThresholdDb <= 0f) {
            "silenceThresholdDb must be finite and <= 0 dBFS, got $silenceThresholdDb"
        }
        require(windowSizeSamples > 0) {
            "windowSizeSamples must be positive, got $windowSizeSamples"
        }
        require(hopSizeSamples in 1..windowSizeSamples) {
            "hopSizeSamples must be in 1..$windowSizeSamples, got $hopSizeSamples"
        }
        require(paddingSamples >= 0) {
            "paddingSamples must be non-negative, got $paddingSamples"
        }
    }

    private val silenceThresholdRms: Float = 10.0.pow(silenceThresholdDb / 20.0).toFloat()

    /**
     * Computes RMS amplitude across [samples] in `[startIndex, endIndexExclusive)`.
     * Non-finite samples are safely excluded from the energy sum without producing `NaN`.
     */
    fun computeRms(
        samples: FloatArray,
        startIndex: Int = 0,
        endIndexExclusive: Int = samples.size,
    ): Float {
        require(startIndex >= 0 && endIndexExclusive <= samples.size && startIndex <= endIndexExclusive) {
            "Invalid slice [$startIndex, $endIndexExclusive) for buffer size ${samples.size}"
        }
        val length = endIndexExclusive - startIndex
        if (length == 0) return 0f

        var sumSquares = 0.0
        for (i in startIndex until endIndexExclusive) {
            val sample = samples[i]
            if (sample.isFinite()) {
                val d = sample.toDouble()
                sumSquares += d * d
            }
        }
        return sqrt(sumSquares / length.toDouble()).toFloat()
    }

    /**
     * Converts a linear RMS amplitude to dBFS.
     */
    fun rmsToDecibels(rms: Float): Float {
        if (!rms.isFinite() || rms <= 0f) return Float.NEGATIVE_INFINITY
        return (20.0 * log10(rms.toDouble())).toFloat()
    }

    /**
     * Scans [samples] with sliding windows and returns trimmed audio plus boundary metadata.
     */
    fun detectAndTrim(samples: FloatArray): SilenceTrimResult {
        if (samples.isEmpty()) {
            return SilenceTrimResult(
                trimmedSamples = FloatArray(0),
                startSampleIndex = 0,
                endSampleIndexExclusive = 0,
                leadingTrimmedCount = 0,
                trailingTrimmedCount = 0,
                isAllSilence = true,
            )
        }

        var firstActiveStart = -1
        var lastActiveEnd = -1

        fun evaluateWindow(start: Int, endExclusive: Int) {
            val rms = computeRms(samples, start, endExclusive)
            if (rms >= silenceThresholdRms) {
                if (firstActiveStart == -1) {
                    firstActiveStart = start
                }
                lastActiveEnd = endExclusive
            }
        }

        if (samples.size <= windowSizeSamples) {
            evaluateWindow(0, samples.size)
        } else {
            var pos = 0
            while (pos + windowSizeSamples <= samples.size) {
                evaluateWindow(pos, pos + windowSizeSamples)
                pos += hopSizeSamples
            }
            val lastCoveredEnd = pos - hopSizeSamples + windowSizeSamples
            if (lastCoveredEnd < samples.size) {
                val tailStart = (samples.size - windowSizeSamples).coerceAtLeast(0)
                evaluateWindow(tailStart, samples.size)
            }
        }

        if (firstActiveStart == -1 || lastActiveEnd <= firstActiveStart) {
            return SilenceTrimResult(
                trimmedSamples = FloatArray(0),
                startSampleIndex = 0,
                endSampleIndexExclusive = 0,
                leadingTrimmedCount = samples.size,
                trailingTrimmedCount = 0,
                isAllSilence = true,
            )
        }

        val trimStart = (firstActiveStart - paddingSamples).coerceAtLeast(0)
        val trimEnd = (lastActiveEnd + paddingSamples).coerceAtMost(samples.size)

        return SilenceTrimResult(
            trimmedSamples = samples.copyOfRange(trimStart, trimEnd),
            startSampleIndex = trimStart,
            endSampleIndexExclusive = trimEnd,
            leadingTrimmedCount = trimStart,
            trailingTrimmedCount = samples.size - trimEnd,
            isAllSilence = false,
        )
    }

    /**
     * Convenience wrapper returning only the trimmed normalized PCM float samples.
     */
    fun trimSilence(samples: FloatArray): FloatArray = detectAndTrim(samples).trimmedSamples

    /**
     * Convenience wrapper for 16-bit signed PCM [ShortArray] buffers.
     */
    fun trimSilence(samples: ShortArray): ShortArray {
        if (samples.isEmpty()) return ShortArray(0)
        val normalized = FloatArray(samples.size) { idx -> samples[idx] / PCM16_SCALE }
        val result = detectAndTrim(normalized)
        if (result.isAllSilence) return ShortArray(0)
        return samples.copyOfRange(result.startSampleIndex, result.endSampleIndexExclusive)
    }

    companion object {
        const val DEFAULT_SILENCE_THRESHOLD_DB: Float = -40f
        const val DEFAULT_WINDOW_SIZE_SAMPLES: Int = 320 // 20ms @ 16kHz
        private const val PCM16_SCALE: Float = 32_768f
    }
}
