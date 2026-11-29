package com.yaan.feature.tasks

import kotlin.math.roundToInt

data class SubtaskItem(
    val id: String,
    val title: String,
    val isCompleted: Boolean = false,
)

data class SubtaskProgress(
    val completedCount: Int,
    val totalCount: Int,
    val percentage: Int,
)

/**
 * Computes checklist completion counts and rounded percentage meters with zero-division protection (#129).
 */
class SubtaskCompletionTracker {

    fun calculateProgress(subtasks: List<SubtaskItem>): SubtaskProgress {
        val total = subtasks.size
        if (total == 0) {
            return SubtaskProgress(completedCount = 0, totalCount = 0, percentage = 0)
        }
        val completed = subtasks.count { it.isCompleted }
        val pct = ((completed.toDouble() / total.toDouble()) * 100.0).roundToInt().coerceIn(0, 100)
        return SubtaskProgress(
            completedCount = completed,
            totalCount = total,
            percentage = pct,
        )
    }

    fun parseFromMarkdownChecklist(notes: String): List<SubtaskItem> {
        if (notes.isBlank()) return emptyList()
        var index = 0
        return notes.lineSequence()
            .mapNotNull { rawLine ->
                val match = CHECKLIST_LINE_REGEX.matchEntire(rawLine.trim()) ?: return@mapNotNull null
                val checked = match.groupValues[1].equals("x", ignoreCase = true)
                val title = match.groupValues[2].trim()
                if (title.isEmpty()) return@mapNotNull null
                SubtaskItem(
                    id = "sub_${index++}",
                    title = title,
                    isCompleted = checked,
                )
            }
            .toList()
    }

    companion object {
        private val CHECKLIST_LINE_REGEX = Regex("""[-*]\s+\[([xX ])\]\s+(.+)""")
    }
}
