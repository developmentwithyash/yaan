package com.yaan.core.domain.task

import com.yaan.core.domain.model.Task
import com.yaan.core.domain.model.TaskPriority
import com.yaan.core.domain.model.TaskStatus

/**
 * Canonical Eisenhower Matrix quadrants ordered from highest execution priority ([DO_FIRST])
 * to lowest ([ELIMINATE]).
 */
enum class MatrixQuadrant(
    val label: String,
    val rank: Int,
) {
    DO_FIRST(label = "Do First", rank = 1),
    SCHEDULE(label = "Schedule", rank = 2),
    DELEGATE(label = "Delegate", rank = 3),
    ELIMINATE(label = "Eliminate", rank = 4),
}

/**
 * Result of evaluating a [Task] against the Eisenhower urgency/importance matrix.
 */
data class EvaluatedTaskPriority(
    val task: Task,
    val quadrant: MatrixQuadrant,
    val isUrgent: Boolean,
    val isImportant: Boolean,
)

/**
 * Pure domain Eisenhower Matrix evaluator classifying and ranking tasks by urgency and importance flags (#165).
 */
object PriorityMatrixEvaluator {

    const val DEFAULT_URGENCY_WINDOW_MS: Long = TaskPriorityMatrix.DEFAULT_URGENCY_WINDOW_MS

    /**
     * Maps explicit [isUrgent] and [isImportant] flags to the corresponding [MatrixQuadrant].
     */
    fun evaluate(isUrgent: Boolean, isImportant: Boolean): MatrixQuadrant = when {
        isUrgent && isImportant -> MatrixQuadrant.DO_FIRST
        !isUrgent && isImportant -> MatrixQuadrant.SCHEDULE
        isUrgent && !isImportant -> MatrixQuadrant.DELEGATE
        else -> MatrixQuadrant.ELIMINATE
    }

    /**
     * Evaluates a [Task] using its due timestamp against [referenceEpochMs] + [urgencyWindowMs]
     * and its [Task.priority], with optional boolean overrides.
     */
    fun evaluateTask(
        task: Task,
        referenceEpochMs: Long,
        urgencyWindowMs: Long = DEFAULT_URGENCY_WINDOW_MS,
        isUrgentOverride: Boolean? = null,
        isImportantOverride: Boolean? = null,
    ): EvaluatedTaskPriority {
        require(urgencyWindowMs >= 0L) { "urgencyWindowMs must be non-negative, was $urgencyWindowMs" }

        val isTerminal = task.status == TaskStatus.COMPLETED || task.status == TaskStatus.ARCHIVED
        val dueMs = task.dueAt?.toEpochMilliseconds()
        val computedUrgent = !isTerminal && dueMs != null && (dueMs - referenceEpochMs) <= urgencyWindowMs
        val computedImportant = task.priority == TaskPriority.HIGH || task.priority == TaskPriority.URGENT

        val isUrgent = isUrgentOverride ?: computedUrgent
        val isImportant = isImportantOverride ?: computedImportant
        val quadrant = evaluate(isUrgent = isUrgent, isImportant = isImportant)

        return EvaluatedTaskPriority(
            task = task,
            quadrant = quadrant,
            isUrgent = isUrgent,
            isImportant = isImportant,
        )
    }

    /**
     * Ranks [tasks] by quadrant rank ascending, then [TaskPriority] severity descending,
     * then earliest due timestamp, and finally [Task.id] for deterministic tie-breaking.
     */
    fun rankTasks(
        tasks: List<Task>,
        referenceEpochMs: Long,
        urgencyWindowMs: Long = DEFAULT_URGENCY_WINDOW_MS,
    ): List<EvaluatedTaskPriority> {
        return tasks
            .map { evaluateTask(it, referenceEpochMs = referenceEpochMs, urgencyWindowMs = urgencyWindowMs) }
            .sortedWith(
                compareBy<EvaluatedTaskPriority>(
                    { it.quadrant.rank },
                    { -priorityWeight(it.task.priority) },
                    { it.task.dueAt?.toEpochMilliseconds() ?: Long.MAX_VALUE },
                    { it.task.id },
                )
            )
    }

    /**
     * Groups [tasks] into all four [MatrixQuadrant] buckets preserving deterministic rank order.
     */
    fun groupByQuadrant(
        tasks: List<Task>,
        referenceEpochMs: Long,
        urgencyWindowMs: Long = DEFAULT_URGENCY_WINDOW_MS,
    ): Map<MatrixQuadrant, List<Task>> {
        val rankedByQuadrant = rankTasks(tasks, referenceEpochMs = referenceEpochMs, urgencyWindowMs = urgencyWindowMs)
            .groupBy { it.quadrant }
        return MatrixQuadrant.entries.associateWith { quadrant ->
            rankedByQuadrant[quadrant]?.map { it.task } ?: emptyList()
        }
    }

    private fun priorityWeight(priority: TaskPriority): Int = when (priority) {
        TaskPriority.URGENT -> 4
        TaskPriority.HIGH -> 3
        TaskPriority.MEDIUM -> 2
        TaskPriority.LOW -> 1
    }
}
