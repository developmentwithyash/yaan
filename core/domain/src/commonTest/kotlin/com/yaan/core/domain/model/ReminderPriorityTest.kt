package com.yaan.core.domain.model

import kotlinx.datetime.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes

class ReminderPriorityTest {

    @Test
    fun `ReminderPriority defines ascending weights and distinct badge tints`() {
        assertTrue(ReminderPriority.LOW.priorityWeight < ReminderPriority.NORMAL.priorityWeight)
        assertTrue(ReminderPriority.NORMAL.priorityWeight < ReminderPriority.HIGH.priorityWeight)
        assertTrue(ReminderPriority.HIGH.priorityWeight < ReminderPriority.URGENT.priorityWeight)

        val tints = ReminderPriority.entries.map { it.badgeTintHex }.toSet()
        assertEquals(4, tints.size)
        assertEquals(ReminderPriority.NORMAL, ReminderPriority.fromWeightOrDefault(999))
        assertEquals(ReminderPriority.NORMAL, ReminderPriority.fromNameOrDefault("unknown"))
        assertEquals(ReminderPriority.URGENT, ReminderPriority.fromNameOrDefault(" urgent "))
    }

    @Test
    fun `ReminderPriorityComparator orders by priority weight desc then triggerTime asc`() {
        val base = Instant.fromEpochMilliseconds(1_700_000_000_000L)
        val lowEarly = Reminder(
            id = "r1",
            title = "Low Early",
            triggerTime = base + 5.minutes,
            createdAt = base,
            priority = ReminderPriority.LOW
        )
        val urgentLate = Reminder(
            id = "r2",
            title = "Urgent Late",
            triggerTime = base + 30.minutes,
            createdAt = base,
            priority = ReminderPriority.URGENT
        )
        val highLate = Reminder(
            id = "r3",
            title = "High Late",
            triggerTime = base + 20.minutes,
            createdAt = base,
            priority = ReminderPriority.HIGH
        )
        val highEarly = Reminder(
            id = "r4",
            title = "High Early",
            triggerTime = base + 10.minutes,
            createdAt = base,
            priority = ReminderPriority.HIGH
        )
        val defaultPriority = Reminder(
            id = "r5",
            title = "Default Priority",
            triggerTime = base + 1.minutes,
            createdAt = base
        )
        assertEquals(ReminderPriority.NORMAL, defaultPriority.priority)

        val sorted = listOf(lowEarly, urgentLate, highLate, defaultPriority, highEarly)
            .sortedWith(ReminderPriorityComparator)

        assertEquals(listOf("r2", "r4", "r3", "r5", "r1"), sorted.map { it.id })
    }

    @Test
    fun `SnoozeDuration maps 5m 10m 30m 1h presets cleanly`() {
        assertEquals(5, SnoozeDuration.FIVE_MINUTES.minutes)
        assertEquals(10, SnoozeDuration.TEN_MINUTES.minutes)
        assertEquals(30, SnoozeDuration.THIRTY_MINUTES.minutes)
        assertEquals(60, SnoozeDuration.ONE_HOUR.minutes)
        assertEquals(SnoozeDuration.TEN_MINUTES, SnoozeDuration.DEFAULT)
    }
}
