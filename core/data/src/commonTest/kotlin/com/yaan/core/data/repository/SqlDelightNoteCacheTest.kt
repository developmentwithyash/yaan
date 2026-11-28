package com.yaan.core.data.repository

import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.yaan.core.common.dispatcher.CoroutineDispatchers
import com.yaan.core.common.result.YaanResult
import com.yaan.core.data.cache.LruNoteCache
import com.yaan.core.data.db.YaanDatabase
import com.yaan.core.domain.model.Note
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SqlDelightNoteCacheTest {

    private val testDispatchers = object : CoroutineDispatchers {
        override val main = Dispatchers.Unconfined
        override val io = Dispatchers.Unconfined
        override val default = Dispatchers.Unconfined
        override val unconfined = Dispatchers.Unconfined
    }

    private fun createTestDriverAndDb(): Pair<JdbcSqliteDriver, YaanDatabase> {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        YaanDatabase.Schema.create(driver)
        return driver to YaanDatabase(driver)
    }

    @Test
    fun `getNoteById populates cache on miss and avoids SQLite read on hit`() = runTest {
        val (driver, db) = createTestDriverAndDb()
        val cache = LruNoteCache(capacity = 100)
        val repository = SqlDelightNoteRepository(
            database = db,
            dispatchers = testDispatchers,
            cache = cache
        )

        val note = Note(
            id = "cached_1",
            title = "Cached Title",
            contentCiphertext = "Cached Body",
            createdAt = Instant.fromEpochMilliseconds(1_000L),
            updatedAt = Instant.fromEpochMilliseconds(1_000L)
        )
        assertTrue(repository.upsertNote(note) is YaanResult.Success)

        // First read -> miss, loads from SQLite and populates cache
        val first = repository.getNoteById("cached_1")
        assertTrue(first is YaanResult.Success)
        assertEquals("Cached Title", first.data?.title)
        assertEquals(0L, repository.cacheMetrics().hits)
        assertEquals(1L, repository.cacheMetrics().misses)

        // Mutate SQLite directly behind the repository to prove second read hits in-memory cache
        driver.execute(null, "UPDATE noteEntity SET title = 'Bypassed SQLite Title' WHERE id = 'cached_1'", 0)

        val second = repository.getNoteById("cached_1")
        assertTrue(second is YaanResult.Success)
        assertEquals("Cached Title", second.data?.title)
        assertEquals(1L, repository.cacheMetrics().hits)
        assertEquals(1L, repository.cacheMetrics().misses)
    }

    @Test
    fun `upsertNote and deleteNote invalidate cached entries`() = runTest {
        val (_, db) = createTestDriverAndDb()
        val cache = LruNoteCache(capacity = 100)
        val repository = SqlDelightNoteRepository(
            database = db,
            dispatchers = testDispatchers,
            cache = cache
        )

        val original = Note(
            id = "inv_1",
            title = "Original",
            contentCiphertext = "Body",
            createdAt = Instant.fromEpochMilliseconds(1_000L),
            updatedAt = Instant.fromEpochMilliseconds(1_000L)
        )
        repository.upsertNote(original)
        repository.getNoteById("inv_1") // miss -> caches Original
        assertEquals(1L, repository.cacheMetrics().misses)

        // Upsert invalidates cached entry so next read sees updated title
        repository.upsertNote(original.copy(title = "Updated"))
        val afterUpsert = repository.getNoteById("inv_1")
        assertTrue(afterUpsert is YaanResult.Success)
        assertEquals("Updated", afterUpsert.data?.title)
        assertEquals(2L, repository.cacheMetrics().misses)

        // Delete invalidates cached entry so next read returns null
        repository.deleteNote("inv_1")
        val afterDelete = repository.getNoteById("inv_1")
        assertTrue(afterDelete is YaanResult.Success)
        assertNull(afterDelete.data)
    }

    @Test
    fun `upsertNotesBatch invalidates all updated note ids in cache`() = runTest {
        val (_, db) = createTestDriverAndDb()
        val cache = LruNoteCache(capacity = 100)
        val repository = SqlDelightNoteRepository(
            database = db,
            dispatchers = testDispatchers,
            cache = cache
        )

        val n1 = Note(id = "b1", title = "V1-1", contentCiphertext = "Body 1")
        val n2 = Note(id = "b2", title = "V1-2", contentCiphertext = "Body 2")
        repository.upsertNotesBatch(listOf(n1, n2))

        // Populate cache
        assertEquals("V1-1", (repository.getNoteById("b1") as YaanResult.Success).data?.title)
        assertEquals("V1-2", (repository.getNoteById("b2") as YaanResult.Success).data?.title)
        assertEquals(2, repository.cacheMetrics().size)

        // Batch update invalidates both entries
        repository.upsertNotesBatch(listOf(n1.copy(title = "V2-1"), n2.copy(title = "V2-2")))
        assertEquals("V2-1", (repository.getNoteById("b1") as YaanResult.Success).data?.title)
        assertEquals("V2-2", (repository.getNoteById("b2") as YaanResult.Success).data?.title)
    }
}
