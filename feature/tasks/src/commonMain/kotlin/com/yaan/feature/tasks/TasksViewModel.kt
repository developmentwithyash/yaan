package com.yaan.feature.tasks

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.yaan.core.common.datetime.nowInstant
import com.yaan.core.common.dispatcher.CoroutineDispatchers
import com.yaan.core.common.result.YaanResult
import com.yaan.core.domain.model.Task
import com.yaan.core.domain.usecase.ResolveTaskChecklistUseCase
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.datetime.Instant

class TasksViewModel(
    private val resolveTaskChecklistUseCase: ResolveTaskChecklistUseCase,
    private val dispatchers: CoroutineDispatchers,
    private val nowEpochMs: () -> Long = { nowInstant().toEpochMilliseconds() },
) : ViewModel() {

    private val _state = MutableStateFlow(TasksState(isLoading = true))
    val state = _state.asStateFlow()

    private val _overdueTasksCount = MutableStateFlow(0)
    val overdueTasksCount: StateFlow<Int> = _overdueTasksCount.asStateFlow()

    private val batchMutex = Mutex()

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
        val validIds = tasks.mapTo(hashSetOf()) { it.id }
        _overdueTasksCount.value = overdueCount
        _state.update { current ->
            current.copy(
                tasks = tasks,
                filteredTasks = filtered,
                filter = filter,
                overdueCount = overdueCount,
                isLoading = isLoading,
                selectedTaskIds = current.selectedTaskIds.intersect(validIds),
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
            is TasksIntent.ToggleSelection -> {
                _state.update { current ->
                    val updatedSelection = if (intent.id in current.selectedTaskIds) {
                        current.selectedTaskIds - intent.id
                    } else if (current.tasks.any { it.id == intent.id }) {
                        current.selectedTaskIds + intent.id
                    } else {
                        current.selectedTaskIds
                    }
                    current.copy(selectedTaskIds = updatedSelection)
                }
            }
            is TasksIntent.ClearSelection -> {
                _state.update { it.copy(selectedTaskIds = emptySet()) }
            }
            is TasksIntent.ExecuteBatchAction -> {
                executeBatchAction(intent.action)
            }
            is TasksIntent.DismissBatchReport -> {
                _state.update { it.copy(lastBatchReport = null, errorMessage = null) }
            }
        }
    }

    private fun executeBatchAction(action: BatchTaskAction) {
        val snapshotIds = _state.value.selectedTaskIds
        if (snapshotIds.isEmpty() || _state.value.isBatchExecuting) return

        _state.update {
            it.copy(
                isBatchExecuting = true,
                lastBatchReport = null,
                errorMessage = null,
            )
        }

        viewModelScope.launch(dispatchers.main) {
            batchMutex.withLock {
                val succeededIds = linkedSetOf<String>()
                val failedErrors = linkedMapOf<String, String>()
                val completedAt = Instant.fromEpochMilliseconds(nowEpochMs())

                for (taskId in snapshotIds) {
                    try {
                        val result = when (action) {
                            is BatchTaskAction.Complete ->
                                resolveTaskChecklistUseCase.completeTask(taskId, completedAt)
                            is BatchTaskAction.Archive ->
                                resolveTaskChecklistUseCase.archiveTask(taskId)
                            is BatchTaskAction.Reschedule ->
                                resolveTaskChecklistUseCase.rescheduleTask(taskId, action.newDueAt)
                        }
                        when (result) {
                            is YaanResult.Success -> succeededIds.add(taskId)
                            is YaanResult.Failure -> failedErrors[taskId] =
                                result.error.message.ifBlank { "Batch action failed for $taskId" }
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (t: Throwable) {
                        failedErrors[taskId] = t.message?.ifBlank { null } ?: "Batch action failed for $taskId"
                    }
                }

                val report = BatchActionReport(
                    action = action,
                    succeededIds = succeededIds.toSet(),
                    failedErrors = failedErrors.toMap(),
                )
                val summaryError = if (failedErrors.isEmpty()) {
                    null
                } else {
                    "Batch action partially failed: ${succeededIds.size}/${snapshotIds.size} succeeded, ${failedErrors.size} failed."
                }

                _state.update { current ->
                    val remainingSelection = if (failedErrors.isEmpty()) {
                        emptySet()
                    } else {
                        val validIds = current.tasks.mapTo(hashSetOf()) { it.id }
                        failedErrors.keys.intersect(validIds)
                    }
                    current.copy(
                        isBatchExecuting = false,
                        selectedTaskIds = remainingSelection,
                        lastBatchReport = report,
                        errorMessage = summaryError,
                    )
                }
            }
        }
    }
}
