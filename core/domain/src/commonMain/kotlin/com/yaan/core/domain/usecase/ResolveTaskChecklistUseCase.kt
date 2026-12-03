package com.yaan.core.domain.usecase

import com.yaan.core.common.datetime.nowInstant
import com.yaan.core.common.result.YaanError
import com.yaan.core.common.result.YaanResult
import com.yaan.core.domain.model.Task
import com.yaan.core.domain.model.TaskStatus
import com.yaan.core.domain.repository.TaskRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.datetime.Instant

class ResolveTaskChecklistUseCase(
    private val taskRepository: TaskRepository,
) {
    fun observeTasks(): Flow<List<Task>> = taskRepository.observeTasks()

    suspend fun getTasks(): YaanResult<List<Task>> = taskRepository.getTasks()

    suspend fun toggleCompleted(taskId: String): YaanResult<Task> =
        taskRepository.toggleTaskCompleted(taskId)

    suspend fun completeTask(
        taskId: String,
        completedAt: Instant = nowInstant(),
    ): YaanResult<Task> = updateTask(taskId) { task ->
        if (task.status == TaskStatus.COMPLETED) {
            task
        } else {
            task.copy(status = TaskStatus.COMPLETED, completedAt = completedAt)
        }
    }

    suspend fun archiveTask(taskId: String): YaanResult<Task> = updateTask(taskId) { task ->
        task.copy(status = TaskStatus.ARCHIVED)
    }

    suspend fun rescheduleTask(taskId: String, newDueAt: Instant): YaanResult<Task> = updateTask(taskId) { task ->
        task.copy(dueAt = newDueAt)
    }

    suspend fun deleteTask(taskId: String): YaanResult<Unit> =
        taskRepository.deleteTask(taskId)

    private suspend inline fun updateTask(
        taskId: String,
        transform: (Task) -> Task,
    ): YaanResult<Task> {
        val existing = when (val fetched = taskRepository.getTaskById(taskId)) {
            is YaanResult.Success -> fetched.data
                ?: return YaanResult.Failure(YaanError.NotFoundError("Task not found: $taskId"))
            is YaanResult.Failure -> return fetched
        }
        val updated = transform(existing)
        return when (val saved = taskRepository.upsertTask(updated)) {
            is YaanResult.Success -> YaanResult.Success(updated)
            is YaanResult.Failure -> saved
        }
    }
}
