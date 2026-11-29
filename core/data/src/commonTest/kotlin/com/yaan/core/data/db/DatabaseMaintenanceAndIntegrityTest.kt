package com.yaan.core.data.db

import app.cash.sqldelight.db.QueryResult
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.yaan.core.common.dispatcher.TestCoroutineDispatchers
import com.yaan.core.common.result.YaanResult
import com.yaan.core.data.repository.SqlDelightNoteRepository
import com.yaan.core.domain.model.Note
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class DatabaseMaintenanceAndIntegrityTest {

    @Test
    fun testDatabaseIntegrityCheckerDetectsHealthyAndCorruptForeignKeySchemas() = runTest {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        DatabaseDriverFactoryHelper.enableForeignKeys(driver)
        YaanDatabase.Schema.create(driver)

        val checker = DatabaseIntegrityChecker(driver, TestCoroutineDispatchers())
        val healthyResult = checker.check()
        assertTrue(healthyResult is YaanResult.Success)
        assertTrue(healthyResult.data.isHealthy)
        assertEquals(0, healthyResult.data.foreignKeyViolations)
        assertEquals(listOf("ok"), healthyResult.data.integrityMessages)

        // Create child table referencing missing parent while FK enforcement temporarily off, then enable & check
        driver.execute(null, "PRAGMA foreign_keys = OFF;", 0)
        driver.execute(null, "CREATE TABLE parent_tbl(id TEXT PRIMARY KEY);", 0)
        driver.execute(null, "CREATE TABLE child_tbl(id TEXT PRIMARY KEY, parent_id TEXT REFERENCES parent_tbl(id));", 0)
        driver.execute(null, "INSERT INTO child_tbl(id, parent_id) VALUES ('c1', 'missing_parent');", 0)
        driver.execute(null, "PRAGMA foreign_keys = ON;", 0)

        val brokenResult = checker.check()
        assertTrue(brokenResult is YaanResult.Success)
        assertFalse(brokenResult.data.isHealthy)
        assertTrue(brokenResult.data.foreignKeyViolations >= 1)
    }

    @Test
    fun testCompactionManagerAndNoteRepositoryMaintenanceRunVacuumReindexAndClearCache() = runTest {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        YaanDatabase.Schema.create(driver)
        val database = YaanDatabase(driver)
        val dispatchers = TestCoroutineDispatchers()
        val compaction = DatabaseCompactionManager(driver, dispatchers, deletedRowsThreshold = 2)

        val optReport = compaction.optimizeAndCompactIfNeeded(deletedRowsSinceLastRun = 1)
        assertTrue(optReport is YaanResult.Success)
        assertTrue(optReport.data.optimized)
        assertFalse(optReport.data.vacuumExecuted)

        val vacuumReport = compaction.optimizeAndCompactIfNeeded(deletedRowsSinceLastRun = 3)
        assertTrue(vacuumReport is YaanResult.Success)
        assertTrue(vacuumReport.data.optimized)
        assertTrue(vacuumReport.data.vacuumExecuted)

        val repo = SqlDelightNoteRepository(database, dispatchers, driver = driver)
        val note = Note(id = "n_maint", title = "Maintenance", contentCiphertext = "Body")
        repo.upsertNote(note)
        repo.getNoteById("n_maint") // populates cache
        assertEquals(1, repo.cacheMetrics().size)

        val maintResult = repo.performMaintenance()
        assertTrue(maintResult is YaanResult.Success)
        assertEquals(0, repo.cacheMetrics().size)

        val fkStatus = driver.executeQuery(
            identifier = null,
            sql = "PRAGMA foreign_keys;",
            mapper = { cursor ->
                QueryResult.Value(if (cursor.next().value) cursor.getLong(0) else null)
            },
            parameters = 0
        ).value
        // After enabling FKs via helper
        DatabaseDriverFactoryHelper.enableForeignKeys(driver)
        val enabledFk = driver.executeQuery(
            identifier = null,
            sql = "PRAGMA foreign_keys;",
            mapper = { cursor ->
                QueryResult.Value(if (cursor.next().value) cursor.getLong(0) else null)
            },
            parameters = 0
        ).value
        assertEquals(1L, enabledFk ?: fkStatus)
    }
}
