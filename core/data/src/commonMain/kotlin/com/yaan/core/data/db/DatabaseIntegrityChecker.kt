package com.yaan.core.data.db

import app.cash.sqldelight.db.QueryResult
import app.cash.sqldelight.db.SqlDriver
import com.yaan.core.common.dispatcher.CoroutineDispatchers
import com.yaan.core.common.result.YaanError
import com.yaan.core.common.result.YaanResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withContext

data class IntegrityResult(
    val isHealthy: Boolean,
    val integrityMessages: List<String>,
    val foreignKeyViolations: Int,
)

/**
 * Verifies SQLite B-tree/page integrity and foreign key consistency upon startup or maintenance (Issue #122).
 */
class DatabaseIntegrityChecker(
    private val driver: SqlDriver,
    private val dispatchers: CoroutineDispatchers,
) {
    suspend fun check(): YaanResult<IntegrityResult> = withContext(dispatchers.io) {
        try {
            val integrityMessages = driver.executeQuery(
                identifier = null,
                sql = "PRAGMA integrity_check;",
                mapper = { cursor ->
                    val rows = mutableListOf<String>()
                    while (cursor.next().value) {
                        rows.add(cursor.getString(0).orEmpty())
                    }
                    QueryResult.Value(rows)
                },
                parameters = 0
            ).value

            val fkViolations = driver.executeQuery(
                identifier = null,
                sql = "PRAGMA foreign_key_check;",
                mapper = { cursor ->
                    var count = 0
                    while (cursor.next().value) {
                        count++
                    }
                    QueryResult.Value(count)
                },
                parameters = 0
            ).value

            val integrityOk = integrityMessages.isNotEmpty() &&
                integrityMessages.all { it.equals("ok", ignoreCase = true) }
            YaanResult.Success(
                IntegrityResult(
                    isHealthy = integrityOk && fkViolations == 0,
                    integrityMessages = integrityMessages,
                    foreignKeyViolations = fkViolations
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            YaanResult.Failure(
                YaanError.StorageError("Database integrity check failed: ${e.message}", e)
            )
        }
    }
}
