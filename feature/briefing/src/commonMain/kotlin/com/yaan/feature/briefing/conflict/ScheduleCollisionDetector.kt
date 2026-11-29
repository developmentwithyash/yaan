package com.yaan.feature.briefing.conflict

import com.yaan.core.domain.model.AlarmAckState
import com.yaan.core.domain.model.Reminder
import com.yaan.core.domain.model.Task
import com.yaan.core.domain.model.TaskStatus
import kotlinx.datetime.Instant
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes

enum class ScheduledItemKind {
    TASK,
    REMINDER,
}

data class ScheduleWindow(
    val id: String,
    val title: String,
    val kind: ScheduledItemKind,
    val startTime: Instant,
    val endTime: Instant,
)

data class ScheduleConflictNotice(
    val primary: ScheduleWindow,
    val conflicting: ScheduleWindow,
    val overlapDuration: Duration,
    val suggestedBufferStart: Instant,
    val suggestedResolution: String,
)

/**
 * Identifies partial, full, and nested schedule overlaps across active tasks and reminders (#107).
 */
class ScheduleCollisionDetector(
    private val defaultTaskBlockDuration: Duration = 30.minutes,
    private val defaultReminderBlockDuration: Duration = 15.minutes,
    private val minimumBuffer: Duration = 15.minutes,
) {
    fun detectConflicts(
        tasks: List<Task>,
        reminders: List<Reminder>,
    ): List<ScheduleConflictNotice> {
        val windows = buildList {
            for (task in tasks) {
                val due = task.dueAt ?: continue
                if (task.status == TaskStatus.COMPLETED) continue
                add(
                    ScheduleWindow(
                        id = task.id,
                        title = task.title,
                        kind = ScheduledItemKind.TASK,
                        startTime = due,
                        endTime = due + defaultTaskBlockDuration,
                    )
                )
            }
            for (reminder in reminders) {
                if (reminder.ackState == AlarmAckState.DISMISSED) continue
                add(
                    ScheduleWindow(
                        id = reminder.id,
                        title = reminder.title,
                        kind = ScheduledItemKind.REMINDER,
                        startTime = reminder.triggerTime,
                        endTime = reminder.triggerTime + defaultReminderBlockDuration,
                    )
                )
            }
        }
        return detectWindowConflicts(windows)
    }

    fun detectWindowConflicts(windows: List<ScheduleWindow>): List<ScheduleConflictNotice> {
        if (windows.size < 2) return emptyList()
        val sorted = windows
            .filter { it.endTime > it.startTime }
            .sortedWith(compareBy<ScheduleWindow> { it.startTime }.thenByDescending { it.endTime }.thenBy { it.id })

        val conflicts = mutableListOf<ScheduleConflictNotice>()
        for (i in sorted.indices) {
            val primary = sorted[i]
            for (j in (i + 1) until sorted.size) {
                val candidate = sorted[j]
                if (candidate.startTime >= primary.endTime) break

                val overlapStart = maxOf(primary.startTime, candidate.startTime)
                val overlapEnd = minOf(primary.endTime, candidate.endTime)
                val overlap = overlapEnd - overlapStart
                if (overlap > Duration.ZERO) {
                    val bufferStart = primary.endTime + minimumBuffer
                    val notice = ScheduleConflictNotice(
                        primary = primary,
                        conflicting = candidate,
                        overlapDuration = overlap,
                        suggestedBufferStart = bufferStart,
                        suggestedResolution = "Move '${candidate.title}' to $bufferStart (${minimumBuffer.inWholeMinutes}m buffer after '${primary.title}')",
                    )
                    conflicts.add(notice)
                }
            }
        }
        return conflicts
    }
}
