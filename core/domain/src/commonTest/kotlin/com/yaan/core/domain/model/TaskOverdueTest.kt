package com.yaan.core.domain.model

import kotlinx.datetime.Instant
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class TaskOverdueTest {

    @Test
    fun `task without due date is never overdue`() {
        val task = Task(id = "t1", title = "No due date", dueAt = null)
        assertFalse(task.isOverdue(currentEpochMs = 1_000_000L))
    }

    @Test
    fun `pending task becomes overdue only strictly after dueAt`() {
        val due = Instant.fromEpochMilliseconds(5_000L)
        val pendingTask = Task(id = "t2", title = "Submit report", status = TaskStatus.PENDING, dueAt = due)
        val inProgressTask = Task(id = "t3", title = "Active review", status = TaskStatus.IN_PROGRESS, dueAt = due)

        assertFalse(pendingTask.isOverdue(currentEpochMs = 4_999L))
        assertFalse(pendingTask.isOverdue(currentEpochMs = 5_000L))
        assertTrue(pendingTask.isOverdue(currentEpochMs = 5_001L))
        assertTrue(inProgressTask.isOverdue(currentEpochMs = 5_001L))
    }

    @Test
    fun `completed and archived tasks are never overdue even past dueAt`() {
        val due = Instant.fromEpochMilliseconds(5_000L)
        val completed = Task(id = "t4", title = "Done", status = TaskStatus.COMPLETED, dueAt = due)
        val archived = Task(id = "t5", title = "Archived", status = TaskStatus.ARCHIVED, dueAt = due)

        assertFalse(completed.isOverdue(currentEpochMs = 10_000L))
        assertFalse(archived.isOverdue(currentEpochMs = 10_000L))
    }
}
