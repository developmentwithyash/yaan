package com.yaan.feature.briefing.conflict

import com.yaan.core.domain.model.AlarmAckState
import com.yaan.core.domain.model.Reminder
import com.yaan.core.domain.model.Task
import com.yaan.core.domain.model.TaskStatus
import kotlinx.datetime.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes

class ScheduleCollisionDetectorTest {

    @Test
    fun `detects partial full and nested overlaps with suggested buffers and skips non-overlapping items`() {
        val t0 = Instant.fromEpochMilliseconds(1_700_000_000_000L)
        val detector = ScheduleCollisionDetector(
            defaultTaskBlockDuration = 30.minutes,
            defaultReminderBlockDuration = 15.minutes,
            minimumBuffer = 10.minutes
        )

        // Nested overlap: Window A [0, 60m], Window B [15m, 30m]
        // Exact/full overlap: Window A [0, 60m] vs Window C [0, 60m]
        // Partial overlap: Window D [50m, 80m] overlaps A [0, 60m]
        // Disjoint: Window E [80m, 100m] touching end of D -> no overlap
        val windows = listOf(
            ScheduleWindow("wA", "Design Review", ScheduledItemKind.TASK, t0, t0 + 60.minutes),
            ScheduleWindow("wB", "Take Meds", ScheduledItemKind.REMINDER, t0 + 15.minutes, t0 + 30.minutes),
            ScheduleWindow("wC", "Sync Standup", ScheduledItemKind.TASK, t0, t0 + 60.minutes),
            ScheduleWindow("wD", "Investor Call", ScheduledItemKind.TASK, t0 + 50.minutes, t0 + 80.minutes),
            ScheduleWindow("wE", "Focus Block", ScheduledItemKind.TASK, t0 + 80.minutes, t0 + 100.minutes),
        )

        val conflicts = detector.detectWindowConflicts(windows)
        val pairs = conflicts.map { setOf(it.primary.id, it.conflicting.id) }.toSet()

        assertTrue(setOf("wA", "wB") in pairs)
        assertTrue(setOf("wA", "wC") in pairs)
        assertTrue(setOf("wA", "wD") in pairs)
        assertTrue(setOf("wD", "wE") !in pairs)

        val partialNotice = conflicts.first { setOf(it.primary.id, it.conflicting.id) == setOf("wA", "wD") }
        assertEquals(10.minutes, partialNotice.overlapDuration)
        assertEquals(t0 + 60.minutes + 10.minutes, partialNotice.suggestedBufferStart)

        // Task + Reminder integration ignores DISMISSED reminders and COMPLETED tasks
        val task = Task(id = "t1", title = "Review PR", dueAt = t0, status = TaskStatus.PENDING, createdAt = t0)
        val activeReminder = Reminder(id = "r1", title = "Pay Rent", triggerTime = t0 + 10.minutes, createdAt = t0)
        val dismissedReminder = Reminder(
            id = "r2",
            title = "Old",
            triggerTime = t0 + 5.minutes,
            ackState = AlarmAckState.DISMISSED,
            createdAt = t0
        )

        val entityConflicts = detector.detectConflicts(listOf(task), listOf(activeReminder, dismissedReminder))
        assertEquals(1, entityConflicts.size)
        assertEquals(15.minutes, entityConflicts.first().overlapDuration)
    }
}
