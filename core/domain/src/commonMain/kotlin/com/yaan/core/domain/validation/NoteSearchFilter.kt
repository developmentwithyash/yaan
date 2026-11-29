package com.yaan.core.domain.validation

import com.yaan.core.domain.model.Note
import kotlinx.datetime.Instant

data class NoteFilterCriteria(
    val tags: Set<String> = emptySet(),
    val createdAfter: Instant? = null,
    val createdBefore: Instant? = null,
    val pinnedOnly: Boolean = false,
    val query: String? = null,
)

/**
 * Multi-predicate domain filter for decrypted notes (Issue #118).
 */
object NoteSearchFilter {

    fun filter(notes: List<Note>, criteria: NoteFilterCriteria): List<Note> {
        val normalizedRequiredTags = criteria.tags
            .map { it.trim().removePrefix("#").lowercase() }
            .filter { it.isNotEmpty() }
            .toSet()
        val trimmedQuery = criteria.query?.trim()?.takeIf { it.isNotEmpty() }

        return notes.filter { note ->
            if (criteria.pinnedOnly && !note.isPinned) return@filter false

            if (normalizedRequiredTags.isNotEmpty()) {
                val noteTags = note.tags.map { it.name.trim().removePrefix("#").lowercase() }.toSet()
                if (!normalizedRequiredTags.all { it in noteTags }) return@filter false
            }

            if (criteria.createdAfter != null && note.createdAt < criteria.createdAfter) {
                return@filter false
            }
            if (criteria.createdBefore != null && note.createdAt > criteria.createdBefore) {
                return@filter false
            }

            if (trimmedQuery != null) {
                val matchesTitle = note.title.contains(trimmedQuery, ignoreCase = true)
                val matchesContent = note.contentCiphertext.contains(trimmedQuery, ignoreCase = true)
                val matchesTag = note.tags.any { it.name.contains(trimmedQuery, ignoreCase = true) }
                if (!matchesTitle && !matchesContent && !matchesTag) return@filter false
            }

            true
        }
    }
}
