package com.yaan.core.data.repository

import com.yaan.core.common.datetime.nowInstant
import com.yaan.core.domain.model.Note
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class NotePinnedSortingTest {

    @Test
    fun observeNotesEmitsPinnedNotesFirstThenOrderedByUpdatedAtDescending() = runTest {
        val repo = InMemoryNoteRepository()

        val oldPinned = Note(
            id = "n_pinned_old",
            title = "Pinned Old",
            contentCiphertext = "Pinned Content",
            isPinned = true,
            createdAt = Instant.parse("2026-11-01T10:00:00Z"),
            updatedAt = Instant.parse("2026-11-02T10:00:00Z")
        )
        val newPinned = Note(
            id = "n_pinned_new",
            title = "Pinned New",
            contentCiphertext = "Pinned Content New",
            isPinned = true,
            createdAt = Instant.parse("2026-11-05T10:00:00Z"),
            updatedAt = Instant.parse("2026-11-06T10:00:00Z")
        )
        val veryRecentUnpinned = Note(
            id = "n_unpinned_recent",
            title = "Unpinned Very Recent",
            contentCiphertext = "Recent content",
            isPinned = false,
            createdAt = Instant.parse("2026-11-20T10:00:00Z"),
            updatedAt = Instant.parse("2026-11-20T12:00:00Z")
        )
        val oldUnpinned = Note(
            id = "n_unpinned_old",
            title = "Unpinned Old",
            contentCiphertext = "Old content",
            isPinned = false,
            createdAt = Instant.parse("2026-11-01T08:00:00Z"),
            updatedAt = Instant.parse("2026-11-01T09:00:00Z")
        )

        // Insert in random order
        repo.upsertNote(veryRecentUnpinned)
        repo.upsertNote(oldPinned)
        repo.upsertNote(oldUnpinned)
        repo.upsertNote(newPinned)

        val observed = repo.observeNotes().first()
        assertEquals(4, observed.size)

        // Pinned notes must be first, ordered by updatedAt DESC: newPinned, oldPinned
        // Followed by unpinned notes ordered by updatedAt DESC: veryRecentUnpinned, oldUnpinned
        assertEquals("n_pinned_new", observed[0].id)
        assertEquals("n_pinned_old", observed[1].id)
        assertEquals("n_unpinned_recent", observed[2].id)
        assertEquals("n_unpinned_old", observed[3].id)
    }

    @Test
    fun togglePinnedFlipsStateAndReordersObservedFlow() = runTest {
        val repo = InMemoryNoteRepository()

        val noteA = Note(
            id = "note_a",
            title = "Note A",
            contentCiphertext = "Content A",
            isPinned = false,
            updatedAt = Instant.parse("2026-11-10T10:00:00Z")
        )
        val noteB = Note(
            id = "note_b",
            title = "Note B",
            contentCiphertext = "Content B",
            isPinned = false,
            updatedAt = Instant.parse("2026-11-11T10:00:00Z")
        )

        repo.upsertNote(noteA)
        repo.upsertNote(noteB)

        // Initially: noteB (newer), then noteA
        var current = repo.observeNotes().first()
        assertEquals("note_b", current[0].id)
        assertEquals("note_a", current[1].id)

        // Toggle Note A to pinned -> Note A must bubble to top
        val toggleResult = repo.togglePinned("note_a")
        assertTrue(toggleResult.isSuccess)
        val toggledNoteA = (toggleResult as com.yaan.core.common.result.YaanResult.Success<Note>).data
        assertTrue(toggledNoteA.isPinned)

        current = repo.observeNotes().first()
        assertEquals("note_a", current[0].id, "Pinned Note A must now be first")
        assertEquals("note_b", current[1].id)

        // Toggle Note A back to unpinned
        val toggleBackResult = repo.togglePinned("note_a")
        assertTrue(toggleBackResult.isSuccess)
        val toggledBackNoteA = (toggleBackResult as com.yaan.core.common.result.YaanResult.Success<Note>).data
        assertFalse(toggledBackNoteA.isPinned)
    }
}
