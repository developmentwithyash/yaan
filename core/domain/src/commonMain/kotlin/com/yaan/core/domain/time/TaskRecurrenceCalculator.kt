package com.yaan.core.domain.time

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.Instant
import kotlinx.datetime.TimeZone
import kotlinx.datetime.plus

/**
 * Supported task recurrence intervals for repeating commitments.
 */
enum class TaskRecurrenceInterval {
    DAILY,
    WEEKLY,
    BIWEEKLY,
    MONTHLY,
}

/**
 * Pure-Kotlin domain calculator that resolves the next scheduled due timestamp
 * for recurring tasks while preserving the original schedule anchor across
 * month-end rollovers, leap years, and overdue completions.
 */
object TaskRecurrenceCalculator {

    fun nextDueEpochMs(
        originalDueEpochMs: Long,
        completedAtEpochMs: Long,
        interval: TaskRecurrenceInterval,
        timeZone: TimeZone = TimeZone.UTC,
    ): Long {
        val originalInstant = Instant.fromEpochMilliseconds(originalDueEpochMs)
        var step = 1
        while (true) {
            val candidate = advanceFromAnchor(originalInstant, step, interval, timeZone)
            val candidateMs = candidate.toEpochMilliseconds()
            if (candidateMs > completedAtEpochMs) {
                return candidateMs
            }
            step++
        }
    }

    private fun advanceFromAnchor(
        anchor: Instant,
        step: Int,
        interval: TaskRecurrenceInterval,
        timeZone: TimeZone,
    ): Instant {
        return when (interval) {
            TaskRecurrenceInterval.DAILY -> anchor.plus(step, DateTimeUnit.DAY, timeZone)
            TaskRecurrenceInterval.WEEKLY -> anchor.plus(step * 7, DateTimeUnit.DAY, timeZone)
            TaskRecurrenceInterval.BIWEEKLY -> anchor.plus(step * 14, DateTimeUnit.DAY, timeZone)
            TaskRecurrenceInterval.MONTHLY -> anchor.plus(step, DateTimeUnit.MONTH, timeZone)
        }
    }
}
