package com.yaan.feature.capture

import com.yaan.core.common.dispatcher.TestCoroutineDispatchers
import com.yaan.core.common.result.YaanResult
import com.yaan.core.domain.model.Note
import com.yaan.core.domain.model.Task
import com.yaan.core.domain.repository.NoteRepository
import com.yaan.core.domain.repository.TaskRepository
import com.yaan.core.domain.usecase.CaptureIntentUseCase
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

private class SanitizerStubTaskRepo : TaskRepository {
    val tasks = mutableListOf<Task>()
    override fun observeTasks(): Flow<List<Task>> = flowOf(tasks)
    override suspend fun getTasks(): YaanResult<List<Task>> = YaanResult.Success(tasks)
    override suspend fun getTaskById(id: String): YaanResult<Task?> = YaanResult.Success(null)
    override suspend fun upsertTask(task: Task): YaanResult<Unit> {
        tasks.add(task)
        return YaanResult.Success(Unit)
    }
    override suspend fun toggleTaskCompleted(id: String): YaanResult<Task> = error("Unused")
    override suspend fun deleteTask(id: String): YaanResult<Unit> = YaanResult.Success(Unit)
}

private class SanitizerStubNoteRepo : NoteRepository {
    val notes = mutableListOf<Note>()
    override fun observeNotes(): Flow<List<Note>> = flowOf(notes)
    override suspend fun getNotes(): YaanResult<List<Note>> = YaanResult.Success(notes)
    override suspend fun getNoteById(id: String): YaanResult<Note?> = YaanResult.Success(null)
    override suspend fun upsertNote(note: Note): YaanResult<Unit> {
        notes.add(note)
        return YaanResult.Success(Unit)
    }
    override suspend fun deleteNote(id: String): YaanResult<Unit> = YaanResult.Success(Unit)
    override suspend fun searchNotes(query: String): YaanResult<List<Note>> = YaanResult.Success(emptyList())
}

class ContentSanitizerTest {

    @Test
    fun `strips null bytes and C0 C1 control characters while preserving tabs and newlines`() {
        val raw = "TODO:\u0000\u0007 Review\tQ4\r\nroadmap\u001F\u007F\u0090!"
        val report = ContentSanitizer.sanitizeWithReport(raw)

        assertEquals("TODO: Review\tQ4\nroadmap!", report.sanitizedText)
        assertTrue(report.hadModifications)
        assertTrue(report.strippedControlChars > 0)
    }

    @Test
    fun `strips ANSI CSI, OSC, and 8-bit escape sequences`() {
        val raw = "\u001B[31;1mURGENT:\u001B[0m Check \u001B]8;;https://evil.example\u0007link\u001B]8;;\u0007 \u009B2Know"
        val sanitized = ContentSanitizer.sanitize(raw)

        assertEquals("URGENT: Check link now", sanitized)
        assertFalse(sanitized.contains('\u001B'))
        assertFalse(sanitized.contains('\u009B'))
    }

    @Test
    fun `strips bidirectional Trojan Source spoofing overrides and isolates`() {
        val spoofing = "Approve \u202Ecod.exe\u202C and \u2066hidden\u2069 \u200Efile\u200F \u061Cnow"
        val report = ContentSanitizer.sanitizeWithReport(spoofing)

        assertEquals("Approve cod.exe and hidden file now", report.sanitizedText)
        assertTrue(report.strippedBidiChars >= 7)
    }

    @Test
    fun `strips binary blob payloads and base64 octet-stream garbage`() {
        val binaryHeader = "\u0089PNG\r\n\u001A\n\u0000\u0000\u0000\rIHDR\u0000\u0001\u0002\u0003" +
            "\uFFFD".repeat(12)
        val raw = "Note: Check attachment $binaryHeader end"
        val report = ContentSanitizer.sanitizeWithReport(raw)

        assertFalse(report.sanitizedText.contains('\u0000'))
        assertFalse(report.sanitizedText.contains('\uFFFD'))
        assertTrue(report.sanitizedText.startsWith("Note: Check attachment"))
        assertTrue(report.sanitizedText.endsWith("end"))
        assertTrue(report.strippedBinarySegments > 0 || report.strippedControlChars > 0)
    }

    @Test
    fun `preserves clean international text, emojis, URLs, and hashtags untouched`() {
        val clean = "Note: Revisar reunión mañana & कल सुबह 9 बजे 🚀 https://yaan.ai/docs #release"
        val report = ContentSanitizer.sanitizeWithReport(clean)

        assertEquals(clean, report.sanitizedText)
        assertFalse(report.hadModifications)
    }

    @Test
    fun `CaptureViewModel sanitizes malicious clipboard input on UpdateInput and Submit`() = runTest {
        val taskRepo = SanitizerStubTaskRepo()
        val noteRepo = SanitizerStubNoteRepo()
        val useCase = CaptureIntentUseCase(taskRepo, noteRepo)
        val viewModel = CaptureViewModel(useCase, TestCoroutineDispatchers())

        val malicious = "TODO: \u001B[33mShip\u001B[0m \u202Epatch\u202C\u0000 ASAP"
        viewModel.onIntent(CaptureIntent.UpdateInput(malicious))

        assertEquals("TODO: Ship patch ASAP", viewModel.state.value.inputText)

        viewModel.onIntent(CaptureIntent.Submit)
        assertEquals(1, taskRepo.tasks.size)
        assertFalse(taskRepo.tasks.first().title.contains('\u0000'))
        assertFalse(taskRepo.tasks.first().title.contains('\u202E'))
    }
}
