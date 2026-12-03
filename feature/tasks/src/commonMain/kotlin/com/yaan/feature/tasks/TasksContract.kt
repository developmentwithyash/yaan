package com.yaan.feature.tasks

import com.yaan.core.domain.model.Task
import kotlinx.datetime.Instant

enum class TaskFilter {
    ALL,
    OVERDUE
}

sealed interface BatchTaskAction {
    data object Complete : BatchTaskAction
    data object Archive : BatchTaskAction
    data class Reschedule(val newDueAt: Instant) : BatchTaskAction
}

data class BatchActionReport(
    val action: BatchTaskAction,
    val succeededIds: Set<String>,
    val failedErrors: Map<String, String>,
) {
    val hasFailures: Boolean
        get() = failedErrors.isNotEmpty()

    val totalAttempted: Int
        get() = succeededIds.size + failedErrors.size
}

data class TasksState(
    val tasks: List<Task> = emptyList(),
    val filteredTasks: List<Task> = emptyList(),
    val filter: TaskFilter = TaskFilter.ALL,
    val overdueCount: Int = 0,
    val isLoading: Boolean = false,
    val selectedTaskIds: Set<String> = emptySet(),
    val isBatchExecuting: Boolean = false,
    val lastBatchReport: BatchActionReport? = null,
    val lastRolloverResult: RolloverResult? = null,
    val errorMessage: String? = null,
)

sealed interface TasksIntent {
    data class ToggleTaskCompleted(val id: String) : TasksIntent
    data class DeleteTask(val id: String) : TasksIntent
    data class SelectFilter(val filter: TaskFilter) : TasksIntent
    data object RefreshOverdueStatus : TasksIntent
    data class ToggleSelection(val id: String) : TasksIntent
    data object ClearSelection : TasksIntent
    data class ExecuteBatchAction(val action: BatchTaskAction) : TasksIntent
    data object DismissBatchReport : TasksIntent
    data object RollOverRecurringTasks : TasksIntent
}
