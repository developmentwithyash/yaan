package com.yaan.core.data.db

import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.yaan.core.common.dispatcher.TestCoroutineDispatchers
import com.yaan.core.common.result.YaanResult
import com.yaan.core.data.repository.SqlDelightNoteRepository
import com.yaan.core.domain.model.Note
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.TestTimeSource

class TransactionMetricsListenerTest {

    private fun createInMemoryDatabase(): Pair<JdbcSqliteDriver, YaanDatabase> {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        YaanDatabase.Schema.create(driver)
        return driver to YaanDatabase(driver)
    }

    @Test
    fun `records committed transaction metrics and monotonic latency`() {
        val (_, db) = createInMemoryDatabase()
        val timeSource = TestTimeSource()
        val listener = InMemoryTransactionMetricsListener()

        val result = db.transactionWithMetrics(
            listener = listener,
            operationName = "seed_note",
            timeSource = timeSource,
        ) {
            timeSource += 42.milliseconds
            db.yaanDatabaseQueries.insertNote(
                id = "tx_ok_1",
                title = "Committed",
                content = "Body",
                tag = "Work",
                is_pinned = false,
                is_encrypted = false,
                audio_duration = null,
                created_at = 1_000L,
                updated_at = 1_000L,
            )
            "inserted"
        }

        assertEquals("inserted", result)
        val snapshot = listener.snapshot()
        assertEquals(1L, snapshot.totalTransactions)
        assertEquals(1L, snapshot.committedCount)
        assertEquals(0L, snapshot.rollbackCount)
        assertEquals(0.0, snapshot.rollbackRate)
        assertEquals(42L, snapshot.totalDurationMs)
        assertEquals(42L, snapshot.maxDurationMs)
        assertEquals(42.0, snapshot.averageDurationMs)
        assertEquals(1, snapshot.recentEvents.size)
        assertTrue(snapshot.recentEvents.single().committed)
        assertEquals("seed_note", snapshot.recentEvents.single().operationName)
    }

    @Test
    fun `emits rollback metric and increments rollback frequency on simulated database failure`() = runTest {
        val (driver, db) = createInMemoryDatabase()
        val listener = InMemoryTransactionMetricsListener()
        val repo = SqlDelightNoteRepository(
            database = db,
            dispatchers = TestCoroutineDispatchers(),
            transactionMetricsListener = listener,
        )

        // First batch succeeds
        val okBatch = listOf(
            Note(
                id = "ok_1",
                title = "Healthy Note",
                contentCiphertext = "Valid",
                createdAt = Instant.fromEpochMilliseconds(1_000L),
                updatedAt = Instant.fromEpochMilliseconds(1_000L),
            )
        )
        assertTrue(repo.upsertNotesBatch(okBatch) is YaanResult.Success)

        // Install SQLite trigger simulating mid-transaction disk/constraint abort
        driver.execute(
            identifier = null,
            sql = """
                CREATE TRIGGER abort_poison_tx
                BEFORE INSERT ON noteEntity
                WHEN NEW.id = 'poison_tx'
                BEGIN
                    SELECT RAISE(ABORT, 'Simulated SQLite I/O failure');
                END;
            """.trimIndent(),
            parameters = 0,
        )

        val failingBatch = listOf(
            Note(
                id = "ok_2",
                title = "Should Roll Back",
                contentCiphertext = "Rolled back",
                createdAt = Instant.fromEpochMilliseconds(2_000L),
                updatedAt = Instant.fromEpochMilliseconds(2_000L),
            ),
            Note(
                id = "poison_tx",
                title = "Poison",
                contentCiphertext = "Boom",
                createdAt = Instant.fromEpochMilliseconds(2_000L),
                updatedAt = Instant.fromEpochMilliseconds(2_000L),
            ),
        )

        val failureResult = repo.upsertNotesBatch(failingBatch)
        assertTrue(failureResult is YaanResult.Failure)

        // Ensure SQLite rolled back ok_2 completely
        val notes = (repo.getNotes() as YaanResult.Success).data
        assertEquals(listOf("ok_1"), notes.map { it.id })

        val snapshot = listener.snapshot()
        assertEquals(2L, snapshot.totalTransactions)
        assertEquals(1L, snapshot.committedCount)
        assertEquals(1L, snapshot.rollbackCount)
        assertEquals(0.5, snapshot.rollbackRate)
        assertEquals(2, snapshot.recentEvents.size)

        val rollbackEvent = snapshot.recentEvents.last()
        assertFalse(rollbackEvent.committed)
        assertEquals("notes.upsertBatch", rollbackEvent.operationName)
        assertNotNull(rollbackEvent.errorMessage)
        assertTrue(rollbackEvent.durationMs >= 0L)
    }

    @Test
    fun `rethrows exception from transactionWithMetrics and tracks bottleneck max duration`() {
        val (_, db) = createInMemoryDatabase()
        val timeSource = TestTimeSource()
        val listener = InMemoryTransactionMetricsListener(maxRetainedEvents = 2)

        assertFailsWith<IllegalStateException> {
            db.transactionWithMetrics(
                listener = listener,
                operationName = "failing_op",
                timeSource = timeSource,
            ) {
                timeSource += 125.milliseconds
                throw IllegalStateException("disk full")
            }
        }

        // Subsequent fast commit to verify maxDurationMs and bounded event retention
        db.transactionWithMetrics(listener, "fast_op_1", timeSource) {
            timeSource += 10.milliseconds
        }
        db.transactionWithMetrics(listener, "fast_op_2", timeSource) {
            timeSource += 15.milliseconds
        }

        val snapshot = listener.snapshot()
        assertEquals(3L, snapshot.totalTransactions)
        assertEquals(2L, snapshot.committedCount)
        assertEquals(1L, snapshot.rollbackCount)
        assertEquals(125L, snapshot.maxDurationMs)
        assertEquals(150L, snapshot.totalDurationMs)
        assertEquals(listOf("fast_op_1", "fast_op_2"), snapshot.recentEvents.map { it.operationName })
    }
}
