package com.yaan.core.domain.time

import com.yaan.core.domain.model.Task
import com.yaan.core.domain.model.TaskPriority
import com.yaan.core.domain.model.TaskStatus
import kotlinx.datetime.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class TaskPriorityScorerTest {

    private val now = Instant.parse("2026-11-29T12:00:00Z")

    @Test
    fun completedAndArchivedTasksHaveZeroScore() {
        val completedTask = Task(
            id = "t1",
            title = "Completed Task",
            priority = TaskPriority.URGENT,
            status = TaskStatus.COMPLETED,
            dueAt = now
        )
        val archivedTask = Task(
            id = "t2",
            title = "Archived Task",
            priority = TaskPriority.HIGH,
            status = TaskStatus.ARCHIVED,
            dueAt = now
        )

        assertEquals(0.0, TaskPriorityScorer.calculateScore(completedTask, now))
        assertEquals(0.0, TaskPriorityScorer.calculateScore(archivedTask, now))
    }

    @Test
    fun basePriorityWeightsFollowStrictHierarchyWithoutDueDate() {
        val urgent = Task(id = "u", title = "Urgent", priority = TaskPriority.URGENT)
        val high = Task(id = "h", title = "High", priority = TaskPriority.HIGH)
        val medium = Task(id = "m", title = "Medium", priority = TaskPriority.MEDIUM)
        val low = Task(id = "l", title = "Low", priority = TaskPriority.LOW)

        val scoreUrgent = TaskPriorityScorer.calculateScore(urgent, now)
        val scoreHigh = TaskPriorityScorer.calculateScore(high, now)
        val scoreMed = TaskPriorityScorer.calculateScore(medium, now)
        val scoreLow = TaskPriorityScorer.calculateScore(low, now)

        assertTrue(scoreUrgent > scoreHigh, "Urgent must exceed High")
        assertTrue(scoreHigh > scoreMed, "High must exceed Medium")
        assertTrue(scoreMed > scoreLow, "Medium must exceed Low")
        assertTrue(scoreLow > 0.0, "Low must have positive base score")
    }

    @Test
    fun deadlineDecayIncreasesAsDueApproachesWithin24Hours() {
        val dueIn23h = Task(
            id = "d23",
            title = "Due in 23h",
            priority = TaskPriority.MEDIUM,
            dueAt = Instant.parse("2026-11-30T11:00:00Z")
        )
        val dueIn12h = Task(
            id = "d12",
            title = "Due in 12h",
            priority = TaskPriority.MEDIUM,
            dueAt = Instant.parse("2026-11-30T00:00:00Z")
        )
        val dueIn1h = Task(
            id = "d1",
            title = "Due in 1h",
            priority = TaskPriority.MEDIUM,
            dueAt = Instant.parse("2026-11-29T13:00:00Z")
        )
        val dueIn48h = Task(
            id = "d48",
            title = "Due in 48h",
            priority = TaskPriority.MEDIUM,
            dueAt = Instant.parse("2026-12-01T12:00:00Z")
        )

        val score48h = TaskPriorityScorer.calculateScore(dueIn48h, now)
        val score23h = TaskPriorityScorer.calculateScore(dueIn23h, now)
        val score12h = TaskPriorityScorer.calculateScore(dueIn12h, now)
        val score1h = TaskPriorityScorer.calculateScore(dueIn1h, now)

        // 48h should have no decay bonus (equals base medium score)
        assertEquals(TaskPriorityScorer.BASE_WEIGHT_MEDIUM, score48h)
        assertTrue(score23h > score48h, "Approaching 23h should have modest boost")
        assertTrue(score12h > score23h, "12h should have higher boost than 23h")
        assertTrue(score1h > score12h, "1h should have highest deadline decay boost")
    }

    @Test
    fun overdueTasksReceiveOverdueBoostExceedingStandardDecay() {
        val overdue1h = Task(
            id = "overdue",
            title = "Overdue Task",
            priority = TaskPriority.MEDIUM,
            dueAt = Instant.parse("2026-11-29T11:00:00Z")
        )
        val dueIn1m = Task(
            id = "dueNow",
            title = "Due in 1 min",
            priority = TaskPriority.MEDIUM,
            dueAt = Instant.parse("2026-11-29T12:01:00Z")
        )

        val overdueScore = TaskPriorityScorer.calculateScore(overdue1h, now)
        val dueNowScore = TaskPriorityScorer.calculateScore(dueIn1m, now)

        assertTrue(overdueScore > dueNowScore, "Overdue task must score higher than impending task")
        assertTrue(overdueScore >= TaskPriorityScorer.BASE_WEIGHT_MEDIUM + TaskPriorityScorer.OVERDUE_BOOST)
    }

    @Test
    fun sortTasksOrdersByCompositeScoreDeterministically() {
        val overdueLow = Task(
            id = "t_overdue_low",
            title = "Overdue Low Priority",
            priority = TaskPriority.LOW,
            dueAt = Instant.parse("2026-11-29T10:00:00Z")
        )
        val urgentFar = Task(
            id = "t_urgent_far",
            title = "Urgent Far Due Date",
            priority = TaskPriority.URGENT,
            dueAt = Instant.parse("2026-12-05T12:00:00Z")
        )
        val highDueSoon = Task(
            id = "t_high_soon",
            title = "High Due Soon",
            priority = TaskPriority.HIGH,
            dueAt = Instant.parse("2026-11-29T13:00:00Z")
        )
        val completedUrgent = Task(
            id = "t_completed",
            title = "Completed Urgent",
            priority = TaskPriority.URGENT,
            status = TaskStatus.COMPLETED,
            dueAt = Instant.parse("2026-11-29T10:00:00Z")
        )

        val unsorted = listOf(completedUrgent, overdueLow, urgentFar, highDueSoon)
        val sorted = TaskPriorityScorer.sortTasks(unsorted, now)

        // Completed task must be last
        assertEquals("t_completed", sorted.last().id)
        // Urgent base (1000) or Overdue Low (50+800 = 850) or High Soon (500 + 383 = 883)
        // Let's verify each element is ordered by calculateScore descending
        for (i in 0 until sorted.size - 1) {
            val s1 = TaskPriorityScorer.calculateScore(sorted[i], now)
            val s2 = TaskPriorityScorer.calculateScore(sorted[i + 1], now)
            assertTrue(s1 >= s2, "Items should be descending by score: $s1 vs $s2")
        }
    }
}
