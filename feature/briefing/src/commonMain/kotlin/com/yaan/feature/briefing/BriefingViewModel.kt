package com.yaan.feature.briefing

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.yaan.core.common.datetime.currentLocalDateTime
import com.yaan.core.common.dispatcher.CoroutineDispatchers
import com.yaan.core.common.result.YaanResult
import com.yaan.core.domain.usecase.GetDailyBriefingUseCase
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalDate

class BriefingViewModel(
    private val getDailyBriefingUseCase: GetDailyBriefingUseCase,
    private val dispatchers: CoroutineDispatchers,
    private val todayDate: () -> LocalDate = { currentLocalDateTime().date },
) : ViewModel() {

    private val _state = MutableStateFlow(BriefingState(isLoading = true))
    val state = _state.asStateFlow()

    private var observeJob: Job? = null
    private var refreshJob: Job? = null

    init {
        observeBriefing()
    }

    private fun observeBriefing() {
        observeJob?.cancel()
        observeJob = viewModelScope.launch(dispatchers.main) {
            getDailyBriefingUseCase.observeLatest()
                .catch { cause ->
                    _state.update {
                        it.copy(
                            isLoading = false,
                            errorMessage = cause.message?.ifBlank { null } ?: "Failed to load daily briefing.",
                        )
                    }
                }
                .collect { briefing ->
                    _state.update {
                        it.copy(
                            briefing = briefing,
                            isLoading = false,
                            isStale = briefing?.isOfflineStale ?: false,
                            errorMessage = null,
                        )
                    }
                }
        }
    }

    private fun refreshBriefing() {
        _state.update { it.copy(isLoading = true, errorMessage = null) }
        if (observeJob?.isActive != true) {
            observeBriefing()
        }
        refreshJob?.cancel()
        refreshJob = viewModelScope.launch(dispatchers.main) {
            try {
                when (val result = getDailyBriefingUseCase.getForDate(todayDate())) {
                    is YaanResult.Success -> {
                        _state.update { current ->
                            val resolved = result.data ?: current.briefing
                            current.copy(
                                briefing = resolved,
                                isLoading = false,
                                isStale = resolved?.isOfflineStale ?: false,
                                errorMessage = null,
                            )
                        }
                    }
                    is YaanResult.Failure -> {
                        _state.update {
                            it.copy(
                                isLoading = false,
                                errorMessage = result.error.message.ifBlank { "Unable to refresh daily briefing." },
                            )
                        }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                _state.update {
                    it.copy(
                        isLoading = false,
                        errorMessage = t.message?.ifBlank { null } ?: "Unable to refresh daily briefing.",
                    )
                }
            }
        }
    }

    fun onIntent(intent: BriefingIntent) {
        when (intent) {
            is BriefingIntent.Refresh -> refreshBriefing()
            is BriefingIntent.AdjustConflict -> {
                // Handled via action proposal
            }
            is BriefingIntent.DismissError -> {
                _state.update { it.copy(errorMessage = null) }
            }
        }
    }
}
