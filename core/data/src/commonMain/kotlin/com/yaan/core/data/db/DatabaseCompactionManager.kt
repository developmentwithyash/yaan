package com.yaan.core.data.db

import app.cash.sqldelight.db.SqlDriver
import com.yaan.core.common.dispatcher.CoroutineDispatchers
import com.yaan.core.common.result.YaanError
import com.yaan.core.common.result.YaanResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withContext

data class CompactionReport(
    val optimized: Boolean,
    val vacuumExecuted: Boolean,
)

/**
 * SQLite database compaction and index maintenance service (Issue #101).
 */
class DatabaseCompactionManager(
    private val driver: SqlDriver,
    private val dispatchers: CoroutineDispatchers,
    val deletedRowsThreshold: Int = DEFAULT_DELETED_ROWS_THRESHOLD,
) {
    init {
        require(deletedRowsThreshold >= 0) { "deletedRowsThreshold must be >= 0" }
    }

    suspend fun optimizeAndCompactIfNeeded(
        deletedRowsSinceLastRun: Int = 0,
        forceVacuum: Boolean = false,
    ): YaanResult<CompactionReport> = withContext(dispatchers.io) {
        try {
            driver.execute(null, "PRAGMA optimize;", 0)
            val shouldVacuum = forceVacuum || deletedRowsSinceLastRun >= deletedRowsThreshold
            if (shouldVacuum) {
                driver.execute(null, "VACUUM;", 0)
            }
            YaanResult.Success(
                CompactionReport(
                    optimized = true,
                    vacuumExecuted = shouldVacuum
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            YaanResult.Failure(
                YaanError.StorageError("Database compaction failed: ${e.message}", e)
            )
        }
    }

    companion object {
        const val DEFAULT_DELETED_ROWS_THRESHOLD = 50
    }
}
