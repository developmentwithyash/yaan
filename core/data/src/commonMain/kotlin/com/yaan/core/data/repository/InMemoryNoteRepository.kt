package com.yaan.core.data.repository

import com.yaan.core.common.result.YaanError
import com.yaan.core.common.result.YaanResult
import com.yaan.core.domain.model.Note
import com.yaan.core.domain.repository.NoteRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

class InMemoryNoteRepository : NoteRepository {
    private val mutex = Mutex()
    private val notesFlow = MutableStateFlow<List<Note>>(emptyList())

    override fun observeNotes(): Flow<List<Note>> = notesFlow.asStateFlow()

    override suspend fun getNotes(): YaanResult<List<Note>> = mutex.withLock {
        YaanResult.Success(notesFlow.value)
    }

    override suspend fun getNotesPaged(limit: Long, offset: Long): YaanResult<List<Note>> = mutex.withLock {
        val sorted = notesFlow.value.sortedWith(
            compareByDescending<Note> { it.isPinned }.thenByDescending { it.updatedAt.toEpochMilliseconds() }
        )
        val paged = sorted.drop(offset.toInt()).take(limit.toInt())
        YaanResult.Success(paged)
    }

    override suspend fun getNoteById(id: String): YaanResult<Note?> = mutex.withLock {
        YaanResult.Success(notesFlow.value.find { it.id == id })
    }

    override suspend fun upsertNote(note: Note): YaanResult<Unit> = mutex.withLock {
        try {
            val current = notesFlow.value.toMutableList()
            applyUpsert(current, note)
            notesFlow.value = current
            YaanResult.Success(Unit)
        } catch (e: Exception) {
            YaanResult.Failure(YaanError.StorageError("Failed to upsert note ${note.id}: ${e.message}", e))
        }
    }

    override suspend fun upsertNotesBatch(notes: List<Note>): YaanResult<Unit> = mutex.withLock {
        if (notes.isEmpty()) return@withLock YaanResult.Success(Unit)
        try {
            val staged = notesFlow.value.toMutableList()
            for (note in notes) {
                applyUpsert(staged, note)
            }
            notesFlow.value = staged
            YaanResult.Success(Unit)
        } catch (e: Exception) {
            YaanResult.Failure(YaanError.StorageError("Failed to batch upsert ${notes.size} notes: ${e.message}", e))
        }
    }

    private fun applyUpsert(target: MutableList<Note>, note: Note) {
        require(note.id.isNotBlank()) { "Note ID must not be blank" }
        val index = target.indexOfFirst { it.id == note.id }
        if (index >= 0) {
            target[index] = note
        } else {
            target.add(note)
        }
        target.sortWith(
            compareByDescending<Note> { it.isPinned }
                .thenByDescending { it.updatedAt.toEpochMilliseconds() }
        )
    }

    override suspend fun deleteNote(id: String): YaanResult<Unit> = mutex.withLock {
        notesFlow.value = notesFlow.value.filterNot { it.id == id }
        YaanResult.Success(Unit)
    }

    override suspend fun searchNotes(query: String): YaanResult<List<Note>> = mutex.withLock {
        val filtered = notesFlow.value.filter {
            it.title.contains(query, ignoreCase = true) ||
            it.contentCiphertext.contains(query, ignoreCase = true)
        }
        YaanResult.Success(filtered)
    }
}
