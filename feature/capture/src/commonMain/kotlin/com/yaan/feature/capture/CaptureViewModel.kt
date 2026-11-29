package com.yaan.feature.capture

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.yaan.core.common.datetime.nowInstant
import com.yaan.core.common.dispatcher.CoroutineDispatchers
import com.yaan.core.domain.usecase.CaptureIntentUseCase
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class CaptureViewModel(
    private val captureIntentUseCase: CaptureIntentUseCase,
    private val dispatchers: CoroutineDispatchers,
    private val draftDeduplicator: QuickCaptureDeduplicator = QuickCaptureDeduplicator(),
    private val clockNowMs: () -> Long = { nowInstant().toEpochMilliseconds() },
) : ViewModel() {

    private val _state = MutableStateFlow(CaptureState())
    val state = _state.asStateFlow()

    fun onIntent(intent: CaptureIntent) {
        when (intent) {
            is CaptureIntent.UpdateInput -> {
                val urls = QuickCaptureParser.extractUrlPreviews(intent.text)
                val tags = HashtagExtractor.extractTags(intent.text)
                val urgency = CaptureUrgencyClassifier.classify(intent.text)
                val language = if (intent.text.isBlank()) null else CaptureLanguageDetector.detect(intent.text)
                _state.update {
                    it.copy(
                        inputText = intent.text,
                        detectedUrls = urls,
                        detectedTags = tags,
                        suggestedUrgency = urgency,
                        detectedLanguage = language,
                    )
                }
            }
            is CaptureIntent.Submit -> {
                submitCurrentInput()
            }
            is CaptureIntent.ClearFeedback -> {
                _state.update { it.copy(feedbackMessage = null) }
            }
        }
    }

    private fun submitCurrentInput() {
        val input = _state.value.inputText
        if (input.isBlank()) return
        if (draftDeduplicator.isDuplicate(input, clockNowMs())) {
            _state.update { it.copy(feedbackMessage = "Duplicate capture ignored within deduplication window.") }
            return
        }

        _state.update { it.copy(isSubmitting = true) }
        viewModelScope.launch(dispatchers.main) {
            val result = captureIntentUseCase(input, explicitTags = _state.value.detectedTags)
            result.fold(
                onSuccess = { message ->
                    _state.update {
                        it.copy(
                            inputText = "",
                            detectedUrls = emptyList(),
                            detectedTags = emptyList(),
                            suggestedUrgency = CaptureUrgencyLevel.LOW,
                            detectedLanguage = null,
                            isSubmitting = false,
                            feedbackMessage = message
                        )
                    }
                },
                onFailure = { error ->
                    _state.update {
                        it.copy(
                            isSubmitting = false,
                            feedbackMessage = "Error: ${error.message}"
                        )
                    }
                }
            )
        }
    }
}
