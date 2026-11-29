package com.yaan.feature.notes.export

import com.yaan.core.domain.model.Note
import com.yaan.core.domain.model.VaultTag
import kotlinx.datetime.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SingleNoteMarkdownExporterTest {

    @Test
    fun `exports Note to valid YAML frontmatter preserving markdown body and sanitized filename`() {
        val exporter = SingleNoteMarkdownExporter()
        val created = Instant.parse("2026-11-28T10:15:30Z")
        val updated = Instant.parse("2026-11-29T12:00:00Z")
        val body = """
            # Architecture Review

            - Offline-first CRDT layer
            - Zero cloud plaintext exposure

            ```kotlin
            fun sync() = Unit
            ```
        """.trimIndent()

        val note = Note(
            id = "n-export-1",
            title = "Q4 Sync: \"Core\" / Architecture Review?",
            contentCiphertext = body,
            tags = listOf(VaultTag("architecture"), VaultTag("e2ee")),
            isPinned = true,
            createdAt = created,
            updatedAt = updated
        )

        val exported = exporter.export(note)

        assertTrue(exported.filename.endsWith(".md"))
        assertFalse(exported.filename.contains('/'))
        assertFalse(exported.filename.contains('?'))
        assertFalse(exported.filename.contains(':'))
        assertEquals("q4-sync-core-architecture-review.md", exported.filename)

        assertTrue(exported.content.startsWith("---\n"))
        assertTrue(exported.content.contains("id: \"n-export-1\""))
        assertTrue(exported.content.contains("created_at: 2026-11-28T10:15:30Z"))
        assertTrue(exported.content.contains("updated_at: 2026-11-29T12:00:00Z"))
        assertTrue(exported.content.contains("pinned: true"))
        assertTrue(exported.content.contains("  - architecture\n"))
        assertTrue(exported.content.contains("  - e2ee\n"))
        assertTrue(exported.content.contains(body))
    }

    @Test
    fun `sanitizes blank titles using fallback note id and handles tagless notes`() {
        val exporter = SingleNoteMarkdownExporter()
        val note = Note(
            id = "note_42",
            title = "///:::***",
            contentCiphertext = "Plain body"
        )

        val exported = exporter.export(note)
        assertEquals("note_42.md", exported.filename)
        assertTrue(exported.content.contains("tags: []"))
        assertTrue(exported.content.endsWith("\nPlain body\n"))
    }
}
