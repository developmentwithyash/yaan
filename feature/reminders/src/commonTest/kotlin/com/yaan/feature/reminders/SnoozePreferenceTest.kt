package com.yaan.feature.reminders

import com.yaan.core.common.dispatcher.CoroutineDispatchers
import com.yaan.core.data.repository.InMemoryReminderRepository
import com.yaan.core.domain.model.AlarmAckState
import com.yaan.core.domain.model.Reminder
import com.yaan.core.domain.model.SnoozeDuration
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.datetime.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.time.Duration.Companion.minutes

@OptIn(ExperimentalCoroutinesApi::class)
class SnoozePreferenceTest {

    private class TestDispatchers(private val d: CoroutineDispatcher) : CoroutineDispatchers {
        override val main: CoroutineDispatcher = d
        override val io: CoroutineDispatcher = d
        override val default: CoroutineDispatcher = d
        override val unconfined: CoroutineDispatcher = d
    }

    @Test
    fun `InMemoryReminderRepository persists default snooze preference across all intervals`() = runTest {
        val repo = InMemoryReminderRepository()
        assertEquals(SnoozeDuration.TEN_MINUTES, repo.getDefaultSnoozeDuration())

        for (preset in listOf(
            SnoozeDuration.FIVE_MINUTES,
            SnoozeDuration.THIRTY_MINUTES,
            SnoozeDuration.ONE_HOUR,
            SnoozeDuration.TEN_MINUTES
        )) {
            repo.setDefaultSnoozeDuration(preset)
            assertEquals(preset, repo.getDefaultSnoozeDuration())
        }
    }

    @Test
    fun `RemindersViewModel snooze uses active user snooze preference`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        try {
            val now = Instant.fromEpochMilliseconds(1_700_000_000_000L)
            val repo = InMemoryReminderRepository()
            repo.scheduleReminder(
                Reminder(
                    id = "rem-pref-1",
                    title = "Pay cloud bill",
                    triggerTime = now,
                    createdAt = now
                )
            )

            val viewModel = RemindersViewModel(
                reminderRepository = repo,
                dispatchers = TestDispatchers(dispatcher),
                clockNow = { now }
            )
            advanceUntilIdle()
            assertEquals(SnoozeDuration.TEN_MINUTES, viewModel.state.value.defaultSnoozeDuration)

            viewModel.onIntent(RemindersIntent.SetDefaultSnoozeDuration(SnoozeDuration.THIRTY_MINUTES))
            advanceUntilIdle()
            assertEquals(SnoozeDuration.THIRTY_MINUTES, viewModel.state.value.defaultSnoozeDuration)
            assertEquals(SnoozeDuration.THIRTY_MINUTES, repo.getDefaultSnoozeDuration())

            viewModel.onIntent(RemindersIntent.SnoozeReminder("rem-pref-1"))
            advanceUntilIdle()

            val updated = repo.getReminderById("rem-pref-1")
            val reminder = (updated as com.yaan.core.common.result.YaanResult.Success).data
            assertNotNull(reminder)
            assertEquals(AlarmAckState.SNOOZED, reminder.ackState)
            assertEquals(now + 30.minutes, reminder.triggerTime)

            viewModel.onIntent(RemindersIntent.SetDefaultSnoozeDuration(SnoozeDuration.ONE_HOUR))
            advanceUntilIdle()
            viewModel.onIntent(RemindersIntent.SnoozeReminder("rem-pref-1"))
            advanceUntilIdle()

            val updatedHour = (repo.getReminderById("rem-pref-1") as com.yaan.core.common.result.YaanResult.Success).data
            assertEquals(now + 60.minutes, updatedHour?.triggerTime)
        } finally {
            Dispatchers.resetMain()
        }
    }
}
