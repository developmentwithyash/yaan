package com.yaan.feature.tasks

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.yaan.core.common.datetime.nowInstant
import com.yaan.core.common.dispatcher.CoroutineDispatchers
import com.yaan.core.domain.model.Task
import com.yaan.core.domain.usecase.ResolveTaskChecklistUseCase
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class TasksViewModel(
    private val resolveTaskChecklistUseCase: ResolveTaskChecklistUseCase,
    private val dispatchers: CoroutineDispatchers,
    private val nowEpochMs: () -> Long = { nowInstant().toEpochMilliseconds() },
) : ViewModel() {

    private val _state = MutableStateFlow(TasksState(isLoading = true))
    val state = _state.asStateFlow()

    private val _overdueTasksCount = MutableStateFlow(0)
    val overdueTasksCount: StateFlow<Int> = _overdueTasksCount.asStateFlow()

    init {
        observeTasks()
    }

    private fun observeTasks() {
        viewModelScope.launch(dispatchers.main) {
            resolveTaskChecklistUseCase.observeTasks().collect { list ->
                applyStateUpdate(tasks = list, filter = _state.value.filter, isLoading = false)
            }
        }
    }

    private fun applyStateUpdate(
        tasks: List<Task>,
        filter: TaskFilter,
        isLoading: Boolean,
    ) {
        val currentMs = nowEpochMs()
        val overdueCount = tasks.count { it.isOverdue(currentMs) }
        val filtered = when (filter) {
            TaskFilter.ALL -> tasks
            TaskFilter.OVERDUE -> tasks.filter { it.isOverdue(currentMs) }
        }
        _overdueTasksCount.value = overdueCount
        _state.update {
            it.copy(
                tasks = tasks,
                filteredTasks = filtered,
                filter = filter,
                overdueCount = overdueCount,
                isLoading = isLoading,
            )
        }
    }

    fun onIntent(intent: TasksIntent) {
        when (intent) {
            is TasksIntent.ToggleTaskCompleted -> {
                viewModelScope.launch(dispatchers.main) {
                    resolveTaskChecklistUseCase.toggleCompleted(intent.id)
                }
            }
            is TasksIntent.DeleteTask -> {
                viewModelScope.launch(dispatchers.main) {
                    resolveTaskChecklistUseCase.deleteTask(intent.id)
                }
            }
            is TasksIntent.SelectFilter -> {
                val current = _state.value
                applyStateUpdate(tasks = current.tasks, filter = intent.filter, isLoading = current.isLoading)
            }
            is TasksIntent.RefreshOverdueStatus -> {
                val current = _state.value
                applyStateUpdate(tasks = current.tasks, filter = current.filter, isLoading = current.isLoading)
            }
        }
    }
}
