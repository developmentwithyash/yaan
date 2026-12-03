package com.yaan.feature.reminders

import com.yaan.core.common.datetime.nowInstant
import com.yaan.core.common.dispatcher.TestCoroutineDispatchers
import com.yaan.core.common.result.YaanResult
import com.yaan.core.domain.model.AlarmAckState
import com.yaan.core.domain.model.Reminder
import com.yaan.core.domain.repository.ReminderRepository
import com.yaan.feature.reminders.permission.DefaultNotificationPermissionGatekeeper
import com.yaan.feature.reminders.permission.JvmNotificationPermissionGatekeeper
import com.yaan.feature.reminders.permission.NotificationPermissionCheckResult
import com.yaan.feature.reminders.permission.NotificationPermissionGateStatus
import com.yaan.feature.reminders.permission.NotificationPermissionGatekeeper
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

private class ToggleablePermissionGatekeeper(
    var currentGranted: Boolean = true,
    var shouldShowRationale: Boolean = false,
) : NotificationPermissionGatekeeper {

    private var wasPreviouslyGranted = currentGranted

    override fun checkPermission(): NotificationPermissionCheckResult {
        return evaluate(granted = currentGranted, rationale = shouldShowRationale)
    }

    override fun onPermissionOutcome(
        granted: Boolean,
        shouldShowRationale: Boolean,
    ): NotificationPermissionCheckResult {
        this.currentGranted = granted
        this.shouldShowRationale = shouldShowRationale
        return evaluate(granted = granted, rationale = shouldShowRationale)
    }

    private fun evaluate(granted: Boolean, rationale: Boolean): NotificationPermissionCheckResult {
        if (granted) {
            wasPreviouslyGranted = true
            return NotificationPermissionCheckResult(
                status = NotificationPermissionGateStatus.GRANTED,
                canScheduleAlarms = true,
                rationaleMessage = null,
            )
        }
        val status = when {
            wasPreviouslyGranted -> NotificationPermissionGateStatus.REVOKED
            rationale -> NotificationPermissionGateStatus.SHOULD_SHOW_RATIONALE
            else -> NotificationPermissionGateStatus.DENIED
        }
        return NotificationPermissionCheckResult(
            status = status,
            canScheduleAlarms = false,
            rationaleMessage = NotificationPermissionGatekeeper.rationaleFor(status),
        )
    }
}

private class PermissionStubReminderRepository : ReminderRepository {
    val reminders = mutableListOf<Reminder>()
    override fun observeReminders(): Flow<List<Reminder>> = flowOf(reminders)
    override suspend fun getReminders(): YaanResult<List<Reminder>> = YaanResult.Success(reminders)
    override suspend fun getReminderById(id: String): YaanResult<Reminder?> =
        YaanResult.Success(reminders.find { it.id == id })
    override suspend fun scheduleReminder(reminder: Reminder): YaanResult<Unit> {
        reminders.removeAll { it.id == reminder.id }
        reminders.add(reminder)
        return YaanResult.Success(Unit)
    }
    override suspend fun updateAckState(id: String, ackState: AlarmAckState): YaanResult<Unit> =
        YaanResult.Success(Unit)
    override suspend fun deleteReminder(id: String): YaanResult<Unit> = YaanResult.Success(Unit)
}

class NotificationPermissionGatekeeperTest {

    @Test
    fun `JvmNotificationPermissionGatekeeper reports NOT_REQUIRED and allows scheduling`() {
        val gatekeeper = JvmNotificationPermissionGatekeeper()
        val result = gatekeeper.checkPermission()

        assertEquals(NotificationPermissionGateStatus.NOT_REQUIRED, result.status)
        assertTrue(result.canScheduleAlarms)
        assertNull(result.rationaleMessage)
    }

