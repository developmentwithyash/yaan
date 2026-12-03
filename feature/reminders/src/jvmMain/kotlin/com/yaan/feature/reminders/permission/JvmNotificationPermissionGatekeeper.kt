package com.yaan.feature.reminders.permission

/**
 * Desktop JVM implementation of [NotificationPermissionGatekeeper].
 * Desktop platforms do not require Android 13+ runtime POST_NOTIFICATIONS prompts.
 */
class JvmNotificationPermissionGatekeeper : NotificationPermissionGatekeeper {

    override fun checkPermission(): NotificationPermissionCheckResult = NotificationPermissionCheckResult(
        status = NotificationPermissionGateStatus.NOT_REQUIRED,
        canScheduleAlarms = true,
        rationaleMessage = null,
    )

    override fun onPermissionOutcome(
        granted: Boolean,
        shouldShowRationale: Boolean,
    ): NotificationPermissionCheckResult = checkPermission()
}
