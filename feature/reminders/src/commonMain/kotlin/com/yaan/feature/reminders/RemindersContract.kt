package com.yaan.feature.reminders

import com.yaan.core.domain.model.Reminder
import com.yaan.core.domain.model.SnoozeDuration
import com.yaan.feature.reminders.permission.NotificationPermissionGateStatus

data class RemindersState(
    val reminders: List<Reminder> = emptyList(),
    val isLoading: Boolean = false,
    val errorMessage: String? = null,
    val defaultSnoozeDuration: SnoozeDuration = SnoozeDuration.DEFAULT,
    val permissionStatus: NotificationPermissionGateStatus = NotificationPermissionGateStatus.GRANTED,
    val permissionRationaleMessage: String? = null,
)

sealed interface RemindersIntent {
    data class AcknowledgeReminder(val id: String) : RemindersIntent
    data class SnoozeReminder(val id: String) : RemindersIntent
    data class DeleteReminder(val id: String) : RemindersIntent
    data class SetDefaultSnoozeDuration(val duration: SnoozeDuration) : RemindersIntent
    data object CheckNotificationPermission : RemindersIntent
    data class UpdateNotificationPermission(
        val granted: Boolean,
        val shouldShowRationale: Boolean = false,
    ) : RemindersIntent
    data object DismissPermissionRationale : RemindersIntent
}
