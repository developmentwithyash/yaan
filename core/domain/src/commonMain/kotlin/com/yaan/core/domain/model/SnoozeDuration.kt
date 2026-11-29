package com.yaan.core.domain.model

import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes

/**
 * Configurable snooze interval presets available for reminders (#85).
 */
enum class SnoozeDuration(val minutes: Int) {
    FIVE_MINUTES(5),
    TEN_MINUTES(10),
    THIRTY_MINUTES(30),
    ONE_HOUR(60);

    val duration: Duration
        get() = minutes.minutes

    companion object {
        val DEFAULT: SnoozeDuration = TEN_MINUTES
    }
}
