package com.yaan.feature.voice.audio

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.test.Test
import kotlin.test.assertTrue

class AudioAmplitudeNormalizerTest {

    @Test
    fun `normalizes quiet speech toward -14 LUFS and limits loud peaks below ceiling`() {
        val normalizer = AudioAmplitudeNormalizer()

        // Quiet sine wave (~0.02 peak)
        val quiet = FloatArray(1600) { i -> 0.02f * sin(2.0 * PI * 440.0 * i / 16000.0).toFloat() }
        val boosted = normalizer.normalize(quiet)
        val boostedRms = sqrt(boosted.map { (it * it).toDouble() }.average())
        assertTrue(boostedRms > 0.10, "Quiet signal RMS ($boostedRms) should be boosted toward target loudness")
        assertTrue(boosted.all { abs(it) <= normalizer.peakCeiling + 1e-4f })

        // Over-hot signal (> 1.0 clipping risk) -> compressed below peak ceiling without hard flat-topping distortion
        val loud = FloatArray(1600) { i -> 1.8f * sin(2.0 * PI * 440.0 * i / 16000.0).toFloat() }
        val limited = normalizer.normalize(loud)
        assertTrue(limited.all { it.isFinite() && abs(it) <= normalizer.peakCeiling + 1e-4f })
    }
}
