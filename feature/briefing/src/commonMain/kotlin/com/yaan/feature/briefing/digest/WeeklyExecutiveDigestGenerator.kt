package com.yaan.feature.briefing.digest

import com.yaan.core.common.datetime.nowInstant
import com.yaan.core.common.result.YaanResult
import com.yaan.core.domain.model.TaskStatus
import com.yaan.core.domain.repository.NoteRepository
import com.yaan.core.domain.repository.TaskRepository
import kotlinx.datetime.Instant
import kotlin.time.Duration.Companion.days

data class CategoryMetric(
    val name: String,
    val noteCount: Int,
)

data class WeeklyExecutiveDigest(
    val windowStart: Instant,
    val windowEnd: Instant,
    val completedCount: Int,
    val pendingCount: Int,
    val completionRatePercent: Int,
    val topCategories: List<CategoryMetric>,
    val noteHighlightsCount: Int,
    val markdownSummary: String,
)

/**
 * Aggregates rolling 7-day completed tasks and top 5 note focus categories into Markdown (#89).
 */
class WeeklyExecutiveDigestGenerator(
    private val taskRepository: TaskRepository,
    private val noteRepository: NoteRepository,
    private val clockNow: () -> Instant = { nowInstant() },
) {
    suspend fun generate(): WeeklyExecutiveDigest {
        val windowEnd = clockNow()
        val windowStart = windowEnd - 7.days

        val allTasks = (taskRepository.getTasks() as? YaanResult.Success)?.data ?: emptyList()
        val completedInWindow = allTasks.filter { task ->
            if (task.status != TaskStatus.COMPLETED) return@filter false
            val completedTimestamp = task.completedAt ?: task.createdAt
            completedTimestamp in windowStart..windowEnd
        }
        val pendingInWindow = allTasks.count { task ->
            task.status != TaskStatus.COMPLETED && task.createdAt in windowStart..windowEnd
        }
        val denominator = completedInWindow.size + pendingInWindow
        val completionRate = if (denominator > 0) (completedInWindow.size * 100) / denominator else 0

        val allNotes = (noteRepository.getNotes() as? YaanResult.Success)?.data ?: emptyList()
        val recentNotes = allNotes.filter { it.createdAt in windowStart..windowEnd }

        val categoryCounts = mutableMapOf<String, Int>()
        for (note in recentNotes) {
            for (tag in note.tags) {
                val normalized = tag.name.trim().lowercase()
                if (normalized.isNotEmpty()) {
                    categoryCounts[normalized] = (categoryCounts[normalized] ?: 0) + 1
                }
            }
        }

        val topCategories = categoryCounts.entries
            .sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key })
            .take(MAX_FOCUS_CATEGORIES)
            .map { CategoryMetric(name = it.key, noteCount = it.value) }

        val markdown = buildString {
            appendLine("# Weekly Executive Digest")
            appendLine()
            appendLine("## Execution Metrics")
            appendLine("- **Completed Tasks (7d):** ${completedInWindow.size} ($completionRate% completion rate across $denominator recent items)")
            appendLine("- **Note Highlights Captured:** ${recentNotes.size}")
            appendLine()
            appendLine("## Top Focus Areas")
            if (topCategories.isEmpty()) {
                appendLine("- No tagged note themes recorded in this period.")
            } else {
                topCategories.forEach { cat ->
                    appendLine("- `#${cat.name}` — ${cat.noteCount} notes")
                }
            }
            if (completedInWindow.isNotEmpty()) {
                appendLine()
                appendLine("## Completed Highlights")
                completedInWindow.take(10).forEach { task ->
                    appendLine("- ${task.title}")
                }
            }
        }.trimEnd()

        return WeeklyExecutiveDigest(
            windowStart = windowStart,
            windowEnd = windowEnd,
            completedCount = completedInWindow.size,
            pendingCount = pendingInWindow,
            completionRatePercent = completionRate,
            topCategories = topCategories,
            noteHighlightsCount = recentNotes.size,
            markdownSummary = markdown,
        )
    }

    companion object {
        const val MAX_FOCUS_CATEGORIES = 5
    }
}
