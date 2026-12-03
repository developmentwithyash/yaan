package com.yaan.feature.tasks

import com.yaan.core.common.datetime.SystemYaanClock
import com.yaan.core.common.datetime.YaanClock
import com.yaan.core.common.result.YaanResult
import com.yaan.core.domain.model.AutoReschedulePolicy
import com.yaan.core.domain.model.Task
import com.yaan.core.domain.model.TaskStatus
import com.yaan.core.domain.repository.TaskRepository
import com.yaan.core.domain.time.TaskRecurrenceCalculator
import com.yaan.core.domain.time.TaskRecurrenceInterval
import kotlinx.coroutines.CancellationException
import kotlinx.datetime.Instant
import kotlinx.datetime.TimeZone

/**
 * Associates a [Task] with its explicit [TaskRecurrenceInterval] for rollover evaluation.
 */
data class RecurringTaskSpec(
    val task: Task,
    val interval: TaskRecurrenceInterval,
)

/**
 * Outcome summary produced by a recurring task rollover pass.
 */
data class RolloverResult(
    val updatedTasks: List<Task> = emptyList(),
    val skippedIds: Set<String> = emptySet(),
    val errors: Map<String, String> = emptyMap(),
)

/**
 * Automatically rolls over overdue recurring tasks to their next valid scheduled occurrence
 * while preserving the original schedule anchor across leap years, month-end boundaries,
 * and multiple missed intervals (#168).
 */
class RecurringTaskRolloverHandler(
    private val timeZone: TimeZone = TimeZone.UTC,
    private val clock: YaanClock = SystemYaanClock,
) {
    /**
     * Resolves the next valid due [Instant] strictly after [now] while preserving the
     * anchor schedule from [originalDue].
     */
    fun calculateNextDueInstant(
        originalDue: Instant,
        now: Instant = clock.now(),
        interval: TaskRecurrenceInterval,
        timeZone: TimeZone = this.timeZone,
    ): Instant {
        val nextEpochMs = TaskRecurrenceCalculator.nextDueEpochMs(
            originalDueEpochMs = originalDue.toEpochMilliseconds(),
            completedAtEpochMs = now.toEpochMilliseconds(),
            interval = interval,
            timeZone = timeZone,
        )
        return Instant.fromEpochMilliseconds(nextEpochMs)
    }

    /**
     * Rolls over [task] to its next occurrence if it is eligible (non-terminal status, non-null dueAt,
     * and strictly overdue relative to [now]). Returns [task] unchanged otherwise.
     */
    fun rollOverTask(
        task: Task,
        interval: TaskRecurrenceInterval,
        now: Instant = clock.now(),
        timeZone: TimeZone = this.timeZone,
    ): Task {
        val dueAt = task.dueAt ?: return task
        if (task.status == TaskStatus.COMPLETED || task.status == TaskStatus.ARCHIVED) {
            return task
        }
        if (now <= dueAt) {
            return task
        }
        val nextDue = calculateNextDueInstant(
            originalDue = dueAt,
            now = now,
            interval = interval,
            timeZone = timeZone,
        )
        return task.copy(dueAt = nextDue)
    }

    /**
     * Evaluates a batch of [specs] and returns all tasks whose due timestamp rolled forward.
     */
    fun rollOverOverdueTasks(
        specs: List<RecurringTaskSpec>,
        now: Instant = clock.now(),
        timeZone: TimeZone = this.timeZone,
    ): RolloverResult {
        val updated = mutableListOf<Task>()
        val skipped = linkedSetOf<String>()

        for (spec in specs) {
            val candidate = rollOverTask(
                task = spec.task,
                interval = spec.interval,
                now = now,
                timeZone = timeZone,
            )
            if (candidate.dueAt != spec.task.dueAt) {
                updated.add(candidate)
            } else {
                skipped.add(spec.task.id)
            }
        }

        return RolloverResult(
            updatedTasks = updated,
            skippedIds = skipped,
        )
    }

    /**
     * Resolves an effective [TaskRecurrenceInterval] from explicit note metadata (`[recur:<INTERVAL>]`)
     * or falls back to [AutoReschedulePolicy].
     */
    fun resolveIntervalFromTask(task: Task): TaskRecurrenceInterval? {
        val match = RECUR_TAG_REGEX.find(task.notes)
        if (match != null) {
            val token = match.groupValues[1].uppercase()
            TaskRecurrenceInterval.entries.firstOrNull { it.name == token }?.let { return it }
        }
        return when (task.autoReschedulePolicy) {
            AutoReschedulePolicy.NEXT_MORNING -> TaskRecurrenceInterval.DAILY
            AutoReschedulePolicy.NEXT_WEEK -> TaskRecurrenceInterval.WEEKLY
            AutoReschedulePolicy.AUTO_GARDENING -> null
            AutoReschedulePolicy.NEVER -> null
        }
    }

    /**
     * Performs a full launch-time rollover pass against [taskRepository], persisting every rolled-over task.
     */
    suspend fun rollOverOnLaunch(
        taskRepository: TaskRepository,
        now: Instant = clock.now(),
        timeZone: TimeZone = this.timeZone,
    ): YaanResult<RolloverResult> {
        val allTasks = when (val fetched = taskRepository.getTasks()) {
            is YaanResult.Success -> fetched.data
            is YaanResult.Failure -> return fetched
        }

        val specs = mutableListOf<RecurringTaskSpec>()
        val skipped = linkedSetOf<String>()

        for (task in allTasks) {
            val interval = resolveIntervalFromTask(task)
            if (interval == null) {
                skipped.add(task.id)
            } else {
                specs.add(RecurringTaskSpec(task = task, interval = interval))
            }
        }

        val evaluation = rollOverOverdueTasks(specs = specs, now = now, timeZone = timeZone)
        skipped.addAll(evaluation.skippedIds)

        val persisted = mutableListOf<Task>()
        val errors = linkedMapOf<String, String>()

        for (updatedTask in evaluation.updatedTasks) {
            try {
                when (val saveResult = taskRepository.upsertTask(updatedTask)) {
                    is YaanResult.Success -> persisted.add(updatedTask)
                    is YaanResult.Failure -> errors[updatedTask.id] =
                        saveResult.error.message.ifBlank { "Failed to persist rollover for ${updatedTask.id}" }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                errors[updatedTask.id] = t.message ?: "Failed to persist rollover for ${updatedTask.id}"
            }
        }

        return YaanResult.Success(
            RolloverResult(
                updatedTasks = persisted,
                skippedIds = skipped,
                errors = errors,
            )
        )
    }

    companion object {
        private val RECUR_TAG_REGEX = Regex("""\[recur:(DAILY|WEEKLY|BIWEEKLY|MONTHLY)]""", RegexOption.IGNORE_CASE)
    }
}
