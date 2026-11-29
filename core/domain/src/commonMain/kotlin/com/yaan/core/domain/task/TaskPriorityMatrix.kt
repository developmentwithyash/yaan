package com.yaan.core.domain.task

import com.yaan.core.domain.model.Task
import com.yaan.core.domain.model.TaskPriority

enum class EisenhowerQuadrant {
    DO_FIRST,
    SCHEDULE,
    DELEGATE,
    DONT_DO,
}

/**
 * Pure domain Eisenhower Matrix classifier categorizing tasks by urgency and importance (Issue #126).
 */
object TaskPriorityMatrix {

    const val DEFAULT_URGENCY_WINDOW_MS: Long = 48L * 60L * 60L * 1000L

    fun classify(
        task: Task,
        referenceEpochMs: Long,
        urgencyWindowMs: Long = DEFAULT_URGENCY_WINDOW_MS,
        isHighPriorityOverride: Boolean? = null,
    ): EisenhowerQuadrant {
        val isImportant = isHighPriorityOverride
            ?: (task.priority == TaskPriority.HIGH || task.priority == TaskPriority.URGENT)
        val dueMs = task.dueAt?.toEpochMilliseconds()
        val isUrgent = dueMs != null && (dueMs - referenceEpochMs) <= urgencyWindowMs

        return when {
            isUrgent && isImportant -> EisenhowerQuadrant.DO_FIRST
            !isUrgent && isImportant -> EisenhowerQuadrant.SCHEDULE
            isUrgent && !isImportant -> EisenhowerQuadrant.DELEGATE
            else -> EisenhowerQuadrant.DONT_DO
        }
    }

    fun groupByQuadrant(
        tasks: List<Task>,
        referenceEpochMs: Long,
        urgencyWindowMs: Long = DEFAULT_URGENCY_WINDOW_MS,
    ): Map<EisenhowerQuadrant, List<Task>> {
        val grouped = tasks.groupBy { classify(it, referenceEpochMs, urgencyWindowMs) }
        return EisenhowerQuadrant.entries.associateWith { grouped[it] ?: emptyList() }
    }
}
