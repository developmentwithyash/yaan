package com.yaan.feature.tasks

import com.yaan.core.common.dispatcher.TestCoroutineDispatchers
import com.yaan.core.common.result.YaanResult
import com.yaan.core.domain.model.Task
import com.yaan.core.domain.model.TaskStatus
import com.yaan.core.domain.repository.TaskRepository
import com.yaan.core.domain.usecase.ResolveTaskChecklistUseCase
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.Instant
import kotlin.test.Test
import kotlin.test.assertEquals

private class OverdueStubTaskRepository(initial: List<Task>) : TaskRepository {
    val tasksFlow = MutableStateFlow(initial)

    override fun observeTasks(): Flow<List<Task>> = tasksFlow.asStateFlow()
    override suspend fun getTasks(): YaanResult<List<Task>> = YaanResult.Success(tasksFlow.value)
    override suspend fun getTaskById(id: String): YaanResult<Task?> =
        YaanResult.Success(tasksFlow.value.find { it.id == id })

    override suspend fun upsertTask(task: Task): YaanResult<Unit> {
        tasksFlow.value = tasksFlow.value.filterNot { it.id == task.id } + task
        return YaanResult.Success(Unit)
    }

    override suspend fun toggleTaskCompleted(id: String): YaanResult<Task> {
        val existing = tasksFlow.value.first { it.id == id }
        val updated = existing.copy(
            status = if (existing.status == TaskStatus.COMPLETED) TaskStatus.PENDING else TaskStatus.COMPLETED
        )
        upsertTask(updated)
        return YaanResult.Success(updated)
    }

    override suspend fun deleteTask(id: String): YaanResult<Unit> {
        tasksFlow.value = tasksFlow.value.filterNot { it.id == id }
        return YaanResult.Success(Unit)
    }
}

class TasksOverdueFilterTest {

    @Test
    fun `overdueTasksCount and OVERDUE filter update accurately as system time advances`() = runTest {
        var fakeClockMs = 1_000_000L
        val tasks = listOf(
            Task(id = "overdue-1", title = "Already overdue", status = TaskStatus.PENDING, dueAt = Instant.fromEpochMilliseconds(500_000L)),
            Task(id = "upcoming-2", title = "Due soon", status = TaskStatus.PENDING, dueAt = Instant.fromEpochMilliseconds(1_500_000L)),
            Task(id = "done-3", title = "Completed past due", status = TaskStatus.COMPLETED, dueAt = Instant.fromEpochMilliseconds(400_000L)),
            Task(id = "nodue-4", title = "No due time", status = TaskStatus.PENDING, dueAt = null),
        )
        val repository = OverdueStubTaskRepository(tasks)
        val viewModel = TasksViewModel(
            resolveTaskChecklistUseCase = ResolveTaskChecklistUseCase(repository),
            dispatchers = TestCoroutineDispatchers(),
            nowEpochMs = { fakeClockMs }
        )

        // At t = 1_000_000, only overdue-1 is overdue
        assertEquals(1, viewModel.overdueTasksCount.value)
        assertEquals(1, viewModel.state.value.overdueCount)
        assertEquals(4, viewModel.state.value.filteredTasks.size)

        // Switch filter to OVERDUE
        viewModel.onIntent(TasksIntent.SelectFilter(TaskFilter.OVERDUE))
        assertEquals(TaskFilter.OVERDUE, viewModel.state.value.filter)
        assertEquals(listOf("overdue-1"), viewModel.state.value.filteredTasks.map { it.id })

        // Advance time past upcoming-2's dueAt and refresh overdue evaluation
        fakeClockMs = 2_000_000L
        viewModel.onIntent(TasksIntent.RefreshOverdueStatus)

        assertEquals(2, viewModel.overdueTasksCount.value)
        assertEquals(2, viewModel.state.value.overdueCount)
        assertEquals(listOf("overdue-1", "upcoming-2"), viewModel.state.value.filteredTasks.map { it.id })

        // Switch back to ALL
        viewModel.onIntent(TasksIntent.SelectFilter(TaskFilter.ALL))
        assertEquals(4, viewModel.state.value.filteredTasks.size)
    }
}
