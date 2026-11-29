package com.yaan.core.domain.time

import kotlinx.datetime.Instant
import kotlinx.datetime.TimeZone
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class TaskRecurrenceRuleTest {

    @Test
    fun testRecurrenceRuleSupportsCustomIntervalMonthEndLeapYearAndDst() {
        val nyZone = TimeZone.of("America/New_York")

        // Month-end clamping: 2026-01-31T10:00Z -> 2026-02-28T10:00Z
        val jan31 = Instant.parse("2026-01-31T10:00:00Z")
        assertEquals(
            Instant.parse("2026-02-28T10:00:00Z"),
            TaskRecurrenceCalculator.calculateNextDue(
                from = jan31,
                rule = RecurrenceRule(IntervalType.MONTHLY, intervalCount = 1),
                timeZone = TimeZone.UTC
            )
        )

        // Leap year: 2024-01-31T10:00Z -> 2024-02-29T10:00Z
        assertEquals(
            Instant.parse("2024-02-29T10:00:00Z"),
            TaskRecurrenceCalculator.calculateNextDue(
                from = Instant.parse("2024-01-31T10:00:00Z"),
                rule = RecurrenceRule(IntervalType.MONTHLY),
                timeZone = TimeZone.UTC
            )
        )

        // CUSTOM_INTERVAL_DAYS = 10
        assertEquals(
            Instant.parse("2026-03-11T09:00:00Z"),
            TaskRecurrenceCalculator.calculateNextDue(
                from = Instant.parse("2026-03-01T09:00:00Z"),
                rule = RecurrenceRule(IntervalType.CUSTOM_INTERVAL_DAYS, intervalCount = 10),
                timeZone = TimeZone.UTC
            )
        )

        // DST spring forward in America/New_York (2026-03-08 02:00 jumps EST -05:00 -> EDT -04:00)
        // 2026-03-07 09:00 EST = 14:00Z -> next day 2026-03-08 09:00 EDT = 13:00Z
        val beforeDst = Instant.parse("2026-03-07T14:00:00Z")
        val afterDst = TaskRecurrenceCalculator.calculateNextDue(
            from = beforeDst,
            rule = RecurrenceRule(IntervalType.DAILY),
            timeZone = nyZone
        )
        assertEquals(Instant.parse("2026-03-08T13:00:00Z"), afterDst)

        assertFailsWith<IllegalArgumentException> {
            RecurrenceRule(IntervalType.DAILY, intervalCount = 0)
        }
    }
}
