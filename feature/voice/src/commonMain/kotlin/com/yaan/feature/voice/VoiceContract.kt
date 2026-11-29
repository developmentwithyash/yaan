package com.yaan.feature.voice

enum class VoiceSessionState {
    IDLE,
    LISTENING,
    THINKING,
    SPEAKING,
}

sealed interface VoiceRecordingState {
    data object Idle : VoiceRecordingState
    data object Recording : VoiceRecordingState
    data object Paused : VoiceRecordingState
    data object Cancelled : VoiceRecordingState
    data class Error(val reason: String) : VoiceRecordingState
}

data class VoiceState(
    val sessionState: VoiceSessionState = VoiceSessionState.IDLE,
    val recordingState: VoiceRecordingState = VoiceRecordingState.Idle,
    val transcriptText: String = "",
    val playbackSpeed: Float = 1.0f,
    val isMuted: Boolean = false,
    val pendingTranscriptionDispatch: Boolean = false,
    val durationLimitNotice: String? = null,
)

sealed interface VoiceIntent {
    data object ToggleListening : VoiceIntent
    data object CancelRecording : VoiceIntent
    data class DeviceDisconnected(val reason: String = "Audio input device disconnected") : VoiceIntent
    data object DismissRecordingError : VoiceIntent
    data object DismissDurationNotice : VoiceIntent
    data object CompleteTranscriptionDispatch : VoiceIntent
    data class SetSpeed(val speed: Float) : VoiceIntent
    data object ToggleMute : VoiceIntent
    data class AudioFrameSampled(val samples: FloatArray, val timestampMs: Long) : VoiceIntent {
        override fun equals(other: Any?): Boolean {
            if (this === other) return true
            if (other !is AudioFrameSampled) return false
            return timestampMs == other.timestampMs && samples.contentEquals(other.samples)
        }

        override fun hashCode(): Int = 31 * samples.contentHashCode() + timestampMs.hashCode()
    }
}
