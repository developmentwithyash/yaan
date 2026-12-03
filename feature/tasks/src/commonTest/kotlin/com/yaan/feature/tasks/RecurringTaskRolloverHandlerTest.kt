package com.yaan.feature.tasks

import com.yaan.core.common.datetime.YaanClock
import com.yaan.core.common.dispatcher.TestCoroutineDispatchers
import com.yaan.core.common.result.YaanError
import com.yaan.core.common.result.YaanResult
import com.yaan.core.domain.model.AutoReschedulePolicy
import com.yaan.core.domain.model.Task
import com.yaan.core.domain.model.TaskStatus
import com.yaan.core.domain.repository.TaskRepository
import com.yaan.core.domain.time.TaskRecurrenceInterval
import com.yaan.core.domain.usecase.ResolveTaskChecklistUseCase
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.Instant
import kotlinx.datetime.TimeZone
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

private class FixedTestClock(private val instant: Instant) : YaanClock {
    override fun now(): Instant = instant
}

private class RolloverStubTaskRepository(
    initial: List<Task> = emptyList(),
    private val failFetch: Boolean = false,
) : TaskRepository {
    val tasksFlow = MutableStateFlow(initial)
    val upsertedTasks = mutableListOf<Task>()

    override fun observeTasks(): Flow<List<Task>> = tasksFlow.asStateFlow()

    override suspend fun getTasks(): YaanResult<List<Task>> {
        if (failFetch) return YaanResult.Failure(YaanError.StorageError("DB read error"))
        return YaanResult.Success(tasksFlow.value)
    }

    override suspend fun getTaskById(id: String): YaanResult<Task?> =
        YaanResult.Success(tasksFlow.value.find { it.id == id })

    override suspend fun upsertTask(task: Task): YaanResult<Unit> {
        upsertedTasks.add(task)
        tasksFlow.value = tasksFlow.value.filterNot { it.id == task.id } + task
        return YaanResult.Success(Unit)
    }

    override suspend fun toggleTaskCompleted(id: String): YaanResult<Task> = error("Unused")
    override suspend fun deleteTask(id: String): YaanResult<Unit> = YaanResult.Success(Unit)
}

class RecurringTaskRolloverHandlerTest {

    @Test
    fun `monthly rollover preserves day-31 anchor across leap-year February and March`() {
        val now = Instant.parse("2024-03-05T10:00:00Z")
        val handler = RecurringTaskRolloverHandler(
            timeZone = TimeZone.UTC,
            clock = FixedTestClock(now),
        )

        // Anchor is Jan 31, 2024; overdue at Mar 5, 2024 -> skips Feb 29, 2024 and lands on Mar 31, 2024
        val task = Task(
            id = "task-month-end",
            title = "Month-end close",
            dueAt = Instant.parse("2024-01-31T09:00:00Z"),
            status = TaskStatus.PENDING,
        )

        val rolled = handler.rollOverTask(task, TaskRecurrenceInterval.MONTHLY)
        assertEquals(Instant.parse("2024-03-31T09:00:00Z"), rolled.dueAt)
    }

    @Test
    fun `leap year Feb 29 monthly rollover clamps to Feb 28 in non-leap year on multi-interval skip`() {
        val now = Instant.parse("2025-02-15T12:00:00Z")
        val handler = RecurringTaskRolloverHandler(
            timeZone = TimeZone.UTC,
            clock = FixedTestClock(now),
        )

        // Anchor Feb 29, 2024; 12 months later in 2025 is Feb 28, 2025
        val task = Task(
            id = "task-leap",
            title = "Leap anchor check",
            dueAt = Instant.parse("2024-02-29T08:30:00Z"),
            status = TaskStatus.PENDING,
        )

        val rolled = handler.rollOverTask(task, TaskRecurrenceInterval.MONTHLY)
        assertEquals(Instant.parse("2025-02-28T08:30:00Z"), rolled.dueAt)
    }

    @Test
    fun `multiple missed daily and weekly intervals roll over cleanly past now preserving time of day`() {
        val now = Instant.parse("2026-03-18T14:00:00Z")
        val handler = RecurringTaskRolloverHandler(
            timeZone = TimeZone.UTC,
            clock = FixedTestClock(now),
        )

        val dailyTask = Task(
            id = "task-daily",
            title = "Daily standup prep",
            dueAt = Instant.parse("2026-03-10T09:00:00Z"),
            status = TaskStatus.PENDING,
        )
        val weeklyTask = Task(
            id = "task-weekly",
            title = "Weekly sprint review",
            dueAt = Instant.parse("2026-02-25T15:30:00Z"),
            status = TaskStatus.IN_PROGRESS,
        )

        val rolledDaily = handler.rollOverTask(dailyTask, TaskRecurrenceInterval.DAILY)
        val rolledWeekly = handler.rollOverTask(weeklyTask, TaskRecurrenceInterval.WEEKLY)

        assertEquals(Instant.parse("2026-03-19T09:00:00Z"), rolledDaily.dueAt)
        assertEquals(Instant.parse("2026-03-18T15:30:00Z"), rolledWeekly.dueAt)
    }

