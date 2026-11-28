package com.yaan.core.data.cache

import com.yaan.core.domain.model.Note
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LruNoteCacheTest {

    private fun sampleNote(id: String, title: String = "Note $id") = Note(
        id = id,
        title = title,
        contentCiphertext = "Content for $id",
        createdAt = Instant.fromEpochMilliseconds(1_000L),
        updatedAt = Instant.fromEpochMilliseconds(1_000L)
    )

    @Test
    fun `rejects non-positive cache capacity`() {
        assertFailsWith<IllegalArgumentException> {
            LruNoteCache(capacity = 0)
        }
        assertFailsWith<IllegalArgumentException> {
            LruNoteCache(capacity = -5)
        }
    }

    @Test
    fun `evicts least recently used entry when capacity is exceeded`() = runTest {
        val cache = LruNoteCache(capacity = 3)

        cache.put(sampleNote("n1"))
        cache.put(sampleNote("n2"))
        cache.put(sampleNote("n3"))

        // Access n1 so n2 becomes the least recently used
        val hit = cache.get("n1")
        assertEquals("n1", hit?.id)

        // Insert n4 -> n2 must be evicted
        cache.put(sampleNote("n4"))

        assertNull(cache.get("n2"))
        assertEquals("n1", cache.get("n1")?.id)
        assertEquals("n3", cache.get("n3")?.id)
        assertEquals("n4", cache.get("n4")?.id)

        val metrics = cache.metrics()
        assertEquals(4L, metrics.hits)
        assertEquals(1L, metrics.misses)
        assertEquals(1L, metrics.evictions)
        assertEquals(3, metrics.size)
        assertEquals(3, metrics.capacity)
    }

    @Test
    fun `invalidate removes entry without counting as eviction`() = runTest {
        val cache = LruNoteCache(capacity = 10)
        cache.put(sampleNote("n1"))
        cache.put(sampleNote("n2"))

        cache.invalidate("n1")

        assertNull(cache.get("n1"))
        assertEquals("n2", cache.get("n2")?.id)

        val metrics = cache.metrics()
        assertEquals(1L, metrics.hits)
        assertEquals(1L, metrics.misses)
        assertEquals(0L, metrics.evictions)
        assertEquals(1, metrics.size)
    }

    @Test
    fun `handles concurrent reads and writes safely`() = runTest {
        val cache = LruNoteCache(capacity = 20)

        val jobs = (1..50).map { idx ->
            async {
                val id = "concurrent_${idx % 25}"
                cache.put(sampleNote(id))
                cache.get(id)
            }
        }
        jobs.awaitAll()

        val metrics = cache.metrics()
        assertTrue(metrics.size <= 20)
        assertEquals(50L, metrics.hits + metrics.misses)
    }
}
