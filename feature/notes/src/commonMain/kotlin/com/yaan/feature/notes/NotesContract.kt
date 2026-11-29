package com.yaan.feature.notes

import com.yaan.core.domain.model.Note
import com.yaan.core.domain.text.TextStatistics
import com.yaan.core.domain.text.TextStatisticsCalculator
import com.yaan.feature.notes.metrics.ReadingMetrics
import com.yaan.feature.notes.metrics.ReadingMetricsCalculator
import kotlinx.datetime.Instant

sealed interface NoteSaveState {
    data object Idle : NoteSaveState
    data object Dirty : NoteSaveState
    data object Saving : NoteSaveState
    data class Saved(val noteId: String, val savedAt: Instant) : NoteSaveState
    data class Error(val reason: String) : NoteSaveState
}

data class NoteEditorState(
    val title: String = "",
    val content: String = "",
    val statistics: TextStatistics = TextStatisticsCalculator.calculate(content),
    val readingMetrics: ReadingMetrics = ReadingMetricsCalculator.calculate(content),
    val isDirty: Boolean = false,
    val saveState: NoteSaveState = NoteSaveState.Idle,
) {
    fun withContent(newContent: String): NoteEditorState = copy(
        content = newContent,
        statistics = TextStatisticsCalculator.calculate(newContent),
        readingMetrics = ReadingMetricsCalculator.calculate(newContent),
    )

    companion object {
        fun fromContent(
            title: String = "",
            content: String = "",
            isDirty: Boolean = false,
            saveState: NoteSaveState = NoteSaveState.Idle,
        ): NoteEditorState = NoteEditorState(
            title = title,
            content = content,
            statistics = TextStatisticsCalculator.calculate(content),
            readingMetrics = ReadingMetricsCalculator.calculate(content),
            isDirty = isDirty,
            saveState = saveState,
        )
    }
}

data class NotesState(
    val notes: List<Note> = emptyList(),
    val searchQuery: String = "",
    val isLoading: Boolean = false,
    val editorState: NoteEditorState = NoteEditorState(),
)

sealed interface NotesIntent {
    data class Search(val query: String) : NotesIntent
    data class DeleteNote(val id: String) : NotesIntent
    data class TogglePinNote(val id: String) : NotesIntent
    data class UpdateEditorTitle(val title: String) : NotesIntent
    data class UpdateEditorContent(val content: String) : NotesIntent
}
