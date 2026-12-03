package com.yaan.feature.reminders.permission

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build

/**
 * Android 13+ (API 33+) [NotificationPermissionGatekeeper] checking `POST_NOTIFICATIONS`
 * runtime permission status and tracking revocation transitions.
 */
class AndroidNotificationPermissionGatekeeper(
    private val context: Context,
    private val sdkIntProvider: () -> Int = { Build.VERSION.SDK_INT },
    private val rationaleProvider: () -> Boolean = { false },
) : NotificationPermissionGatekeeper {

    private var wasPreviouslyGranted: Boolean = false

    override fun checkPermission(): NotificationPermissionCheckResult {
        if (sdkIntProvider() < TIRAMISU_API_LEVEL) {
            return NotificationPermissionCheckResult(
                status = NotificationPermissionGateStatus.NOT_REQUIRED,
                canScheduleAlarms = true,
                rationaleMessage = null,
            )
        }
        val granted = context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED
        return evaluate(granted = granted, shouldShowRationale = rationaleProvider())
    }

    override fun onPermissionOutcome(
        granted: Boolean,
        shouldShowRationale: Boolean,
    ): NotificationPermissionCheckResult {
        if (sdkIntProvider() < TIRAMISU_API_LEVEL) {
            return NotificationPermissionCheckResult(
                status = NotificationPermissionGateStatus.NOT_REQUIRED,
                canScheduleAlarms = true,
                rationaleMessage = null,
            )
        }
        return evaluate(granted = granted, shouldShowRationale = shouldShowRationale)
    }

    private fun evaluate(
        granted: Boolean,
        shouldShowRationale: Boolean,
    ): NotificationPermissionCheckResult {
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
            shouldShowRationale -> NotificationPermissionGateStatus.SHOULD_SHOW_RATIONALE
            else -> NotificationPermissionGateStatus.DENIED
        }
        return NotificationPermissionCheckResult(
            status = status,
            canScheduleAlarms = false,
            rationaleMessage = NotificationPermissionGatekeeper.rationaleFor(status),
        )
    }

    companion object {
        const val TIRAMISU_API_LEVEL = 33
    }
}
