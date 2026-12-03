package com.yaan.feature.reminders.di

import com.yaan.feature.reminders.RemindersViewModel
import com.yaan.feature.reminders.permission.DefaultNotificationPermissionGatekeeper
import com.yaan.feature.reminders.permission.NotificationPermissionGatekeeper
import org.koin.core.module.dsl.viewModel
import org.koin.dsl.module

val remindersModule = module {
    single<NotificationPermissionGatekeeper> { DefaultNotificationPermissionGatekeeper() }
    viewModel {
        RemindersViewModel(
            reminderRepository = get(),
            dispatchers = get(),
            permissionGatekeeper = get(),
        )
    }
}
