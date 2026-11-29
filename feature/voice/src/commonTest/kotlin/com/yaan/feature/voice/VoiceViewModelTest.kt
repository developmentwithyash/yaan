package com.yaan.feature.voice

import com.yaan.core.common.dispatcher.TestCoroutineDispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

private class FakeAudioCaptureDriver(
    var throwOnStart: Throwable? = null,
    var throwOnCancel: Throwable? = null,
) : AudioCaptureDriver {
    private val _events = MutableSharedFlow<AudioCaptureEvent>(extraBufferCapacity = 16)
    override val events: Flow<AudioCaptureEvent> = _events

    var startCalls = 0
    var stopCalls = 0
    var cancelCalls = 0
    var isCapturing = false

    override fun startCapture() {
        startCalls++
        throwOnStart?.let { throw it }
        isCapturing = true
    }

    override fun stopCapture() {
        stopCalls++
        isCapturing = false
    }

    override fun cancelCapture() {
        cancelCalls++
        isCapturing = false
        throwOnCancel?.let { throw it }
    }

    suspend fun emitEvent(event: AudioCaptureEvent) {
        _events.emit(event)
    }
}

class VoiceViewModelTest {

    @Test
    fun testStartAndCancelRecordingTransitionsToCancelledState() = runTest {
        val driver = FakeAudioCaptureDriver()
        val viewModel = VoiceViewModel(
            dispatchers = TestCoroutineDispatchers(),
            captureDriver = driver
        )

        assertEquals(VoiceSessionState.IDLE, viewModel.state.value.sessionState)
        assertEquals(VoiceRecordingState.Idle, viewModel.state.value.recordingState)

        viewModel.onIntent(VoiceIntent.ToggleListening)
        assertEquals(VoiceSessionState.LISTENING, viewModel.state.value.sessionState)
        assertEquals(VoiceRecordingState.Recording, viewModel.state.value.recordingState)
        assertTrue(driver.isCapturing)

        viewModel.onIntent(VoiceIntent.CancelRecording)
        assertEquals(VoiceSessionState.IDLE, viewModel.state.value.sessionState)
        assertEquals(VoiceRecordingState.Cancelled, viewModel.state.value.recordingState)
        assertEquals(1, driver.cancelCalls)
        assertEquals("", viewModel.state.value.transcriptText)
    }

    @Test
    fun testDeviceDisconnectionEventTransitionsToErrorWithoutCrashing() = runTest {
        val driver = FakeAudioCaptureDriver()
        val viewModel = VoiceViewModel(
            dispatchers = TestCoroutineDispatchers(),
            captureDriver = driver
        )

        viewModel.onIntent(VoiceIntent.ToggleListening)
        assertEquals(VoiceRecordingState.Recording, viewModel.state.value.recordingState)

        driver.emitEvent(
            AudioCaptureEvent.DeviceDisconnected(
                deviceName = "USB-C Headset",
                reason = "Audio input device disconnected mid-recording"
            )
        )

        assertEquals(VoiceSessionState.IDLE, viewModel.state.value.sessionState)
        val errorState = assertIs<VoiceRecordingState.Error>(viewModel.state.value.recordingState)
        assertTrue(errorState.reason.contains("disconnected", ignoreCase = true))
        assertEquals(1, driver.cancelCalls)
    }

    @Test
    fun testStartCaptureExceptionTransitionsGracefullyToErrorState() = runTest {
        val driver = FakeAudioCaptureDriver(
            throwOnStart = IllegalStateException("Microphone hardware unavailable")
        )
        val viewModel = VoiceViewModel(
            dispatchers = TestCoroutineDispatchers(),
            captureDriver = driver
        )

        viewModel.onIntent(VoiceIntent.ToggleListening)

        assertEquals(VoiceSessionState.IDLE, viewModel.state.value.sessionState)
        val errorState = assertIs<VoiceRecordingState.Error>(viewModel.state.value.recordingState)
        assertEquals("Microphone hardware unavailable", errorState.reason)
    }

    @Test
    fun testCancelWhenDriverThrowsStillCompletesSafely() = runTest {
        val driver = FakeAudioCaptureDriver(
            throwOnCancel = RuntimeException("AudioTrack already released")
        )
        val viewModel = VoiceViewModel(
            dispatchers = TestCoroutineDispatchers(),
            captureDriver = driver
        )

        viewModel.onIntent(VoiceIntent.ToggleListening)
        viewModel.onIntent(VoiceIntent.CancelRecording)

        assertEquals(VoiceSessionState.IDLE, viewModel.state.value.sessionState)
        assertEquals(VoiceRecordingState.Cancelled, viewModel.state.value.recordingState)
    }

