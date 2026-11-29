package com.yaan.feature.voice.audio

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class AudioSampleRateConverterTest {

    @Test
    fun `downsamples 44_1kHz and 48kHz buffers to exact 16kHz lengths preserving Nyquist bounds`() {
        val converter = AudioSampleRateConverter()

        // 1 second @ 44.1kHz -> 16000 samples @ 16kHz
        val oneSec44k = FloatArray(44_100) { i -> 0.5f * sin(2.0 * PI * 300.0 * i / 44_100.0).toFloat() }
        val out16kFrom44k = converter.downsampleTo16kHz(oneSec44k, sourceSampleRateHz = 44_100)
        assertEquals(16_000, out16kFrom44k.size)
        assertTrue(out16kFrom44k.all { abs(it) <= 0.55f && it.isFinite() })

        // 0.5 second @ 48kHz -> 8000 samples @ 16kHz
        val halfSec48k = FloatArray(24_000) { i -> 0.4f * sin(2.0 * PI * 1000.0 * i / 48_000.0).toFloat() }
        val out16kFrom48k = converter.downsampleTo16kHz(halfSec48k, sourceSampleRateHz = 48_000)
        assertEquals(8_000, out16kFrom48k.size)

        // High-frequency 20kHz tone at 48kHz (above 8kHz Nyquist limit of 16kHz output) should be attenuated
        val nyquistTone = FloatArray(4_800) { i -> sin(2.0 * PI * 20_000.0 * i / 48_000.0).toFloat() }
        val filtered = converter.downsampleTo16kHz(nyquistTone, sourceSampleRateHz = 48_000)
        val rmsFiltered = kotlin.math.sqrt(filtered.map { (it * it).toDouble() }.average())
        assertTrue(rmsFiltered < 0.25, "Above-Nyquist energy should be attenuated ($rmsFiltered)")
    }
}
