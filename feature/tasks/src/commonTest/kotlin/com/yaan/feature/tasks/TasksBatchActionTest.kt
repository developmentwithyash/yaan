package com.yaan.feature.tasks

import com.yaan.core.common.dispatcher.TestCoroutineDispatchers
import com.yaan.core.common.result.YaanError
import com.yaan.core.common.result.YaanResult
import com.yaan.core.domain.model.Task
import com.yaan.core.domain.model.TaskStatus
import com.yaan.core.domain.repository.TaskRepository
import com.yaan.core.domain.usecase.ResolveTaskChecklistUseCase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.datetime.Instant
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

private class BatchFakeTaskRepository(initialTasks: List<Task>) : TaskRepository {
    val tasksFlow = MutableStateFlow(initialTasks)
    val failingUpsertIds = mutableSetOf<String>()

    override fun observeTasks(): Flow<List<Task>> = tasksFlow.asStateFlow()

    override suspend fun getTasks(): YaanResult<List<Task>> = YaanResult.Success(tasksFlow.value)

    override suspend fun getTaskById(id: String): YaanResult<Task?> =
        YaanResult.Success(tasksFlow.value.find { it.id == id })

    override suspend fun upsertTask(task: Task): YaanResult<Unit> {
        if (task.id in failingUpsertIds) {
            return YaanResult.Failure(YaanError.StorageError("Disk write failed for ${task.id}"))
        }
        val mutable = tasksFlow.value.toMutableList()
        val index = mutable.indexOfFirst { it.id == task.id }
        if (index >= 0) mutable[index] = task else mutable.add(task)
        tasksFlow.value = mutable
        return YaanResult.Success(Unit)
    }

