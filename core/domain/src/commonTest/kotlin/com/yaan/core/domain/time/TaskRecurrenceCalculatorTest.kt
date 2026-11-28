package com.yaan.core.domain.time

import kotlinx.datetime.Instant
import kotlinx.datetime.TimeZone
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class TaskRecurrenceCalculatorTest {

    private fun epochMs(iso: String): Long = Instant.parse(iso).toEpochMilliseconds()

    @Test
    fun dailyIntervalAdvancesByOneDayOnTimeCompletion() {
        val due = epochMs("2026-11-10T09:00:00Z")
        val completed = epochMs("2026-11-10T08:45:00Z")

        val next = TaskRecurrenceCalculator.nextDueEpochMs(
            originalDueEpochMs = due,
            completedAtEpochMs = completed,
            interval = TaskRecurrenceInterval.DAILY,
            timeZone = TimeZone.UTC
        )

        assertEquals(epochMs("2026-11-11T09:00:00Z"), next)
    }

    @Test
    fun weeklyAndBiweeklyIntervalsAdvanceBySevenAndFourteenDays() {
        val due = epochMs("2026-11-01T14:30:00Z")
        val completed = epochMs("2026-11-01T14:30:00Z")

        val nextWeekly = TaskRecurrenceCalculator.nextDueEpochMs(
            originalDueEpochMs = due,
            completedAtEpochMs = completed,
            interval = TaskRecurrenceInterval.WEEKLY,
            timeZone = TimeZone.UTC
        )
        val nextBiweekly = TaskRecurrenceCalculator.nextDueEpochMs(
            originalDueEpochMs = due,
            completedAtEpochMs = completed,
            interval = TaskRecurrenceInterval.BIWEEKLY,
            timeZone = TimeZone.UTC
        )

        assertEquals(epochMs("2026-11-08T14:30:00Z"), nextWeekly)
        assertEquals(epochMs("2026-11-15T14:30:00Z"), nextBiweekly)
    }

    @Test
    fun monthlyIntervalHandlesMonthEndRolloverAndLeapYears() {
        // Non-leap year: Jan 31 -> Feb 28
        val jan31NonLeap = epochMs("2026-01-31T09:00:00Z")
        assertEquals(
            epochMs("2026-02-28T09:00:00Z"),
            TaskRecurrenceCalculator.nextDueEpochMs(
                originalDueEpochMs = jan31NonLeap,
                completedAtEpochMs = jan31NonLeap,
                interval = TaskRecurrenceInterval.MONTHLY,
                timeZone = TimeZone.UTC
            )
        )

        // Leap year: Jan 31 -> Feb 29
        val jan31Leap = epochMs("2024-01-31T09:00:00Z")
        assertEquals(
            epochMs("2024-02-29T09:00:00Z"),
            TaskRecurrenceCalculator.nextDueEpochMs(
                originalDueEpochMs = jan31Leap,
                completedAtEpochMs = jan31Leap,
                interval = TaskRecurrenceInterval.MONTHLY,
                timeZone = TimeZone.UTC
            )
        )

        // 31-day to 30-day month: Mar 31 -> Apr 30
        val mar31 = epochMs("2026-03-31T18:15:00Z")
        assertEquals(
            epochMs("2026-04-30T18:15:00Z"),
            TaskRecurrenceCalculator.nextDueEpochMs(
                originalDueEpochMs = mar31,
                completedAtEpochMs = mar31,
                interval = TaskRecurrenceInterval.MONTHLY,
                timeZone = TimeZone.UTC
            )
        )
    }

    @Test
    fun dailyIntervalHandlesLeapDayRolloverCorrectly() {
        val feb28Leap = epochMs("2024-02-28T10:00:00Z")
        assertEquals(
            epochMs("2024-02-29T10:00:00Z"),
            TaskRecurrenceCalculator.nextDueEpochMs(
                originalDueEpochMs = feb28Leap,
                completedAtEpochMs = feb28Leap,
                interval = TaskRecurrenceInterval.DAILY,
                timeZone = TimeZone.UTC
            )
        )

        val feb28NonLeap = epochMs("2026-02-28T10:00:00Z")
        assertEquals(
            epochMs("2026-03-01T10:00:00Z"),
            TaskRecurrenceCalculator.nextDueEpochMs(
                originalDueEpochMs = feb28NonLeap,
                completedAtEpochMs = feb28NonLeap,
                interval = TaskRecurrenceInterval.DAILY,
                timeZone = TimeZone.UTC
            )
        )
    }

    @Test
    fun overdueCompletionSkipsPastOccurrencesAndPreservesScheduleAnchor() {
        // Originally due Nov 1 at 09:00, completed 9 days later on Nov 10 at 15:00
        val dueDaily = epochMs("2026-11-01T09:00:00Z")
        val completedLate = epochMs("2026-11-10T15:00:00Z")

        val nextDaily = TaskRecurrenceCalculator.nextDueEpochMs(
            originalDueEpochMs = dueDaily,
            completedAtEpochMs = completedLate,
            interval = TaskRecurrenceInterval.DAILY,
            timeZone = TimeZone.UTC
        )
        assertTrue(nextDaily > completedLate)
        assertEquals(epochMs("2026-11-11T09:00:00Z"), nextDaily)

        // Monthly anchor preservation: Jan 31 completed on Mar 15 -> Mar 31 (not Mar 28)
        val jan31 = epochMs("2026-01-31T09:00:00Z")
        val mar15 = epochMs("2026-03-15T12:00:00Z")
        val nextMonthly = TaskRecurrenceCalculator.nextDueEpochMs(
            originalDueEpochMs = jan31,
            completedAtEpochMs = mar15,
            interval = TaskRecurrenceInterval.MONTHLY,
            timeZone = TimeZone.UTC
        )
        assertTrue(nextMonthly > mar15)
        assertEquals(epochMs("2026-03-31T09:00:00Z"), nextMonthly)
    }
}
