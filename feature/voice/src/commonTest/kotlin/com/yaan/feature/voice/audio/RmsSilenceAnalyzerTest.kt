package com.yaan.feature.voice.audio

import com.yaan.core.common.dispatcher.TestCoroutineDispatchers
import com.yaan.feature.voice.VoiceIntent
import com.yaan.feature.voice.VoiceRecordingState
import com.yaan.feature.voice.VoiceViewModel
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals

class RmsSilenceAnalyzerTest {

    @Test
    fun `analyzer transitions to PAUSED after 5 seconds of silence and resumes on speech`() {
        val analyzer = RmsSilenceAnalyzer(silenceThresholdRms = 0.02f, silenceDurationThresholdMs = 5_000L)
        val speech = FloatArray(160) { if (it % 2 == 0) 0.25f else -0.25f }
        val silence = FloatArray(160) { 0.001f }

        assertEquals(SilenceDetectorState.RECORDING, analyzer.evaluateFrame(speech, timestampMs = 0L))
        assertEquals(SilenceDetectorState.RECORDING, analyzer.evaluateFrame(silence, timestampMs = 1_000L))
        assertEquals(SilenceDetectorState.RECORDING, analyzer.evaluateFrame(silence, timestampMs = 5_999L))
        assertEquals(SilenceDetectorState.PAUSED, analyzer.evaluateFrame(silence, timestampMs = 6_000L))

        // Vocal activity resumes immediately
        assertEquals(SilenceDetectorState.RECORDING, analyzer.evaluateFrame(speech, timestampMs = 7_000L))
    }

    @Test
    fun `VoiceViewModel transitions between Recording and Paused via silence frames`() = runTest {
        val vm = VoiceViewModel(dispatchers = TestCoroutineDispatchers())
        val speech = FloatArray(160) { 0.3f }
        val silence = FloatArray(160) { 0.0f }

        vm.onIntent(VoiceIntent.ToggleListening)
        assertEquals(VoiceRecordingState.Recording, vm.state.value.recordingState)

        vm.onIntent(VoiceIntent.AudioFrameSampled(silence, timestampMs = 1_000L))
        vm.onIntent(VoiceIntent.AudioFrameSampled(silence, timestampMs = 6_000L))
        assertEquals(VoiceRecordingState.Paused, vm.state.value.recordingState)

        vm.onIntent(VoiceIntent.AudioFrameSampled(speech, timestampMs = 6_500L))
        assertEquals(VoiceRecordingState.Recording, vm.state.value.recordingState)
    }
}
