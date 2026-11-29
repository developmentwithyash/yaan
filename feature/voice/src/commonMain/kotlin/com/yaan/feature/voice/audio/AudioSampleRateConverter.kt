package com.yaan.feature.voice.audio

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin

/**
 * Pure-Kotlin PCM resampler with Hamming-windowed sinc low-pass anti-aliasing filter and linear interpolation (#148).
 */
class AudioSampleRateConverter {

    fun downsampleTo16kHz(
        samples: FloatArray,
        sourceSampleRateHz: Int,
        targetSampleRateHz: Int = DEFAULT_TARGET_SAMPLE_RATE_HZ,
    ): FloatArray {
        require(sourceSampleRateHz > 0) { "sourceSampleRateHz must be positive: $sourceSampleRateHz" }
        require(targetSampleRateHz > 0) { "targetSampleRateHz must be positive: $targetSampleRateHz" }
        require(sourceSampleRateHz >= targetSampleRateHz) {
            "Expected downsampling source rate ($sourceSampleRateHz) >= target rate ($targetSampleRateHz)"
        }
        if (samples.isEmpty()) return FloatArray(0)
        if (sourceSampleRateHz == targetSampleRateHz) return samples.copyOf()

        val filtered = applyLowPassFir(samples, sourceSampleRateHz, targetSampleRateHz)
        val outLength = ((samples.size.toLong() * targetSampleRateHz) / sourceSampleRateHz).toInt().coerceAtLeast(1)
        val ratio = sourceSampleRateHz.toDouble() / targetSampleRateHz.toDouble()

        return FloatArray(outLength) { outIdx ->
            val srcPos = outIdx * ratio
            val i0 = floor(srcPos).toInt().coerceIn(0, filtered.lastIndex)
            val i1 = (i0 + 1).coerceAtMost(filtered.lastIndex)
            val frac = (srcPos - i0).toFloat()
            filtered[i0] + frac * (filtered[i1] - filtered[i0])
        }
    }

    private fun applyLowPassFir(
        samples: FloatArray,
        sourceRate: Int,
        targetRate: Int,
    ): FloatArray {
        val radius = 12
        val normalizedCutoff = 0.45 * (targetRate.toDouble() / sourceRate.toDouble())
        val kernel = FloatArray(radius * 2 + 1)
        var kernelSum = 0.0

        for (k in -radius..radius) {
            val idx = k + radius
            val sinc = if (k == 0) {
                2.0 * normalizedCutoff
            } else {
                sin(2.0 * PI * normalizedCutoff * k) / (PI * k)
            }
            val hamming = 0.54 - 0.46 * cos(2.0 * PI * idx / (2 * radius))
            val weight = sinc * hamming
            kernel[idx] = weight.toFloat()
            kernelSum += weight
        }

        val invSum = if (kernelSum != 0.0) (1.0 / kernelSum).toFloat() else 1f
        for (i in kernel.indices) {
            kernel[i] *= invSum
        }

        val last = samples.lastIndex
        return FloatArray(samples.size) { i ->
            var acc = 0f
            for (k in -radius..radius) {
                val srcIdx = (i + k).coerceIn(0, last)
                val s = samples[srcIdx]
                if (s.isFinite()) {
                    acc += s * kernel[k + radius]
                }
            }
            acc
        }
    }

    companion object {
        const val DEFAULT_TARGET_SAMPLE_RATE_HZ: Int = 16_000
    }
}
