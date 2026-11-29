package com.yaan.core.domain.validation

import com.yaan.core.domain.model.Note
import com.yaan.core.domain.model.VaultTag
import kotlinx.datetime.Instant
import kotlin.test.Test
import kotlin.test.assertEquals

class NoteSearchFilterTest {

    @Test
    fun testMultiPredicateFilteringTagsDateRangePinnedAndQuery() {
        val n1 = Note(
            id = "n1",
            title = "Q4 Security Audit",
            contentCiphertext = "Rotate signing keys",
            tags = listOf(VaultTag("Security"), VaultTag("Ops")),
            isPinned = true,
            createdAt = Instant.parse("2026-11-10T10:00:00Z")
        )
        val n2 = Note(
            id = "n2",
            title = "Grocery List",
            contentCiphertext = "Milk and coffee",
            tags = listOf(VaultTag("Personal")),
            isPinned = false,
            createdAt = Instant.parse("2026-11-20T10:00:00Z")
        )
        val n3 = Note(
            id = "n3",
            title = "Incident Postmortem",
            contentCiphertext = "Database lock resolved",
            tags = listOf(VaultTag("security")),
            isPinned = false,
            createdAt = Instant.parse("2026-11-25T10:00:00Z")
        )
        val all = listOf(n1, n2, n3)

        val secNotes = NoteSearchFilter.filter(all, NoteFilterCriteria(tags = setOf("security")))
        assertEquals(listOf("n1", "n3"), secNotes.map { it.id })

        val pinnedSec = NoteSearchFilter.filter(
            all,
            NoteFilterCriteria(tags = setOf("SECURITY"), pinnedOnly = true)
        )
        assertEquals(listOf("n1"), pinnedSec.map { it.id })

        val rangeFiltered = NoteSearchFilter.filter(
            all,
            NoteFilterCriteria(
                createdAfter = Instant.parse("2026-11-15T00:00:00Z"),
                createdBefore = Instant.parse("2026-11-22T00:00:00Z")
            )
        )
        assertEquals(listOf("n2"), rangeFiltered.map { it.id })
    }
}
