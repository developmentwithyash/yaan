package com.yaan.feature.reminders

import com.yaan.core.domain.model.Reminder
import com.yaan.core.domain.model.SnoozeDuration

data class RemindersState(
    val reminders: List<Reminder> = emptyList(),
    val isLoading: Boolean = false,
    val errorMessage: String? = null,
    val defaultSnoozeDuration: SnoozeDuration = SnoozeDuration.DEFAULT,
)

sealed interface RemindersIntent {
    data class AcknowledgeReminder(val id: String) : RemindersIntent
    data class SnoozeReminder(val id: String) : RemindersIntent
    data class DeleteReminder(val id: String) : RemindersIntent
    data class SetDefaultSnoozeDuration(val duration: SnoozeDuration) : RemindersIntent
}
