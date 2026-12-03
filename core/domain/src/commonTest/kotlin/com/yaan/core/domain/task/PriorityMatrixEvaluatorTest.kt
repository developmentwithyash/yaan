package com.yaan.core.domain.task

import com.yaan.core.domain.model.Task
import com.yaan.core.domain.model.TaskPriority
import com.yaan.core.domain.model.TaskStatus
import kotlinx.datetime.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class PriorityMatrixEvaluatorTest {

    @Test
    fun `evaluate maps urgency and importance boolean flags to all four quadrants`() {
        assertEquals(
            MatrixQuadrant.DO_FIRST,
            PriorityMatrixEvaluator.evaluate(isUrgent = true, isImportant = true)
        )
        assertEquals(
            MatrixQuadrant.SCHEDULE,
            PriorityMatrixEvaluator.evaluate(isUrgent = false, isImportant = true)
        )
        assertEquals(
            MatrixQuadrant.DELEGATE,
            PriorityMatrixEvaluator.evaluate(isUrgent = true, isImportant = false)
        )
        assertEquals(
            MatrixQuadrant.ELIMINATE,
            PriorityMatrixEvaluator.evaluate(isUrgent = false, isImportant = false)
        )
    }

    @Test
    fun `quadrants expose human-readable labels and strict priority ranks`() {
        assertEquals("Do First", MatrixQuadrant.DO_FIRST.label)
        assertEquals("Schedule", MatrixQuadrant.SCHEDULE.label)
        assertEquals("Delegate", MatrixQuadrant.DELEGATE.label)
        assertEquals("Eliminate", MatrixQuadrant.ELIMINATE.label)

        assertTrue(MatrixQuadrant.DO_FIRST.rank < MatrixQuadrant.SCHEDULE.rank)
        assertTrue(MatrixQuadrant.SCHEDULE.rank < MatrixQuadrant.DELEGATE.rank)
        assertTrue(MatrixQuadrant.DELEGATE.rank < MatrixQuadrant.ELIMINATE.rank)
    }

    @Test
    fun `evaluateTask classifies Task using urgency window and priority importance flags`() {
        val nowMs = 1_700_000_000_000L
        val urgentDue = Instant.fromEpochMilliseconds(nowMs + 2 * 60 * 60 * 1000L) // +2h
        val futureDue = Instant.fromEpochMilliseconds(nowMs + 5 * 24 * 60 * 60 * 1000L) // +5d

        val doFirst = Task(id = "t1", title = "Incident fix", priority = TaskPriority.URGENT, dueAt = urgentDue)
        val schedule = Task(id = "t2", title = "Roadmap RFC", priority = TaskPriority.HIGH, dueAt = futureDue)
        val delegate = Task(id = "t3", title = "Routine form", priority = TaskPriority.MEDIUM, dueAt = urgentDue)
        val eliminate = Task(id = "t4", title = "Someday cleanup", priority = TaskPriority.LOW, dueAt = null)

        val eval1 = PriorityMatrixEvaluator.evaluateTask(doFirst, referenceEpochMs = nowMs)
        assertEquals(MatrixQuadrant.DO_FIRST, eval1.quadrant)
        assertTrue(eval1.isUrgent)
        assertTrue(eval1.isImportant)

        val eval2 = PriorityMatrixEvaluator.evaluateTask(schedule, referenceEpochMs = nowMs)
        assertEquals(MatrixQuadrant.SCHEDULE, eval2.quadrant)

        val eval3 = PriorityMatrixEvaluator.evaluateTask(delegate, referenceEpochMs = nowMs)
        assertEquals(MatrixQuadrant.DELEGATE, eval3.quadrant)

        val eval4 = PriorityMatrixEvaluator.evaluateTask(eliminate, referenceEpochMs = nowMs)
        assertEquals(MatrixQuadrant.ELIMINATE, eval4.quadrant)
    }

    @Test
    fun `evaluateTask honors explicit boolean overrides and completed tasks are never urgent`() {
        val nowMs = 1_700_000_000_000L
        val urgentDue = Instant.fromEpochMilliseconds(nowMs + 60_000L)

        val completedUrgent = Task(
            id = "t_done",
            title = "Done",
            priority = TaskPriority.URGENT,
            status = TaskStatus.COMPLETED,
            dueAt = urgentDue
        )
        val evalDone = PriorityMatrixEvaluator.evaluateTask(completedUrgent, referenceEpochMs = nowMs)
        assertEquals(MatrixQuadrant.SCHEDULE, evalDone.quadrant)

        val lowWithOverride = Task(id = "t_override", title = "VIP request", priority = TaskPriority.LOW, dueAt = null)
        val evalOverride = PriorityMatrixEvaluator.evaluateTask(
            task = lowWithOverride,
            referenceEpochMs = nowMs,
            isUrgentOverride = true,
            isImportantOverride = true
        )
        assertEquals(MatrixQuadrant.DO_FIRST, evalOverride.quadrant)
    }

    @Test
    fun `rankTasks orders tasks by quadrant rank then priority severity then dueAt then id`() {
        val nowMs = 1_700_000_000_000L
        val soonDue = Instant.fromEpochMilliseconds(nowMs + 1_800_000L)
        val laterUrgentDue = Instant.fromEpochMilliseconds(nowMs + 7_200_000L)
        val farDue = Instant.fromEpochMilliseconds(nowMs + 10 * 24 * 3_600_000L)

        val eliminate = Task(id = "t_elim", title = "Eliminate", priority = TaskPriority.LOW, dueAt = null)
        val delegate = Task(id = "t_del", title = "Delegate", priority = TaskPriority.MEDIUM, dueAt = soonDue)
        val schedule = Task(id = "t_sched", title = "Schedule", priority = TaskPriority.HIGH, dueAt = farDue)
        val doFirstHighLate = Task(id = "t_df_b", title = "Do First High", priority = TaskPriority.HIGH, dueAt = soonDue)
        val doFirstUrgent = Task(id = "t_df_a", title = "Do First Urgent", priority = TaskPriority.URGENT, dueAt = laterUrgentDue)

        val ranked = PriorityMatrixEvaluator.rankTasks(
            tasks = listOf(eliminate, delegate, schedule, doFirstHighLate, doFirstUrgent),
            referenceEpochMs = nowMs
        )

        assertEquals(
            listOf("t_df_a", "t_df_b", "t_sched", "t_del", "t_elim"),
            ranked.map { it.task.id }
        )

        val grouped = PriorityMatrixEvaluator.groupByQuadrant(
            tasks = listOf(eliminate, delegate, schedule, doFirstHighLate, doFirstUrgent),
            referenceEpochMs = nowMs
        )
        assertEquals(listOf("t_df_a", "t_df_b"), grouped[MatrixQuadrant.DO_FIRST]?.map { it.id })
        assertEquals(listOf("t_sched"), grouped[MatrixQuadrant.SCHEDULE]?.map { it.id })
        assertEquals(listOf("t_del"), grouped[MatrixQuadrant.DELEGATE]?.map { it.id })
        assertEquals(listOf("t_elim"), grouped[MatrixQuadrant.ELIMINATE]?.map { it.id })
    }

    @Test
    fun `rejects negative urgencyWindowMs`() {
        val task = Task(id = "t1", title = "Test")
        assertFailsWith<IllegalArgumentException> {
            PriorityMatrixEvaluator.evaluateTask(task, referenceEpochMs = 0L, urgencyWindowMs = -1L)
        }
    }
}
