package com.yaan.feature.reminders

import com.yaan.feature.reminders.permission.JvmNotificationPermissionGatekeeper
import com.yaan.feature.reminders.permission.NotificationPermissionGateStatus
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class JvmNotificationPermissionGatekeeperTest {

    @Test
    fun `JvmNotificationPermissionGatekeeper reports NOT_REQUIRED and allows scheduling`() {
        val gatekeeper = JvmNotificationPermissionGatekeeper()
        val result = gatekeeper.checkPermission()

        assertEquals(NotificationPermissionGateStatus.NOT_REQUIRED, result.status)
        assertTrue(result.canScheduleAlarms)
        assertNull(result.rationaleMessage)
    }
}
