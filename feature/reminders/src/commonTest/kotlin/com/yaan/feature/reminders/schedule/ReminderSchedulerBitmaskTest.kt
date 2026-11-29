package com.yaan.feature.reminders.schedule

import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.Instant
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ReminderSchedulerBitmaskTest {

    @Test
    fun `DaysOfWeekBitmask encodes standard flags and roundtrips JSON`() {
        val mwf = DaysOfWeekBitmask.of(DayOfWeek.MONDAY, DayOfWeek.WEDNESDAY, DayOfWeek.FRIDAY)
        assertEquals((1 or 4 or 16).toByte(), mwf.mask)
        assertTrue(mwf.includes(DayOfWeek.MONDAY))
        assertFalse(mwf.includes(DayOfWeek.TUESDAY))
        assertTrue(mwf.includes(DayOfWeek.WEDNESDAY))
        assertFalse(mwf.includes(DayOfWeek.THURSDAY))
        assertTrue(mwf.includes(DayOfWeek.FRIDAY))
        assertFalse(mwf.includes(DayOfWeek.SATURDAY))
        assertFalse(mwf.includes(DayOfWeek.SUNDAY))

        val json = mwf.toJson()
        val restored = DaysOfWeekBitmask.fromJson(json)
        assertEquals(mwf, restored)
        assertEquals(setOf(DayOfWeek.MONDAY, DayOfWeek.WEDNESDAY, DayOfWeek.FRIDAY), restored.toDays())
    }

    @Test
    fun `nextOccurrence advances across boundary weekend days and exact cutoff`() {
        val mwf = DaysOfWeekBitmask.of(DayOfWeek.MONDAY, DayOfWeek.WEDNESDAY, DayOfWeek.FRIDAY)
        val utc = TimeZone.UTC

        // 2024-01-05 is Friday
        val fridayMorningBefore = LocalDateTime(2024, 1, 5, 8, 30).toInstant(utc).toEpochMilliseconds()
        val sameDayNine = mwf.nextOccurrence(fridayMorningBefore, targetHour = 9, targetMinute = 0, timeZone = utc)
        assertEquals(LocalDateTime(2024, 1, 5, 9, 0), Instant.fromEpochMilliseconds(sameDayNine).toLocalDateTime(utc))

        // At 09:00 exactly on Friday -> wraps to Monday 2024-01-08 09:00
        val fridayNineExact = LocalDateTime(2024, 1, 5, 9, 0).toInstant(utc).toEpochMilliseconds()
        val mondayNine = mwf.nextOccurrence(fridayNineExact, targetHour = 9, targetMinute = 0, timeZone = utc)
        val mondayLocal = Instant.fromEpochMilliseconds(mondayNine).toLocalDateTime(utc)
        assertEquals(LocalDateTime(2024, 1, 8, 9, 0), mondayLocal)
        assertEquals(DayOfWeek.MONDAY, mondayLocal.dayOfWeek)
    }

    @Test
    fun `nextOccurrence respects local timezone day boundary and rejects empty mask`() {
        assertFailsWith<IllegalArgumentException> {
            DaysOfWeekBitmask(0).nextOccurrence(1_700_000_000_000L, targetHour = 9, targetMinute = 0)
        }

        // Asia/Kolkata is UTC+05:30: 2024-01-04 20:00 UTC is already 2024-01-05 01:30 IST (Friday)
        val ist = TimeZone.of("Asia/Kolkata")
        val fridaySchedule = DaysOfWeekBitmask(DaysOfWeekBitmask.FRIDAY)
        val scheduler = ReminderScheduler(timeZone = ist)

        val utcThursdayEvening = LocalDateTime(2024, 1, 4, 20, 0).toInstant(TimeZone.UTC).toEpochMilliseconds()
        val nextIstEpoch = scheduler.nextOccurrence(fridaySchedule, utcThursdayEvening, targetHour = 7, targetMinute = 15)
        val nextIstLocal = Instant.fromEpochMilliseconds(nextIstEpoch).toLocalDateTime(ist)

        assertEquals(LocalDateTime(2024, 1, 5, 7, 15), nextIstLocal)
        assertEquals(DayOfWeek.FRIDAY, nextIstLocal.dayOfWeek)
    }
}
