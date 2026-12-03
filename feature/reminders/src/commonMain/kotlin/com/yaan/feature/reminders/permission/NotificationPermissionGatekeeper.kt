package com.yaan.feature.reminders.permission

/**
 * Multiplatform permission states for reminder/alarm notifications (Android 13+ POST_NOTIFICATIONS).
 */
enum class NotificationPermissionGateStatus {
    NOT_REQUIRED,
    GRANTED,
    DENIED,
    SHOULD_SHOW_RATIONALE,
    REVOKED,
}

/**
 * Result of checking or updating notification permission status.
 */
data class NotificationPermissionCheckResult(
    val status: NotificationPermissionGateStatus,
    val canScheduleAlarms: Boolean,
    val rationaleMessage: String? = null,
)

/**
 * Multiplatform gatekeeper that validates notification permission before scheduling alarms
 * and produces user-friendly rationale copy when permission is denied or revoked (#169).
 */
interface NotificationPermissionGatekeeper {
    fun checkPermission(): NotificationPermissionCheckResult

    fun onPermissionOutcome(
        granted: Boolean,
        shouldShowRationale: Boolean = false,
    ): NotificationPermissionCheckResult

    companion object {
        const val RATIONALE_PROMPT_MESSAGE =
            "Notifications are needed to fire scheduled reminders and alarms on time. Please allow notification access."

        const val DENIED_MESSAGE =
            "Notification permission is denied. Enable notifications to avoid missing scheduled reminders."

        const val REVOKED_MESSAGE =
            "Notification permission was revoked. Open system Settings to re-enable notifications for YAAN reminders."

        fun rationaleFor(status: NotificationPermissionGateStatus): String? = when (status) {
            NotificationPermissionGateStatus.NOT_REQUIRED,
            NotificationPermissionGateStatus.GRANTED -> null
            NotificationPermissionGateStatus.SHOULD_SHOW_RATIONALE -> RATIONALE_PROMPT_MESSAGE
            NotificationPermissionGateStatus.DENIED -> DENIED_MESSAGE
            NotificationPermissionGateStatus.REVOKED -> REVOKED_MESSAGE
        }
    }
}

/**
 * Stateful in-memory [NotificationPermissionGatekeeper] suitable for KMP common defaults, iOS/desktop
 * bridges, and deterministic unit testing.
 */
class DefaultNotificationPermissionGatekeeper(
    initialStatus: NotificationPermissionGateStatus = NotificationPermissionGateStatus.GRANTED,
) : NotificationPermissionGatekeeper {

    private var currentStatus: NotificationPermissionGateStatus = initialStatus
    private var wasPreviouslyGranted: Boolean = initialStatus == NotificationPermissionGateStatus.GRANTED

    override fun checkPermission(): NotificationPermissionCheckResult = resultFor(currentStatus)

    override fun onPermissionOutcome(
        granted: Boolean,
        shouldShowRationale: Boolean,
    ): NotificationPermissionCheckResult {
        currentStatus = if (granted) {
            wasPreviouslyGranted = true
            NotificationPermissionGateStatus.GRANTED
        } else {
            when {
                wasPreviouslyGranted -> NotificationPermissionGateStatus.REVOKED
                shouldShowRationale -> NotificationPermissionGateStatus.SHOULD_SHOW_RATIONALE
                else -> NotificationPermissionGateStatus.DENIED
            }
        }
        return resultFor(currentStatus)
    }

    private fun resultFor(status: NotificationPermissionGateStatus): NotificationPermissionCheckResult {
        val allowed = status == NotificationPermissionGateStatus.GRANTED ||
            status == NotificationPermissionGateStatus.NOT_REQUIRED
        return NotificationPermissionCheckResult(
            status = status,
            canScheduleAlarms = allowed,
            rationaleMessage = NotificationPermissionGatekeeper.rationaleFor(status),
        )
    }
}
