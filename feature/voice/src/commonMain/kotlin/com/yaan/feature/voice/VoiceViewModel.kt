package com.yaan.feature.voice

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.yaan.core.common.dispatcher.CoroutineDispatchers
import com.yaan.core.common.logging.YaanLogger
import com.yaan.feature.voice.audio.RmsSilenceAnalyzer
import com.yaan.feature.voice.audio.SilenceDetectorState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class VoiceViewModel(
    private val dispatchers: CoroutineDispatchers,
    private val captureDriver: AudioCaptureDriver = NoOpAudioCaptureDriver(),
    private val maxRecordingDurationMs: Long = MAX_RECORDING_DURATION_MS,
    private val rmsSilenceAnalyzer: RmsSilenceAnalyzer = RmsSilenceAnalyzer(),
    private val onAutoStopTranscription: () -> Unit = {},
) : ViewModel() {

    private var watchdogJob: kotlinx.coroutines.Job? = null

    private val _state = MutableStateFlow(VoiceState())
    val state = _state.asStateFlow()

    init {
        observeCaptureEvents()
    }

    private fun observeCaptureEvents() {
        viewModelScope.launch(dispatchers.main) {
            captureDriver.events.collect { event ->
                when (event) {
                    is AudioCaptureEvent.DeviceDisconnected -> {
                        val detail = if (!event.deviceName.isNullOrBlank()) {
                            "${event.deviceName}: ${event.reason}"
                        } else {
                            event.reason
                        }
                        handleCaptureInterruption(detail)
                    }
                    is AudioCaptureEvent.CaptureFailed -> {
                        handleCaptureInterruption(event.reason)
                    }
                }
            }
        }
    }

    fun onIntent(intent: VoiceIntent) {
        when (intent) {
            is VoiceIntent.ToggleListening -> toggleListening()
            is VoiceIntent.CancelRecording -> cancelRecording()
            is VoiceIntent.DeviceDisconnected -> handleCaptureInterruption(intent.reason)
            is VoiceIntent.DismissRecordingError -> {
                _state.update { it.copy(recordingState = VoiceRecordingState.Idle) }
            }
            is VoiceIntent.DismissDurationNotice -> {
                _state.update { it.copy(durationLimitNotice = null) }
            }
            is VoiceIntent.CompleteTranscriptionDispatch -> {
                _state.update {
                    it.copy(
                        sessionState = VoiceSessionState.IDLE,
                        pendingTranscriptionDispatch = false
                    )
                }
            }
            is VoiceIntent.SetSpeed -> {
                _state.update { it.copy(playbackSpeed = intent.speed) }
            }
            is VoiceIntent.ToggleMute -> {
                _state.update { it.copy(isMuted = !it.isMuted) }
            }
            is VoiceIntent.AudioFrameSampled -> handleAudioFrameSampled(intent.samples, intent.timestampMs)
        }
    }

    private fun handleAudioFrameSampled(samples: FloatArray, timestampMs: Long) {
        if (_state.value.sessionState != VoiceSessionState.LISTENING) return
        val nextRecordingState = when (rmsSilenceAnalyzer.evaluateFrame(samples, timestampMs)) {
            SilenceDetectorState.RECORDING -> VoiceRecordingState.Recording
            SilenceDetectorState.PAUSED -> VoiceRecordingState.Paused
        }
        _state.update { current ->
            if (current.recordingState == VoiceRecordingState.Recording || current.recordingState == VoiceRecordingState.Paused) {
                current.copy(recordingState = nextRecordingState)
            } else {
                current
            }
        }
    }

    private fun toggleListening() {
        if (_state.value.sessionState != VoiceSessionState.LISTENING) {
            try {
                rmsSilenceAnalyzer.reset()
                captureDriver.startCapture()
                _state.update {
                    it.copy(
                        sessionState = VoiceSessionState.LISTENING,
                        recordingState = VoiceRecordingState.Recording,
                        pendingTranscriptionDispatch = false,
                        durationLimitNotice = null
                    )
                }
                startDurationWatchdog()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                cancelDurationWatchdog()
                val reason = e.message?.takeIf { msg -> msg.isNotBlank() }
                    ?: "Failed to start audio capture"
                YaanLogger.w("VoiceViewModel", e) { "Audio capture start failed: $reason" }
                _state.update {
                    it.copy(
                        sessionState = VoiceSessionState.IDLE,
                        recordingState = VoiceRecordingState.Error(reason)
                    )
                }
            }
        } else {
            cancelDurationWatchdog()
            runCatching { captureDriver.stopCapture() }
                .onFailure { e ->
                    YaanLogger.w("VoiceViewModel", e) { "Audio capture stop failed: ${e.message}" }
                }
            _state.update {
                it.copy(
                    sessionState = VoiceSessionState.IDLE,
                    recordingState = VoiceRecordingState.Idle
                )
            }
        }
    }

    private fun cancelRecording() {
        cancelDurationWatchdog()
        runCatching { captureDriver.cancelCapture() }
            .onFailure { e ->
                YaanLogger.w("VoiceViewModel", e) { "Audio capture cancel failed: ${e.message}" }
            }
        _state.update {
            it.copy(
                sessionState = VoiceSessionState.IDLE,
                recordingState = VoiceRecordingState.Cancelled,
                transcriptText = "",
                pendingTranscriptionDispatch = false
            )
        }
    }

    private fun handleCaptureInterruption(reason: String) {
        cancelDurationWatchdog()
        runCatching { captureDriver.cancelCapture() }
            .onFailure { e ->
                YaanLogger.w("VoiceViewModel", e) { "Cleanup after disconnect failed: ${e.message}" }
            }
        val safeReason = reason.ifBlank { "Audio input device disconnected" }
        _state.update {
            it.copy(
                sessionState = VoiceSessionState.IDLE,
                recordingState = VoiceRecordingState.Error(safeReason),
                pendingTranscriptionDispatch = false
            )
        }
    }

    private fun startDurationWatchdog() {
        cancelDurationWatchdog()
        if (maxRecordingDurationMs <= 0L) return
        watchdogJob = viewModelScope.launch(dispatchers.default) {
            kotlinx.coroutines.delay(maxRecordingDurationMs)
            onMaxDurationReached()
        }
    }

    private fun cancelDurationWatchdog() {
        watchdogJob?.cancel()
        watchdogJob = null
    }

    private fun onMaxDurationReached() {
        if (_state.value.sessionState != VoiceSessionState.LISTENING) return
        watchdogJob = null
        runCatching { captureDriver.stopCapture() }
            .onFailure { e ->
                YaanLogger.w("VoiceViewModel", e) { "Watchdog auto-stop capture failed: ${e.message}" }
            }
        _state.update {
            it.copy(
                sessionState = VoiceSessionState.THINKING,
                recordingState = VoiceRecordingState.Idle,
                pendingTranscriptionDispatch = true,
                durationLimitNotice = MAX_DURATION_REACHED_MESSAGE
            )
        }
        onAutoStopTranscription()
    }

    override fun onCleared() {
        cancelDurationWatchdog()
        super.onCleared()
    }

    companion object {
        const val MAX_RECORDING_DURATION_MS: Long = 10L * 60L * 1000L
        const val MAX_DURATION_REACHED_MESSAGE: String =
            "Maximum recording duration (10 minutes) reached. Recording auto-stopped and sent for transcription."
    }
}
