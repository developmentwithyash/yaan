package com.yaan.core.domain.time

import com.yaan.core.domain.model.Task
import com.yaan.core.domain.model.TaskPriority
import com.yaan.core.domain.model.TaskStatus
import kotlinx.datetime.Instant

/**
 * Evaluates dynamic composite priority scores for tasks combining static priority weights
 * with linear deadline decay curves for tasks approaching due dates within 24 hours.
 */
object TaskPriorityScorer {

    const val BASE_WEIGHT_URGENT: Double = 1000.0
    const val BASE_WEIGHT_HIGH: Double = 500.0
    const val BASE_WEIGHT_MEDIUM: Double = 200.0
    const val BASE_WEIGHT_LOW: Double = 50.0

    const val MAX_DEADLINE_BOOST: Double = 400.0
    const val OVERDUE_BOOST: Double = 800.0
    const val DECAY_WINDOW_HOURS: Double = 24.0

    /**
     * Calculates the composite priority score for [task] relative to [now].
     * Completed or archived tasks receive 0.0.
     */
    fun calculateScore(task: Task, now: Instant): Double {
        if (task.status == TaskStatus.COMPLETED || task.status == TaskStatus.ARCHIVED) {
            return 0.0
        }

        val baseScore = when (task.priority) {
            TaskPriority.URGENT -> BASE_WEIGHT_URGENT
            TaskPriority.HIGH -> BASE_WEIGHT_HIGH
            TaskPriority.MEDIUM -> BASE_WEIGHT_MEDIUM
            TaskPriority.LOW -> BASE_WEIGHT_LOW
        }

        val deadlineBonus = calculateDeadlineDecayBonus(task.dueAt, now)
        return baseScore + deadlineBonus
    }

    /**
     * Computes linear deadline decay bonus:
     * - Null due date: 0.0
     * - Overdue: OVERDUE_BOOST + up to 200.0 points for overdue duration
     * - Due within 24h: Linear ramp from 0.0 (at 24h) to MAX_DEADLINE_BOOST (at 0h)
     * - Due in >24h: 0.0
     */
    fun calculateDeadlineDecayBonus(dueAt: Instant?, now: Instant): Double {
        if (dueAt == null) return 0.0

        val remainingMillis = dueAt.toEpochMilliseconds() - now.toEpochMilliseconds()
        val remainingHours = remainingMillis.toDouble() / (1000.0 * 60.0 * 60.0)

        return when {
            remainingHours <= 0.0 -> {
                val hoursOverdue = -remainingHours
                OVERDUE_BOOST + minOf(200.0, hoursOverdue * 10.0)
            }
            remainingHours <= DECAY_WINDOW_HOURS -> {
                val fractionApproaching = 1.0 - (remainingHours / DECAY_WINDOW_HOURS)
                MAX_DEADLINE_BOOST * fractionApproaching
            }
            else -> 0.0
        }
    }

    /**
     * Sorts tasks deterministically:
     * 1. Priority score descending (highest priority first)
     * 2. Due date ascending (earliest due first)
     * 3. CreatedAt descending
     * 4. Id ascending
     */
    fun sortTasks(tasks: List<Task>, now: Instant): List<Task> {
        return tasks.sortedWith(
            compareByDescending<Task> { calculateScore(it, now) }
                .thenBy { it.dueAt ?: Instant.DISTANT_FUTURE }
                .thenByDescending { it.createdAt }
                .thenBy { it.id }
        )
    }
}
