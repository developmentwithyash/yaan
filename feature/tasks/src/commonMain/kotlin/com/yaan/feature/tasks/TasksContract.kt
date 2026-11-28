package com.yaan.feature.tasks

import com.yaan.core.domain.model.Task

enum class TaskFilter {
    ALL,
    OVERDUE
}

data class TasksState(
    val tasks: List<Task> = emptyList(),
    val filteredTasks: List<Task> = emptyList(),
    val filter: TaskFilter = TaskFilter.ALL,
    val overdueCount: Int = 0,
    val isLoading: Boolean = false,
)

sealed interface TasksIntent {
    data class ToggleTaskCompleted(val id: String) : TasksIntent
    data class DeleteTask(val id: String) : TasksIntent
    data class SelectFilter(val filter: TaskFilter) : TasksIntent
    data object RefreshOverdueStatus : TasksIntent
}