    override suspend fun toggleTaskCompleted(id: String): YaanResult<Task> {
        val existing = tasksFlow.value.find { it.id == id }
            ?: return YaanResult.Failure(YaanError.NotFoundError("Missing $id"))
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

@OptIn(ExperimentalCoroutinesApi::class)
class TasksBatchActionTest {

    private val testDispatcher = StandardTestDispatcher()

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `ToggleSelection and ClearSelection manage selectedTaskIds accurately`() = runTest(testDispatcher) {
        val t1 = Task(id = "t1", title = "Review PR")
        val t2 = Task(id = "t2", title = "Write tests")
        val repository = BatchFakeTaskRepository(listOf(t1, t2))
        val viewModel = TasksViewModel(
            resolveTaskChecklistUseCase = ResolveTaskChecklistUseCase(repository),
            dispatchers = TestCoroutineDispatchers(testDispatcher),
        )
        advanceUntilIdle()

        viewModel.onIntent(TasksIntent.ToggleSelection("t1"))
        viewModel.onIntent(TasksIntent.ToggleSelection("t2"))
        assertEquals(setOf("t1", "t2"), viewModel.state.value.selectedTaskIds)

        // Toggle off t1
        viewModel.onIntent(TasksIntent.ToggleSelection("t1"))
        assertEquals(setOf("t2"), viewModel.state.value.selectedTaskIds)

        // Clear selection
        viewModel.onIntent(TasksIntent.ClearSelection)
        assertTrue(viewModel.state.value.selectedTaskIds.isEmpty())
    }

    @Test
    fun `ExecuteBatchAction Complete updates all selected tasks and clears selection`() = runTest(testDispatcher) {
        val fixedNowMs = 1_800_000_000_000L
        val t1 = Task(id = "t1", title = "Task 1", status = TaskStatus.PENDING)
        val t2 = Task(id = "t2", title = "Task 2", status = TaskStatus.IN_PROGRESS)
        val t3 = Task(id = "t3", title = "Unselected", status = TaskStatus.PENDING)
        val repository = BatchFakeTaskRepository(listOf(t1, t2, t3))
        val viewModel = TasksViewModel(
            resolveTaskChecklistUseCase = ResolveTaskChecklistUseCase(repository),
            dispatchers = TestCoroutineDispatchers(testDispatcher),
            nowEpochMs = { fixedNowMs },
        )
        advanceUntilIdle()

        viewModel.onIntent(TasksIntent.ToggleSelection("t1"))
        viewModel.onIntent(TasksIntent.ToggleSelection("t2"))
        viewModel.onIntent(TasksIntent.ExecuteBatchAction(BatchTaskAction.Complete))
        advanceUntilIdle()

        val state = viewModel.state.value
        assertTrue(state.selectedTaskIds.isEmpty())
        assertFalse(state.isBatchExecuting)
        assertNull(state.errorMessage)

        val report = state.lastBatchReport
        assertNotNull(report)
        assertEquals(setOf("t1", "t2"), report.succeededIds)
        assertTrue(report.failedErrors.isEmpty())

        val tasksById = repository.tasksFlow.value.associateBy { it.id }
        assertEquals(TaskStatus.COMPLETED, tasksById["t1"]?.status)
        assertEquals(Instant.fromEpochMilliseconds(fixedNowMs), tasksById["t1"]?.completedAt)
        assertEquals(TaskStatus.COMPLETED, tasksById["t2"]?.status)
        assertEquals(TaskStatus.PENDING, tasksById["t3"]?.status)
    }

    @Test
    fun `ExecuteBatchAction Archive and Reschedule update tasks cleanly`() = runTest(testDispatcher) {
        val newDue = Instant.fromEpochMilliseconds(1_900_000_000_000L)
        val t1 = Task(id = "t1", title = "Task 1", status = TaskStatus.PENDING)
        val t2 = Task(id = "t2", title = "Task 2", status = TaskStatus.PENDING)
        val repository = BatchFakeTaskRepository(listOf(t1, t2))
        val viewModel = TasksViewModel(
            resolveTaskChecklistUseCase = ResolveTaskChecklistUseCase(repository),
            dispatchers = TestCoroutineDispatchers(testDispatcher),
        )
        advanceUntilIdle()

        viewModel.onIntent(TasksIntent.ToggleSelection("t1"))
        viewModel.onIntent(TasksIntent.ToggleSelection("t2"))
        viewModel.onIntent(TasksIntent.ExecuteBatchAction(BatchTaskAction.Reschedule(newDue)))
        advanceUntilIdle()

        assertTrue(viewModel.state.value.selectedTaskIds.isEmpty())
        assertEquals(newDue, repository.tasksFlow.value.first { it.id == "t1" }.dueAt)
        assertEquals(newDue, repository.tasksFlow.value.first { it.id == "t2" }.dueAt)

        viewModel.onIntent(TasksIntent.ToggleSelection("t1"))
        viewModel.onIntent(TasksIntent.ExecuteBatchAction(BatchTaskAction.Archive))
        advanceUntilIdle()

        assertTrue(viewModel.state.value.selectedTaskIds.isEmpty())
        assertEquals(TaskStatus.ARCHIVED, repository.tasksFlow.value.first { it.id == "t1" }.status)
        assertEquals(TaskStatus.PENDING, repository.tasksFlow.value.first { it.id == "t2" }.status)
    }

    @Test
    fun `partial batch failure reports failed items and keeps only failed IDs selected`() = runTest(testDispatcher) {
        val t1 = Task(id = "t1", title = "Succeeds", status = TaskStatus.PENDING)
        val t2 = Task(id = "t2", title = "Fails", status = TaskStatus.PENDING)
        val repository = BatchFakeTaskRepository(listOf(t1, t2))
        repository.failingUpsertIds.add("t2")

        val viewModel = TasksViewModel(
            resolveTaskChecklistUseCase = ResolveTaskChecklistUseCase(repository),
            dispatchers = TestCoroutineDispatchers(testDispatcher),
        )
        advanceUntilIdle()

        viewModel.onIntent(TasksIntent.ToggleSelection("t1"))
        viewModel.onIntent(TasksIntent.ToggleSelection("t2"))
        viewModel.onIntent(TasksIntent.ExecuteBatchAction(BatchTaskAction.Complete))
        advanceUntilIdle()

        val state = viewModel.state.value
        assertFalse(state.isBatchExecuting)
        assertEquals(setOf("t2"), state.selectedTaskIds)
        assertNotNull(state.errorMessage)

        val report = state.lastBatchReport
        assertNotNull(report)
        assertTrue(report.hasFailures)
        assertEquals(setOf("t1"), report.succeededIds)
        assertEquals("Disk write failed for t2", report.failedErrors["t2"])
        assertEquals(TaskStatus.COMPLETED, repository.tasksFlow.value.first { it.id == "t1" }.status)
        assertEquals(TaskStatus.PENDING, repository.tasksFlow.value.first { it.id == "t2" }.status)

        viewModel.onIntent(TasksIntent.DismissBatchReport)
        assertNull(viewModel.state.value.lastBatchReport)
        assertNull(viewModel.state.value.errorMessage)
    }
}
