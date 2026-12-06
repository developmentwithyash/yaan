package com.yaan.feature.voice.audio

import kotlin.math.PI
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class AudioSilenceDetectorTest {

    @Test
    fun `pure silence buffer trims to empty array`() {
        val detector = AudioSilenceDetector(
            silenceThresholdDb = -40f,
            windowSizeSamples = 160,
            hopSizeSamples = 80,
        )
        val pureSilence = FloatArray(1600) { 0f }

        val result = detector.detectAndTrim(pureSilence)

        assertTrue(result.isAllSilence)
        assertEquals(0, result.trimmedSamples.size)
        assertEquals(0, detector.trimSilence(pureSilence).size)
    }

    @Test
    fun `below-threshold noise floor trims to empty array`() {
        // -40 dBFS corresponds to RMS = 0.01f. Noise floor at +-0.002f is ~ -54 dBFS.
        val detector = AudioSilenceDetector(
            silenceThresholdDb = -40f,
            windowSizeSamples = 160,
            hopSizeSamples = 80,
        )
        val noiseFloor = FloatArray(1600) { idx -> if (idx % 2 == 0) 0.002f else -0.002f }

        val result = detector.detectAndTrim(noiseFloor)

        assertTrue(result.isAllSilence)
        assertEquals(0, result.trimmedSamples.size)
    }

    @Test
    fun `middle-burst speech trims leading and trailing dead air while preserving speech`() {
        val detector = AudioSilenceDetector(
            silenceThresholdDb = -30f, // RMS threshold ~ 0.0316f
            windowSizeSamples = 160,
            hopSizeSamples = 160,
        )
        // 480 leading silence + 320 active speech burst + 480 trailing silence
        val samples = FloatArray(1280) { idx ->
            if (idx in 480 until 800) {
                0.5f * sin(2.0 * PI * idx / 16.0).toFloat()
            } else {
                0.0005f
            }
        }

        val result = detector.detectAndTrim(samples)

        assertFalse(result.isAllSilence)
        assertEquals(480, result.startSampleIndex)
        assertEquals(800, result.endSampleIndexExclusive)
        assertEquals(480, result.leadingTrimmedCount)
        assertEquals(480, result.trailingTrimmedCount)
        assertContentEquals(samples.copyOfRange(480, 800), result.trimmedSamples)
    }

    @Test
    fun `sliding hop detects speech burst that straddles window boundary and preserves padding`() {
        val detector = AudioSilenceDetector(
            silenceThresholdDb = -20f, // RMS >= 0.1f
            windowSizeSamples = 100,
            hopSizeSamples = 50,
            paddingSamples = 25,
        )
        val samples = FloatArray(500) { 0f }
        for (i in 200 until 300) {
            samples[i] = 0.4f
        }

        val result = detector.detectAndTrim(samples)

        assertFalse(result.isAllSilence)
        // First active window starts <= 200 (150 has 50 active samples -> rms = sqrt(0.5 * 0.16) = 0.2828 >= 0.1)
        assertTrue(result.startSampleIndex <= 200)
        assertTrue(result.endSampleIndexExclusive >= 300)
        assertTrue(result.trimmedSamples.size >= 100)
        // Leading and trailing dead air far outside padding is removed
        assertTrue(result.leadingTrimmedCount > 0)
        assertTrue(result.trailingTrimmedCount > 0)
    }

    @Test
    fun `non-finite samples in silent buffer are treated safely without NaN propagation`() {
        val detector = AudioSilenceDetector(
            silenceThresholdDb = -40f,
            windowSizeSamples = 80,
            hopSizeSamples = 80,
        )
        val samples = FloatArray(240) { idx ->
            if (idx == 10 || idx == 120) Float.NaN else 0f
        }

        val result = detector.detectAndTrim(samples)
        assertTrue(result.isAllSilence)
        assertEquals(0, result.trimmedSamples.size)
    }

    @Test
    fun `short PCM16 overload trims leading and trailing silence`() {
        val detector = AudioSilenceDetector(
            silenceThresholdDb = -30f,
            windowSizeSamples = 100,
            hopSizeSamples = 100,
        )
        val pcm16 = ShortArray(400) { idx ->
            if (idx in 100 until 300) 12_000 else 10
        }

        val trimmed = detector.trimSilence(pcm16)
        assertEquals(200, trimmed.size)
        assertTrue(trimmed.all { it == 12_000.toShort() })
    }

    @Test
    fun `invalid constructor parameters throw IllegalArgumentException`() {
        assertFailsWith<IllegalArgumentException> {
            AudioSilenceDetector(silenceThresholdDb = Float.NaN)
        }
        assertFailsWith<IllegalArgumentException> {
            AudioSilenceDetector(silenceThresholdDb = 5f)
        }
        assertFailsWith<IllegalArgumentException> {
            AudioSilenceDetector(windowSizeSamples = 0)
        }
        assertFailsWith<IllegalArgumentException> {
            AudioSilenceDetector(windowSizeSamples = 100, hopSizeSamples = 101)
        }
        assertFailsWith<IllegalArgumentException> {
            AudioSilenceDetector(paddingSamples = -1)
        }
    }
}
