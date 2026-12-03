package com.yaan.core.data.db

import app.cash.sqldelight.Transacter
import app.cash.sqldelight.TransactionWithReturn
import com.yaan.core.common.logging.YaanLogger
import kotlinx.coroutines.CancellationException
import kotlin.time.TimeSource

/**
 * Metric record describing a single SQLDelight transaction execution (#166).
 */
data class TransactionMetricEvent(
    val operationName: String,
    val durationMs: Long,
    val committed: Boolean,
    val errorMessage: String? = null,
)

/**
 * Aggregated snapshot of SQLDelight transaction latencies and rollback frequencies (#166).
 */
data class TransactionMetricsSnapshot(
    val totalTransactions: Long,
    val committedCount: Long,
    val rollbackCount: Long,
    val totalDurationMs: Long,
    val maxDurationMs: Long,
    val recentEvents: List<TransactionMetricEvent>,
) {
    val rollbackRate: Double
        get() = if (totalTransactions == 0L) 0.0 else rollbackCount.toDouble() / totalTransactions.toDouble()

    val averageDurationMs: Double
        get() = if (totalTransactions == 0L) 0.0 else totalDurationMs.toDouble() / totalTransactions.toDouble()
}

/**
 * Listener notified when a SQLDelight transaction commits or rolls back, capturing latency and failure cause (#166).
 */
interface TransactionMetricsListener {
    fun onTransactionCommitted(event: TransactionMetricEvent)
    fun onTransactionRolledBack(event: TransactionMetricEvent, cause: Throwable)
}

/**
 * Thread-safe, bounded in-memory [TransactionMetricsListener] tracking latency and rollback frequency (#166).
 */
class InMemoryTransactionMetricsListener(
    val maxRetainedEvents: Int = DEFAULT_MAX_RETAINED_EVENTS,
    private val slowTransactionWarnThresholdMs: Long = DEFAULT_SLOW_THRESHOLD_MS,
) : TransactionMetricsListener {

    init {
        require(maxRetainedEvents > 0) { "maxRetainedEvents must be positive, was $maxRetainedEvents" }
        require(slowTransactionWarnThresholdMs >= 0L) {
            "slowTransactionWarnThresholdMs must be non-negative, was $slowTransactionWarnThresholdMs"
        }
    }

    private val lock = MetricsLock()
    private val events = ArrayDeque<TransactionMetricEvent>()
    private var totalTransactions: Long = 0L
    private var committedCount: Long = 0L
    private var rollbackCount: Long = 0L
    private var totalDurationMs: Long = 0L
    private var maxDurationMs: Long = 0L

    override fun onTransactionCommitted(event: TransactionMetricEvent) {
        recordEvent(event)
        if (event.durationMs >= slowTransactionWarnThresholdMs) {
            YaanLogger.w("SQLDelightTx") {
                "Slow SQLite transaction '${event.operationName}' committed in ${event.durationMs}ms"
            }
        }
    }

    override fun onTransactionRolledBack(event: TransactionMetricEvent, cause: Throwable) {
        recordEvent(event)
        YaanLogger.e("SQLDelightTx", cause) {
            "SQLite transaction '${event.operationName}' rolled back after ${event.durationMs}ms: ${event.errorMessage}"
        }
    }

    fun snapshot(): TransactionMetricsSnapshot = lock.withLock {
        TransactionMetricsSnapshot(
            totalTransactions = totalTransactions,
            committedCount = committedCount,
            rollbackCount = rollbackCount,
            totalDurationMs = totalDurationMs,
            maxDurationMs = maxDurationMs,
            recentEvents = events.toList(),
        )
    }

    fun reset() = lock.withLock {
        events.clear()
        totalTransactions = 0L
        committedCount = 0L
        rollbackCount = 0L
        totalDurationMs = 0L
        maxDurationMs = 0L
    }

    private fun recordEvent(event: TransactionMetricEvent) {
        val safeDuration = event.durationMs.coerceAtLeast(0L)
        lock.withLock {
            totalTransactions++
            if (event.committed) committedCount++ else rollbackCount++
            totalDurationMs += safeDuration
            if (safeDuration > maxDurationMs) {
                maxDurationMs = safeDuration
            }
            if (events.size >= maxRetainedEvents) {
                events.removeFirst()
            }
            events.addLast(event.copy(durationMs = safeDuration))
        }
    }

    companion object {
        const val DEFAULT_MAX_RETAINED_EVENTS: Int = 100
        const val DEFAULT_SLOW_THRESHOLD_MS: Long = 100L
    }
}

/**
 * Executes a SQLDelight [Transacter.transactionWithResult] block while measuring execution duration
 * and emitting commit or rollback metrics to [listener].
 */
inline fun <R> Transacter.transactionWithMetrics(
    listener: TransactionMetricsListener?,
    operationName: String,
    timeSource: TimeSource = TimeSource.Monotonic,
    noEnclosing: Boolean = false,
    crossinline body: TransactionWithReturn<R>.() -> R,
): R {
    val startMark = timeSource.markNow()
    return try {
        val result = transactionWithResult(noEnclosing = noEnclosing) {
            body()
        }
        val elapsedMs = startMark.elapsedNow().inWholeMilliseconds
        listener?.onTransactionCommitted(
            TransactionMetricEvent(
                operationName = operationName,
                durationMs = elapsedMs,
                committed = true,
            )
        )
        result
    } catch (e: CancellationException) {
        throw e
    } catch (t: Throwable) {
        val elapsedMs = startMark.elapsedNow().inWholeMilliseconds
        listener?.onTransactionRolledBack(
            event = TransactionMetricEvent(
                operationName = operationName,
                durationMs = elapsedMs,
                committed = false,
                errorMessage = t.message ?: t::class.simpleName,
            ),
            cause = t,
        )
        throw t
    }
}
