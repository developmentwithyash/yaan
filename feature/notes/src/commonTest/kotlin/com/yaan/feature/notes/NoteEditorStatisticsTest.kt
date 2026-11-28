package com.yaan.feature.notes

import com.yaan.core.common.dispatcher.TestCoroutineDispatchers
import com.yaan.core.common.result.YaanResult
import com.yaan.core.domain.model.Note
import com.yaan.core.domain.repository.NoteRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals

private class StubNoteRepository : NoteRepository {
    private val notesFlow = MutableStateFlow<List<Note>>(emptyList())
    override fun observeNotes(): Flow<List<Note>> = notesFlow.asStateFlow()
    override suspend fun getNotes(): YaanResult<List<Note>> = YaanResult.Success(notesFlow.value)
    override suspend fun getNoteById(id: String): YaanResult<Note?> = YaanResult.Success(null)
    override suspend fun upsertNote(note: Note): YaanResult<Unit> = YaanResult.Success(Unit)
    override suspend fun deleteNote(id: String): YaanResult<Unit> = YaanResult.Success(Unit)
    override suspend fun searchNotes(query: String): YaanResult<List<Note>> = YaanResult.Success(emptyList())
}

@OptIn(ExperimentalCoroutinesApi::class)
class NoteEditorStatisticsTest {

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
    fun `NoteEditorState computes live writing statistics from content`() {
        val content = "First line here.\nSecond line with more words."
        val editorState = NoteEditorState.fromContent(
            title = "Architecture Draft",
            content = content
        )

        assertEquals("Architecture Draft", editorState.title)
        assertEquals(45, editorState.statistics.characterCount)
        assertEquals(8, editorState.statistics.wordCount)
        assertEquals(2, editorState.statistics.lineCount)
        assertEquals(1, editorState.statistics.estimatedReadingTimeMinutes)
    }

    @Test
    fun `NotesViewModel updates NoteEditorState statistics when editor content changes`() = runTest(testDispatcher) {
        val viewModel = NotesViewModel(StubNoteRepository(), TestCoroutineDispatchers(testDispatcher))
        testDispatcher.scheduler.advanceUntilIdle()

        viewModel.onIntent(NotesIntent.UpdateEditorTitle("Meeting Notes"))
        viewModel.onIntent(NotesIntent.UpdateEditorContent("Reviewed KMP sync\nConfirmed offline storage"))
        testDispatcher.scheduler.advanceUntilIdle()

        val editor = viewModel.state.value.editorState
        assertEquals("Meeting Notes", editor.title)
        assertEquals(6, editor.statistics.wordCount)
        assertEquals(2, editor.statistics.lineCount)
        assertEquals(1, editor.statistics.estimatedReadingTimeMinutes)
    }
}
