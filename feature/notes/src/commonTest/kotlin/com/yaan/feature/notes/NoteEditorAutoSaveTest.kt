package com.yaan.feature.notes

import com.yaan.core.common.dispatcher.TestCoroutineDispatchers
import com.yaan.core.data.repository.InMemoryNoteRepository
import com.yaan.core.domain.model.Note
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class NoteEditorAutoSaveTest {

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
    fun `NoteEditorViewModel tracks isDirty debounces 500ms auto-save and emits Saved state`() = runTest(testDispatcher) {
        val repo = InMemoryNoteRepository()
        val editorVm = NoteEditorViewModel(
            noteRepository = repo,
            dispatchers = TestCoroutineDispatchers(testDispatcher),
            debounceMs = 500L
        )

        editorVm.openNote(Note(id = "note-edit-1", title = "Draft", contentCiphertext = "Initial"))
        runCurrent()
        assertFalse(editorVm.state.value.isDirty)

        // Rapid edits reset the 500ms debounce timer
        editorVm.updateContent("Draft v1")
        advanceTimeBy(300L)
        runCurrent()
        assertTrue(editorVm.state.value.isDirty)
        assertTrue((repo.getNotes() as com.yaan.core.common.result.YaanResult.Success).data.isEmpty())

        editorVm.updateContent("Draft v2 final")
        advanceTimeBy(300L)
        runCurrent()
        // Only 300ms since second edit -> still dirty, not persisted yet
        assertTrue(editorVm.state.value.isDirty)
        assertTrue((repo.getNotes() as com.yaan.core.common.result.YaanResult.Success).data.isEmpty())

        // Cross 500ms debounce -> persists to repository & emits Saved
        advanceTimeBy(250L)
        advanceUntilIdle()

        assertFalse(editorVm.state.value.isDirty)
        val savedState = assertIs<NoteSaveState.Saved>(editorVm.state.value.saveState)
        assertEquals("note-edit-1", savedState.noteId)

        val persisted = (repo.getNoteById("note-edit-1") as com.yaan.core.common.result.YaanResult.Success).data
        assertEquals("Draft v2 final", persisted?.contentCiphertext)
    }

    @Test
    fun `closing NoteEditorViewModel cancels pending debounced save without persisting unsaved draft`() = runTest(testDispatcher) {
        val repo = InMemoryNoteRepository()
        val editorVm = NoteEditorViewModel(
            noteRepository = repo,
            dispatchers = TestCoroutineDispatchers(testDispatcher),
            debounceMs = 500L
        )

        editorVm.openNote(Note(id = "note-cancel-1", title = "Temp", contentCiphertext = ""))
        editorVm.updateContent("Should not auto-save after close")
        advanceTimeBy(200L)
        runCurrent()
        assertTrue(editorVm.state.value.isDirty)

        editorVm.closeEditor()
        advanceTimeBy(1_000L)
        advanceUntilIdle()

        val notes = (repo.getNotes() as com.yaan.core.common.result.YaanResult.Success).data
        assertTrue(notes.isEmpty())
    }
}
