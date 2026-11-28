package com.yaan.feature.notes

import com.yaan.core.domain.model.Note
import com.yaan.core.domain.text.TextStatistics
import com.yaan.core.domain.text.TextStatisticsCalculator

data class NoteEditorState(
    val title: String = "",
    val content: String = "",
    val statistics: TextStatistics = TextStatisticsCalculator.calculate(content),
) {
    fun withContent(newContent: String): NoteEditorState = copy(
        content = newContent,
        statistics = TextStatisticsCalculator.calculate(newContent),
    )

    companion object {
        fun fromContent(title: String = "", content: String = ""): NoteEditorState = NoteEditorState(
            title = title,
            content = content,
            statistics = TextStatisticsCalculator.calculate(content),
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
