package com.yaan.core.data.cache

import com.yaan.core.domain.model.Note
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.Instant
import kotlin.test.Test
import kotlin.test.assertEquals

class LruNoteCacheEvictionListenerTest {

    private fun note(id: String) = Note(
        id = id,
        title = "Note $id",
        contentCiphertext = "Body $id",
        createdAt = Instant.fromEpochMilliseconds(1000L),
        updatedAt = Instant.fromEpochMilliseconds(1000L)
    )

    @Test
    fun testListenerInvokedOnCapacityOverflowAndExplicitInvalidationAndClear() = runTest {
        val events = mutableListOf<Triple<String, String, EvictionReason>>()
        val listener = CacheEvictionListener<String, Note> { key, value, reason ->
            events.add(Triple(key, value.id, reason))
        }
        val cache = LruNoteCache(capacity = 2, evictionListener = listener)

        cache.put(note("n1"))
        cache.put(note("n2"))
        cache.put(note("n3")) // capacity overflow -> evicts n1

        assertEquals(listOf(Triple("n1", "n1", EvictionReason.CAPACITY)), events)

        cache.invalidate("n2")
        assertEquals(Triple("n2", "n2", EvictionReason.EXPLICIT_INVALIDATION), events[1])

        cache.clear()
        assertEquals(Triple("n3", "n3", EvictionReason.CLEARED), events[2])
        assertEquals(3, events.size)
    }
}
