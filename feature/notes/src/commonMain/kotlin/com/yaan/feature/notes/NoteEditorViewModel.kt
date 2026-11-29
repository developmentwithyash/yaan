package com.yaan.feature.notes

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.yaan.core.common.datetime.nowInstant
import com.yaan.core.common.dispatcher.CoroutineDispatchers
import com.yaan.core.common.result.YaanResult
import com.yaan.core.domain.model.Note
import com.yaan.core.domain.repository.NoteRepository
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.datetime.Instant

/**
 * Dedicated editor ViewModel tracking dirty-state, debounced 500ms auto-save, and cancel-on-close (#102).
 */
@OptIn(FlowPreview::class)
class NoteEditorViewModel(
    private val noteRepository: NoteRepository,
    private val dispatchers: CoroutineDispatchers,
    private val debounceMs: Long = DEFAULT_AUTOSAVE_DEBOUNCE_MS,
    private val clockNow: () -> Instant = { nowInstant() },
) : ViewModel() {

    private data class DraftSnapshot(
        val note: Note,
        val title: String,
        val content: String,
    )

    private val _state = MutableStateFlow(NoteEditorState())
    val state = _state.asStateFlow()

    private val draftFlow = MutableSharedFlow<DraftSnapshot>(extraBufferCapacity = 64)
    private var activeNote: Note? = null
    private var autoSaveJob: Job? = null
    private var isClosed: Boolean = false

    fun openNote(note: Note) {
        autoSaveJob?.cancel()
        isClosed = false
        activeNote = note
        _state.value = NoteEditorState.fromContent(
            title = note.title,
            content = note.contentCiphertext,
            isDirty = false,
            saveState = NoteSaveState.Idle,
        )
        startAutoSaveCollector()
    }

    fun updateTitle(title: String) {
        if (isClosed) return
        _state.update {
            it.copy(
                title = title,
                isDirty = true,
                saveState = NoteSaveState.Dirty,
            )
        }
        emitDraft()
    }

    fun updateContent(content: String) {
        if (isClosed) return
        _state.update {
            it.withContent(content).copy(
                isDirty = true,
                saveState = NoteSaveState.Dirty,
            )
        }
        emitDraft()
    }

    fun closeEditor() {
        isClosed = true
        autoSaveJob?.cancel()
        autoSaveJob = null
    }

    private fun startAutoSaveCollector() {
        autoSaveJob = viewModelScope.launch(dispatchers.main) {
            draftFlow
                .debounce(debounceMs)
                .collect { snapshot ->
                    if (isClosed) return@collect
                    _state.update { it.copy(saveState = NoteSaveState.Saving) }
                    val now = clockNow()
                    val updatedNote = snapshot.note.copy(
                        title = snapshot.title,
                        contentCiphertext = snapshot.content,
                        updatedAt = now,
                    )
                    when (val result = noteRepository.upsertNote(updatedNote)) {
                        is YaanResult.Success -> {
                            activeNote = updatedNote
                            _state.update { current ->
                                val unchanged = current.title == snapshot.title && current.content == snapshot.content
                                current.copy(
                                    isDirty = !unchanged,
                                    saveState = NoteSaveState.Saved(noteId = updatedNote.id, savedAt = now),
                                )
                            }
                        }
                        is YaanResult.Failure -> {
                            _state.update {
                                it.copy(
                                    isDirty = true,
                                    saveState = NoteSaveState.Error(result.error.message),
                                )
                            }
                        }
                    }
                }
        }
    }

    private fun emitDraft() {
        val note = activeNote ?: return
        val current = _state.value
        draftFlow.tryEmit(DraftSnapshot(note = note, title = current.title, content = current.content))
    }

    override fun onCleared() {
        closeEditor()
        super.onCleared()
    }

    companion object {
        const val DEFAULT_AUTOSAVE_DEBOUNCE_MS: Long = 500L
    }
}
