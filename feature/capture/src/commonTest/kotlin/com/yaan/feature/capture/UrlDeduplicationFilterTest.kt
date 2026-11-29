package com.yaan.feature.capture

import com.yaan.core.common.result.YaanResult
import com.yaan.core.data.repository.InMemoryNoteRepository
import com.yaan.core.domain.model.Note
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.hours

class UrlDeduplicationFilterTest {

    @Test
    fun `canonicalizeUrl strips trailing slashes tracking query parameters and fragments`() {
        val filter = UrlDeduplicationFilter(InMemoryNoteRepository())

        val a = filter.canonicalizeUrl("HTTPS://Example.COM/blog/post/?utm_source=twitter&utm_medium=social&id=42#top")
        val b = filter.canonicalizeUrl("https://example.com/blog/post?id=42&fbclid=xyz123")

        assertEquals("https://example.com/blog/post?id=42", a)
        assertEquals(a, b)
        assertEquals("https://example.com", filter.canonicalizeUrl("https://example.com///"))
    }

    @Test
    fun `findRecentDuplicate returns existing note within 24 hours and ignores expired captures`() = runTest {
        val repo = InMemoryNoteRepository()
        var now = Instant.fromEpochMilliseconds(1_700_000_000_000L)
        val filter = UrlDeduplicationFilter(repo, clockNow = { now })

        val saved = Note(
            id = "note-url-1",
            title = "Kotlin Conf Notes",
            contentCiphertext = "Read https://kotlinconf.com/talks/?utm_campaign=spring",
            createdAt = now - 2.hours,
            updatedAt = now - 2.hours
        )
        repo.upsertNote(saved)

        val hit = filter.findRecentDuplicate("https://kotlinconf.com/talks/")
        assertNotNull(hit)
        assertEquals("note-url-1", hit.id)

        val result = filter.captureOrReturnExisting("https://kotlinconf.com/talks/?utm_source=hn") {
            error("Should not create duplicate capture inside 24h window")
        }
        assertTrue(result is YaanResult.Success)
        assertTrue(result.data.isDuplicate)
        assertEquals("note-url-1", result.data.note.id)

        // Advance past 24h -> no longer blocks fresh capture
        now = now + 23.hours
        assertNull(filter.findRecentDuplicate("https://kotlinconf.com/talks/"))
    }
}