    @Test
    fun `DefaultNotificationPermissionGatekeeper transitions cleanly from GRANTED to REVOKED when denied later`() {
        val gatekeeper = DefaultNotificationPermissionGatekeeper(NotificationPermissionGateStatus.GRANTED)
        assertTrue(gatekeeper.checkPermission().canScheduleAlarms)

        val deniedAfterGrant = gatekeeper.onPermissionOutcome(granted = false, shouldShowRationale = false)
        assertEquals(NotificationPermissionGateStatus.REVOKED, deniedAfterGrant.status)
        assertFalse(deniedAfterGrant.canScheduleAlarms)
        assertNotNull(deniedAfterGrant.rationaleMessage)
        assertTrue(deniedAfterGrant.rationaleMessage!!.contains("Settings", ignoreCase = true))

        val regranted = gatekeeper.onPermissionOutcome(granted = true)
        assertEquals(NotificationPermissionGateStatus.GRANTED, regranted.status)
        assertTrue(regranted.canScheduleAlarms)
        assertNull(regranted.rationaleMessage)
    }

    @Test
    fun `RemindersViewModel emits permission rationale when denied and updates when revoked`() = runTest {
        val repository = PermissionStubReminderRepository()
        val reminder = Reminder(
            id = "rem-perm-1",
            title = "Take medication",
            triggerTime = nowInstant(),
        )
        repository.scheduleReminder(reminder)

        val gatekeeper = ToggleablePermissionGatekeeper(
            currentGranted = false,
            shouldShowRationale = true,
        )
        val viewModel = RemindersViewModel(
            reminderRepository = repository,
            dispatchers = TestCoroutineDispatchers(),
            permissionGatekeeper = gatekeeper,
        )

        // Initial check emits rationale state
        assertEquals(NotificationPermissionGateStatus.SHOULD_SHOW_RATIONALE, viewModel.state.value.permissionStatus)
        assertNotNull(viewModel.state.value.permissionRationaleMessage)

        // User dismisses rationale banner
        viewModel.onIntent(RemindersIntent.DismissPermissionRationale)
        assertNull(viewModel.state.value.permissionRationaleMessage)

        // User grants permission -> rationale cleared, status becomes GRANTED
        viewModel.onIntent(RemindersIntent.UpdateNotificationPermission(granted = true))
        assertEquals(NotificationPermissionGateStatus.GRANTED, viewModel.state.value.permissionStatus)
        assertNull(viewModel.state.value.permissionRationaleMessage)

        // OS revokes permission in background -> CheckNotificationPermission emits REVOKED with rationale
        gatekeeper.currentGranted = false
        gatekeeper.shouldShowRationale = false
        viewModel.onIntent(RemindersIntent.CheckNotificationPermission)
        assertEquals(NotificationPermissionGateStatus.REVOKED, viewModel.state.value.permissionStatus)
        assertNotNull(viewModel.state.value.permissionRationaleMessage)

        // Snoozing while revoked preserves rationale warning in state
        viewModel.onIntent(RemindersIntent.SnoozeReminder("rem-perm-1"))
        assertEquals(NotificationPermissionGateStatus.REVOKED, viewModel.state.value.permissionStatus)
        assertNotNull(viewModel.state.value.permissionRationaleMessage)
    }

    @Test
    fun `RemindersViewModel handles initial permanent denial cleanly`() = runTest {
        val repository = PermissionStubReminderRepository()
        val gatekeeper = ToggleablePermissionGatekeeper(
            currentGranted = false,
            shouldShowRationale = false,
        )
        val viewModel = RemindersViewModel(
            reminderRepository = repository,
            dispatchers = TestCoroutineDispatchers(),
            permissionGatekeeper = gatekeeper,
        )

        assertEquals(NotificationPermissionGateStatus.DENIED, viewModel.state.value.permissionStatus)
        val message = viewModel.state.value.permissionRationaleMessage
        assertNotNull(message)
        assertTrue(message.contains("notification", ignoreCase = true))
    }
}
