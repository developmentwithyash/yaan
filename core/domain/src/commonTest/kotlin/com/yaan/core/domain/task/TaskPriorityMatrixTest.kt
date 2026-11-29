package com.yaan.core.domain.task

import com.yaan.core.domain.model.Task
import com.yaan.core.domain.model.TaskPriority
import kotlinx.datetime.Instant
import kotlin.test.Test
import kotlin.test.assertEquals

class TaskPriorityMatrixTest {

    @Test
    fun testCategorizesTasksIntoFourEisenhowerQuadrants() {
        val nowMs = 1_700_000_000_000L
        val urgentDue = Instant.fromEpochMilliseconds(nowMs + 3_600_000L) // +1h (urgent)
        val laterDue = Instant.fromEpochMilliseconds(nowMs + 7L * 24L * 3_600_000L) // +7d (not urgent)

        val urgentImportant = Task(id = "1", title = "Hotfix prod", priority = TaskPriority.URGENT, dueAt = urgentDue)
        val importantScheduled = Task(id = "2", title = "Architecture roadmap", priority = TaskPriority.HIGH, dueAt = laterDue)
        val urgentLessImportant = Task(id = "3", title = "Submit expense slip", priority = TaskPriority.LOW, dueAt = urgentDue)
        val backlogNoise = Task(id = "4", title = "Organize old bookmarks", priority = TaskPriority.LOW, dueAt = null)

        assertEquals(EisenhowerQuadrant.DO_FIRST, TaskPriorityMatrix.classify(urgentImportant, nowMs))
        assertEquals(EisenhowerQuadrant.SCHEDULE, TaskPriorityMatrix.classify(importantScheduled, nowMs))
        assertEquals(EisenhowerQuadrant.DELEGATE, TaskPriorityMatrix.classify(urgentLessImportant, nowMs))
        assertEquals(EisenhowerQuadrant.DONT_DO, TaskPriorityMatrix.classify(backlogNoise, nowMs))

        val grouped = TaskPriorityMatrix.groupByQuadrant(
            listOf(urgentImportant, importantScheduled, urgentLessImportant, backlogNoise),
            nowMs
        )
        assertEquals(listOf("1"), grouped[EisenhowerQuadrant.DO_FIRST]?.map { it.id })
        assertEquals(listOf("2"), grouped[EisenhowerQuadrant.SCHEDULE]?.map { it.id })
        assertEquals(listOf("3"), grouped[EisenhowerQuadrant.DELEGATE]?.map { it.id })
        assertEquals(listOf("4"), grouped[EisenhowerQuadrant.DONT_DO]?.map { it.id })
    }
}
