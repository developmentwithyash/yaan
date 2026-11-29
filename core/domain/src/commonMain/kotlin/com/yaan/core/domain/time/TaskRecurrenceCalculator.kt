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

enum class IntervalType {
    DAILY,
    WEEKLY,
    MONTHLY,
    CUSTOM_INTERVAL_DAYS,
}

/**
 * Configurable recurrence interval rule supporting fixed and custom day intervals (Issue #113).
 */
data class RecurrenceRule(
    val type: IntervalType,
    val intervalCount: Int = 1,
) {
    init {
        require(intervalCount >= 1) { "intervalCount must be >= 1, was $intervalCount" }
    }
}

/**
 * Pure-Kotlin domain calculator that resolves the next scheduled due timestamp
 * for recurring tasks while preserving the original schedule anchor across
 * month-end rollovers, leap years, DST shifts, and overdue completions.
 */
object TaskRecurrenceCalculator {

    fun calculateNextDue(
        from: Instant,
        rule: RecurrenceRule,
        timeZone: TimeZone = TimeZone.UTC,
    ): Instant {
        val count = rule.intervalCount
        return when (rule.type) {
            IntervalType.DAILY -> from.plus(count, DateTimeUnit.DAY, timeZone)
            IntervalType.WEEKLY -> from.plus(count, DateTimeUnit.WEEK, timeZone)
            IntervalType.MONTHLY -> from.plus(count, DateTimeUnit.MONTH, timeZone)
            IntervalType.CUSTOM_INTERVAL_DAYS -> from.plus(count, DateTimeUnit.DAY, timeZone)
        }
    }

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
