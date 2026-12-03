package com.yaan.feature.reminders

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.yaan.core.common.datetime.nowInstant
import com.yaan.core.common.dispatcher.CoroutineDispatchers
import com.yaan.core.domain.model.AlarmAckState
import com.yaan.core.domain.model.SnoozeDuration
import com.yaan.core.domain.repository.ReminderRepository
import com.yaan.feature.reminders.permission.DefaultNotificationPermissionGatekeeper
import com.yaan.feature.reminders.permission.NotificationPermissionCheckResult
import com.yaan.feature.reminders.permission.NotificationPermissionGatekeeper
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.datetime.Instant

class RemindersViewModel(
    private val reminderRepository: ReminderRepository,
    private val dispatchers: CoroutineDispatchers,
    private val clockNow: () -> Instant = { nowInstant() },
    private val permissionGatekeeper: NotificationPermissionGatekeeper = DefaultNotificationPermissionGatekeeper(),
) : ViewModel() {

    private val _state = MutableStateFlow(RemindersState(isLoading = true))
    val state = _state.asStateFlow()

    init {
        refreshPermissionState()
        observeReminders()
        loadDefaultSnoozeDuration()
    }

    private fun refreshPermissionState(): NotificationPermissionCheckResult {
        val result = permissionGatekeeper.checkPermission()
        applyPermissionResult(result)
        return result
    }

    private fun applyPermissionResult(result: NotificationPermissionCheckResult) {
        _state.update {
            it.copy(
                permissionStatus = result.status,
                permissionRationaleMessage = result.rationaleMessage,
            )
        }
    }

    private fun observeReminders() {
        viewModelScope.launch(dispatchers.main) {
            reminderRepository.observeReminders().collect { list ->
                _state.update { it.copy(reminders = list, isLoading = false) }
            }
        }
    }

    private fun loadDefaultSnoozeDuration() {
        viewModelScope.launch(dispatchers.main) {
            val activeDuration = reminderRepository.getDefaultSnoozeDuration()
            _state.update { it.copy(defaultSnoozeDuration = activeDuration) }
        }
    }

    fun onIntent(intent: RemindersIntent) {
        when (intent) {
            is RemindersIntent.AcknowledgeReminder -> {
                viewModelScope.launch(dispatchers.main) {
                    reminderRepository.updateAckState(intent.id, AlarmAckState.ACKNOWLEDGED)
                }
            }
            is RemindersIntent.SnoozeReminder -> {
                viewModelScope.launch(dispatchers.main) {
                    refreshPermissionState()
                    val activeSnooze = reminderRepository.getDefaultSnoozeDuration()
                    val existingResult = reminderRepository.getReminderById(intent.id)
                    existingResult.onSuccess { existing ->
                        if (existing != null) {
                            val updated = existing.copy(
                                triggerTime = clockNow() + activeSnooze.duration,
                                ackState = AlarmAckState.SNOOZED,
                            )
                            reminderRepository.scheduleReminder(updated)
                        } else {
                            reminderRepository.updateAckState(intent.id, AlarmAckState.SNOOZED)
                        }
                    }
                }
            }
            is RemindersIntent.DeleteReminder -> {
                viewModelScope.launch(dispatchers.main) {
                    reminderRepository.deleteReminder(intent.id)
                }
            }
            is RemindersIntent.SetDefaultSnoozeDuration -> {
                viewModelScope.launch(dispatchers.main) {
                    reminderRepository.setDefaultSnoozeDuration(intent.duration).onSuccess {
                        _state.update { it.copy(defaultSnoozeDuration = intent.duration) }
                    }
                }
            }
            is RemindersIntent.CheckNotificationPermission -> {
                refreshPermissionState()
            }
            is RemindersIntent.UpdateNotificationPermission -> {
                val result = permissionGatekeeper.onPermissionOutcome(
                    granted = intent.granted,
                    shouldShowRationale = intent.shouldShowRationale,
                )
                applyPermissionResult(result)
            }
            is RemindersIntent.DismissPermissionRationale -> {
                _state.update { it.copy(permissionRationaleMessage = null) }
            }
        }
    }
}