    @Test
    fun testDismissRecordingErrorResetsStateToIdle() = runTest {
        val driver = FakeAudioCaptureDriver()
        val viewModel = VoiceViewModel(
            dispatchers = TestCoroutineDispatchers(),
            captureDriver = driver
        )

        viewModel.onIntent(VoiceIntent.DeviceDisconnected("Bluetooth mic lost"))
        assertIs<VoiceRecordingState.Error>(viewModel.state.value.recordingState)

        viewModel.onIntent(VoiceIntent.DismissRecordingError)
        assertEquals(VoiceRecordingState.Idle, viewModel.state.value.recordingState)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun testWatchdogAutoStopsRecordingAtTenMinutesDispatchesTranscriptionAndSurfacesNotice() = runTest {
        assertEquals(600_000L, VoiceViewModel.MAX_RECORDING_DURATION_MS)
        val driver = FakeAudioCaptureDriver()
        val testDispatcher = StandardTestDispatcher(testScheduler)
        var transcriptionDispatches = 0
        val viewModel = VoiceViewModel(
            dispatchers = TestCoroutineDispatchers(testDispatcher),
            captureDriver = driver,
            onAutoStopTranscription = { transcriptionDispatches++ }
        )

        viewModel.onIntent(VoiceIntent.ToggleListening)
        runCurrent()
        assertEquals(VoiceSessionState.LISTENING, viewModel.state.value.sessionState)
        assertTrue(driver.isCapturing)

        // Just before 10 minutes: still recording
        advanceTimeBy(VoiceViewModel.MAX_RECORDING_DURATION_MS - 1L)
        runCurrent()
        assertEquals(VoiceSessionState.LISTENING, viewModel.state.value.sessionState)
        assertTrue(driver.isCapturing)
        assertEquals(0, driver.stopCalls)
        assertEquals(0, transcriptionDispatches)
        assertNull(viewModel.state.value.durationLimitNotice)

        // At exact 10-minute mark: auto-stop, dispatch transcription, surface user notice
        advanceTimeBy(1L)
        runCurrent()
        assertFalse(driver.isCapturing)
        assertEquals(1, driver.stopCalls)
        assertEquals(VoiceSessionState.THINKING, viewModel.state.value.sessionState)
        assertEquals(VoiceRecordingState.Idle, viewModel.state.value.recordingState)
        assertTrue(viewModel.state.value.pendingTranscriptionDispatch)
        assertEquals(1, transcriptionDispatches)
        val notice = viewModel.state.value.durationLimitNotice
        assertNotNull(notice)
        assertTrue(notice.contains("10 minute", ignoreCase = true) || notice.contains("maximum", ignoreCase = true))

        // Dismiss banner notice
        viewModel.onIntent(VoiceIntent.DismissDurationNotice)
        assertNull(viewModel.state.value.durationLimitNotice)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun testManualStopBeforeTenMinutesCancelsWatchdogTimer() = runTest {
        val driver = FakeAudioCaptureDriver()
        val testDispatcher = StandardTestDispatcher(testScheduler)
        var transcriptionDispatches = 0
        val viewModel = VoiceViewModel(
            dispatchers = TestCoroutineDispatchers(testDispatcher),
            captureDriver = driver,
            onAutoStopTranscription = { transcriptionDispatches++ }
        )

        viewModel.onIntent(VoiceIntent.ToggleListening)
        runCurrent()
        advanceTimeBy(300_000L)
        runCurrent()

        // User stops manually at 5 minutes
        viewModel.onIntent(VoiceIntent.ToggleListening)
        runCurrent()
        assertEquals(VoiceSessionState.IDLE, viewModel.state.value.sessionState)
        assertEquals(1, driver.stopCalls)

        // Advancing past 10 minutes must NOT re-trigger auto-stop or notice
        advanceTimeBy(400_000L)
        runCurrent()
        assertEquals(1, driver.stopCalls)
        assertEquals(0, transcriptionDispatches)
        assertFalse(viewModel.state.value.pendingTranscriptionDispatch)
        assertNull(viewModel.state.value.durationLimitNotice)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun testCancelAndDeviceDisconnectCancelWatchdogTimer() = runTest {
        val driver = FakeAudioCaptureDriver()
        val testDispatcher = StandardTestDispatcher(testScheduler)
        var transcriptionDispatches = 0
        val viewModel = VoiceViewModel(
            dispatchers = TestCoroutineDispatchers(testDispatcher),
            captureDriver = driver,
            onAutoStopTranscription = { transcriptionDispatches++ }
        )

        // Scenario A: user cancels recording
        viewModel.onIntent(VoiceIntent.ToggleListening)
        runCurrent()
        viewModel.onIntent(VoiceIntent.CancelRecording)
        runCurrent()
        advanceTimeBy(VoiceViewModel.MAX_RECORDING_DURATION_MS + 10_000L)
        runCurrent()
        assertEquals(0, driver.stopCalls)
        assertEquals(0, transcriptionDispatches)
        assertNull(viewModel.state.value.durationLimitNotice)

        // Scenario B: device disconnects mid-recording
        viewModel.onIntent(VoiceIntent.ToggleListening)
        runCurrent()
        driver.emitEvent(AudioCaptureEvent.DeviceDisconnected("Mic disconnected"))
        runCurrent()
        advanceTimeBy(VoiceViewModel.MAX_RECORDING_DURATION_MS + 10_000L)
        runCurrent()
        assertEquals(0, driver.stopCalls)
        assertEquals(0, transcriptionDispatches)
        assertNull(viewModel.state.value.durationLimitNotice)
        assertIs<VoiceRecordingState.Error>(viewModel.state.value.recordingState)
    }
}
