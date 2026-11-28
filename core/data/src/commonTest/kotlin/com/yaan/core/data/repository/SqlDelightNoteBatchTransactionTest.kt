package com.yaan.core.data.repository

import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.yaan.core.common.dispatcher.CoroutineDispatchers
import com.yaan.core.common.result.YaanResult
import com.yaan.core.data.crypto.AesGcmYaanCipher
import com.yaan.core.data.crypto.InMemoryVaultKeyManager
import com.yaan.core.data.db.YaanDatabase
import com.yaan.core.domain.model.Note
import com.yaan.core.domain.model.VaultTag
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SqlDelightNoteBatchTransactionTest {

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
    fun `upsertNotesBatch persists encrypted notes atomically`() = runTest {
        val (_, db) = createTestDriverAndDb()
        val repository = SqlDelightNoteRepository(
            database = db,
            dispatchers = testDispatchers,
            cipher = AesGcmYaanCipher(),
            keyManager = InMemoryVaultKeyManager()
        )

        val batch = (1..5).map { idx ->
            Note(
                id = "batch_note_$idx",
                title = "Batch Note $idx",
                contentCiphertext = "Secret payload #$idx",
                tags = listOf(VaultTag("Import")),
                isPinned = (idx == 1),
                createdAt = Instant.fromEpochMilliseconds(idx * 1000L),
                updatedAt = Instant.fromEpochMilliseconds(idx * 1000L)
            )
        }

        val result = repository.upsertNotesBatch(batch)
        assertTrue(result.isSuccess)

        val stored = repository.getNotes()
        assertTrue(stored.isSuccess)
        assertEquals(5, (stored as YaanResult.Success).data.size)
        assertEquals("Secret payload #3", stored.data.first { it.id == "batch_note_3" }.contentCiphertext)
    }

    @Test
    fun `upsertNotesBatch with empty list succeeds as no-op`() = runTest {
        val (_, db) = createTestDriverAndDb()
        val repository = SqlDelightNoteRepository(database = db, dispatchers = testDispatchers)

        val result = repository.upsertNotesBatch(emptyList<Note>())
        assertTrue(result.isSuccess)

        val notes = repository.getNotes()
        assertTrue(notes.isSuccess)
        assertTrue((notes as YaanResult.Success).data.isEmpty())
    }

    @Test
    fun `upsertNotesBatch rolls back entire transaction on SQLite partial failure`() = runTest {
        val (driver, db) = createTestDriverAndDb()
        val repository = SqlDelightNoteRepository(database = db, dispatchers = testDispatchers)

        val baseline = Note(
            id = "baseline_note",
            title = "Existing Note",
            contentCiphertext = "Must remain untouched",
            createdAt = Instant.fromEpochMilliseconds(500L),
            updatedAt = Instant.fromEpochMilliseconds(500L)
        )
        assertTrue(repository.upsertNote(baseline) is YaanResult.Success)

        // Simulate a mid-batch SQLite constraint/trigger failure on the second item
        driver.execute(
            identifier = null,
            sql = """
                CREATE TRIGGER abort_corrupted_note
                BEFORE INSERT ON noteEntity
                WHEN NEW.id = 'poison_note'
                BEGIN
                    SELECT RAISE(ABORT, 'Simulated SQLite write failure');
                END;
            """.trimIndent(),
            parameters = 0
        )

        val partialFailureBatch = listOf(
            Note(id = "batch_ok_1", title = "First", contentCiphertext = "Should roll back"),
            Note(id = "poison_note", title = "Failing", contentCiphertext = "Triggers abort"),
            Note(id = "batch_ok_3", title = "Third", contentCiphertext = "Never reached")
        )

        val result = repository.upsertNotesBatch(partialFailureBatch)
        assertTrue(result is YaanResult.Failure, "Expected batch failure when SQLite aborts mid-transaction")

        val allNotes = (repository.getNotes() as YaanResult.Success).data
        assertEquals(1, allNotes.size, "Transaction rollback must prevent partial commits")
        assertEquals("baseline_note", allNotes.single().id)
        assertNull((repository.getNoteById("batch_ok_1") as YaanResult.Success).data)
    }

    @Test
    fun `upsertNotesBatch rolls back when note validation fails mid-batch`() = runTest {
        val (_, db) = createTestDriverAndDb()
        val repository = SqlDelightNoteRepository(database = db, dispatchers = testDispatchers)

        val batchWithBlankId = listOf(
            Note(id = "valid_before_fail", title = "Valid", contentCiphertext = "Should roll back"),
            Note(id = "   ", title = "Invalid", contentCiphertext = "Blank ID must fail")
        )

        val result = repository.upsertNotesBatch(batchWithBlankId)
        assertTrue(result is YaanResult.Failure)

        val allNotes = (repository.getNotes() as YaanResult.Success).data
        assertTrue(allNotes.isEmpty(), "Blank ID failure mid-batch must roll back prior inserts")
    }

    @Test
    fun `inMemoryNoteRepository upsertNotesBatch rolls back on validation failure`() = runTest {
        val repository = InMemoryNoteRepository()
        repository.upsertNote(Note(id = "existing", title = "Keep", contentCiphertext = "Keep"))

        val failingBatch = listOf(
            Note(id = "mem_1", title = "Mem 1", contentCiphertext = "Should roll back"),
            Note(id = "", title = "Bad", contentCiphertext = "Empty id")
        )

        val failureResult = repository.upsertNotesBatch(failingBatch)
        assertTrue(failureResult is YaanResult.Failure)

        val notes = (repository.getNotes() as YaanResult.Success).data
        assertEquals(1, notes.size)
        assertEquals("existing", notes.single().id)
    }
}
