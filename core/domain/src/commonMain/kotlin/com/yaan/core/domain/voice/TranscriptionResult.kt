package com.yaan.core.domain.voice

import kotlinx.serialization.Serializable

/**
 * Raw speech-to-text hypothesis emitted by the on-device ASR engine (#135).
 */
@Serializable
data class TranscriptionResult(
    val text: String,
    val confidence: Float,
)

sealed interface TranscriptionValidation {
    data class Accepted(val result: TranscriptionResult) : TranscriptionValidation
    data class Rejected(val result: TranscriptionResult, val reason: String) : TranscriptionValidation
}

/**
 * Filters out low-confidence or blank transcriptions below the acceptance threshold (#135).
 */
object TranscriptionConfidenceFilter {
    const val DEFAULT_MIN_CONFIDENCE: Float = 0.65f

    fun isAccepted(
        result: TranscriptionResult,
        minConfidence: Float = DEFAULT_MIN_CONFIDENCE,
    ): Boolean {
        if (!result.confidence.isFinite()) return false
        if (result.text.isBlank()) return false
        return result.confidence >= minConfidence
    }

    fun filter(
        result: TranscriptionResult,
        minConfidence: Float = DEFAULT_MIN_CONFIDENCE,
    ): TranscriptionValidation {
        if (!result.confidence.isFinite()) {
            return TranscriptionValidation.Rejected(result, "Non-finite transcription confidence score")
        }
        if (result.text.isBlank()) {
            return TranscriptionValidation.Rejected(result, "Blank transcription text")
        }
        if (result.confidence < minConfidence) {
            return TranscriptionValidation.Rejected(
                result,
                "Confidence ${result.confidence} is below minimum threshold $minConfidence"
            )
        }
        return TranscriptionValidation.Accepted(result)
    }
}