    @Test
    fun `completed, archived, non-overdue, and null-due tasks are skipped without mutation`() {
        val now = Instant.parse("2026-04-10T12:00:00Z")
        val handler = RecurringTaskRolloverHandler(
            timeZone = TimeZone.UTC,
            clock = FixedTestClock(now),
        )

        val completed = Task(
            id = "done",
            title = "Done",
            dueAt = Instant.parse("2026-04-01T09:00:00Z"),
            status = TaskStatus.COMPLETED,
        )
        val archived = Task(
            id = "arch",
            title = "Archived",
            dueAt = Instant.parse("2026-04-01T09:00:00Z"),
            status = TaskStatus.ARCHIVED,
        )
        val future = Task(
            id = "future",
            title = "Upcoming",
            dueAt = Instant.parse("2026-04-11T09:00:00Z"),
            status = TaskStatus.PENDING,
        )
        val noDue = Task(
            id = "nodue",
            title = "No due",
            dueAt = null,
            status = TaskStatus.PENDING,
        )

        val result = handler.rollOverOverdueTasks(
            specs = listOf(
                RecurringTaskSpec(completed, TaskRecurrenceInterval.DAILY),
                RecurringTaskSpec(archived, TaskRecurrenceInterval.WEEKLY),
                RecurringTaskSpec(future, TaskRecurrenceInterval.DAILY),
                RecurringTaskSpec(noDue, TaskRecurrenceInterval.MONTHLY),
            )
        )

        assertTrue(result.updatedTasks.isEmpty())
        assertEquals(setOf("done", "arch", "future", "nodue"), result.skippedIds)
    }

    @Test
    fun `rollOverOnLaunch resolves recurrence from policy or note tag and persists updates`() = runTest {
        val now = Instant.parse("2026-05-10T10:00:00Z")
        val overdueMonthly = Task(
            id = "t-monthly",
            title = "Pay rent",
            notes = "[recur:MONTHLY] Building lease",
            dueAt = Instant.parse("2026-03-31T09:00:00Z"),
            autoReschedulePolicy = AutoReschedulePolicy.NEVER,
            status = TaskStatus.PENDING,
        )
        val overdueDaily = Task(
            id = "t-daily",
            title = "Inbox zero",
            dueAt = Instant.parse("2026-05-08T18:00:00Z"),
            autoReschedulePolicy = AutoReschedulePolicy.NEXT_MORNING,
            status = TaskStatus.PENDING,
        )
        val neverPolicyNoTag = Task(
            id = "t-never",
            title = "One-off overdue",
            dueAt = Instant.parse("2026-05-01T09:00:00Z"),
            autoReschedulePolicy = AutoReschedulePolicy.NEVER,
            status = TaskStatus.PENDING,
        )

        val repo = RolloverStubTaskRepository(listOf(overdueMonthly, overdueDaily, neverPolicyNoTag))
        val handler = RecurringTaskRolloverHandler(
            timeZone = TimeZone.UTC,
            clock = FixedTestClock(now),
        )

        assertEquals(TaskRecurrenceInterval.MONTHLY, handler.resolveIntervalFromTask(overdueMonthly))
        assertEquals(TaskRecurrenceInterval.DAILY, handler.resolveIntervalFromTask(overdueDaily))
        assertNull(handler.resolveIntervalFromTask(neverPolicyNoTag))

        val rolloverResult = handler.rollOverOnLaunch(repo)
        val success = assertIs<YaanResult.Success<RolloverResult>>(rolloverResult)
        assertEquals(2, success.data.updatedTasks.size)
        assertEquals(setOf("t-never"), success.data.skippedIds)
        assertEquals(2, repo.upsertedTasks.size)

        val persistedMonthly = repo.tasksFlow.value.first { it.id == "t-monthly" }
        assertEquals(Instant.parse("2026-05-31T09:00:00Z"), persistedMonthly.dueAt)

        val persistedDaily = repo.tasksFlow.value.first { it.id == "t-daily" }
        assertEquals(Instant.parse("2026-05-10T18:00:00Z"), persistedDaily.dueAt)
    }

    @Test
    fun `rollOverOnLaunch propagates repository failure and TasksViewModel handles RollOverRecurringTasks intent`() = runTest {
        val now = Instant.parse("2026-06-01T10:00:00Z")
        val failingRepo = RolloverStubTaskRepository(failFetch = true)
        val handler = RecurringTaskRolloverHandler(TimeZone.UTC, FixedTestClock(now))

        val failed = handler.rollOverOnLaunch(failingRepo)
        assertIs<YaanResult.Failure>(failed)

        val overdueWeekly = Task(
            id = "t-vm-weekly",
            title = "Team sync",
            dueAt = Instant.parse("2026-05-18T10:00:00Z"),
            autoReschedulePolicy = AutoReschedulePolicy.NEXT_WEEK,
            status = TaskStatus.PENDING,
        )
        val repo = RolloverStubTaskRepository(listOf(overdueWeekly))
        val viewModel = TasksViewModel(
            resolveTaskChecklistUseCase = ResolveTaskChecklistUseCase(repo),
            dispatchers = TestCoroutineDispatchers(),
            nowEpochMs = { now.toEpochMilliseconds() },
            rolloverHandler = handler,
        )

        viewModel.onIntent(TasksIntent.RollOverRecurringTasks)
        val updated = repo.tasksFlow.value.first { it.id == "t-vm-weekly" }
        assertEquals(Instant.parse("2026-06-01T10:00:00Z").let { Instant.parse("2026-06-08T10:00:00Z") }, updated.dueAt)
    }
}
