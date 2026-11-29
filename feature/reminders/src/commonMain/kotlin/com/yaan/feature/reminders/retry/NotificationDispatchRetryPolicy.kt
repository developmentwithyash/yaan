package com.yaan.feature.reminders.retry

import com.yaan.core.common.logging.YaanLogger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlin.math.pow
import kotlin.math.roundToLong

data class NotificationDispatchFailure(
    val reminderId: String,
    val attemptsUsed: Int,
    val isRecoverable: Boolean,
    val errorType: String,
    val message: String,
    val cause: Throwable? = null,
)

sealed interface NotificationDispatchResult<out T> {
    data class Success<T>(val value: T, val attemptsUsed: Int) : NotificationDispatchResult<T>
    data class Failure(val failure: NotificationDispatchFailure) : NotificationDispatchResult<Nothing>
}

/**
 * Exponential backoff retry coordinator for platform notification and alarm dispatchers.
 * Retries transient OS/binder failures with exponential backoff (default 1s, 2s, 4s) while
 * failing fast on unrecoverable errors such as revoked notification permissions.
 */
class NotificationDispatchRetryPolicy(
    val maxAttempts: Int = DEFAULT_MAX_ATTEMPTS,
    val baseDelayMs: Long = DEFAULT_BASE_DELAY_MS,
    val backoffMultiplier: Double = DEFAULT_BACKOFF_MULTIPLIER,
    val maxDelayMs: Long = DEFAULT_MAX_DELAY_MS,
    private val delayFn: suspend (Long) -> Unit = { delay(it) },
    private val onFailureLogged: (NotificationDispatchFailure) -> Unit = ::defaultStructuredLogger,
) {
    init {
        require(maxAttempts >= 1) { "maxAttempts must be at least 1" }
        require(baseDelayMs >= 0L) { "baseDelayMs must be non-negative" }
        require(backoffMultiplier >= 1.0) { "backoffMultiplier must be >= 1.0" }
        require(maxDelayMs >= baseDelayMs) { "maxDelayMs must be >= baseDelayMs" }
    }

    fun computeBackoffDelayMs(attemptIndex: Int): Long {
        require(attemptIndex >= 0) { "attemptIndex must be non-negative" }
        val scaled = baseDelayMs.toDouble() * backoffMultiplier.pow(attemptIndex.toDouble())
        val rounded = if (scaled >= maxDelayMs.toDouble()) maxDelayMs else scaled.roundToLong()
        return rounded.coerceIn(0L, maxDelayMs)
    }

    suspend fun <T> executeWithRetry(
        reminderId: String,
        isRecoverable: (Throwable) -> Boolean = ::isDefaultRecoverable,
        block: suspend (attempt: Int) -> T,
    ): NotificationDispatchResult<T> {
        var lastFailure: NotificationDispatchFailure? = null

        for (attempt in 0 until maxAttempts) {
            try {
                val result = block(attempt)
                return NotificationDispatchResult.Success(value = result, attemptsUsed = attempt + 1)
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                val recoverable = isRecoverable(t)
                val failure = NotificationDispatchFailure(
                    reminderId = reminderId,
                    attemptsUsed = attempt + 1,
                    isRecoverable = recoverable,
                    errorType = t::class.simpleName ?: "Throwable",
                    message = t.message ?: "Unknown notification dispatch error",
                    cause = t,
                )
                lastFailure = failure
                onFailureLogged(failure)

                if (!recoverable || attempt == maxAttempts - 1) {
                    return NotificationDispatchResult.Failure(failure)
                }

                delayFn(computeBackoffDelayMs(attempt))
            }
        }

        return NotificationDispatchResult.Failure(
            lastFailure ?: NotificationDispatchFailure(
                reminderId = reminderId,
                attemptsUsed = 0,
                isRecoverable = false,
                errorType = "IllegalStateException",
                message = "Retry loop terminated without result",
            )
        )
    }

    companion object {
        const val DEFAULT_MAX_ATTEMPTS = 3
        const val DEFAULT_BASE_DELAY_MS = 1_000L
        const val DEFAULT_BACKOFF_MULTIPLIER = 2.0
        const val DEFAULT_MAX_DELAY_MS = 60_000L
        private const val LOG_TAG = "NotificationDispatchRetry"

        fun isDefaultRecoverable(throwable: Throwable): Boolean {
            return when (throwable) {
                is SecurityException,
                is IllegalArgumentException,
                is IllegalStateException -> false
                else -> true
            }
        }

        private fun defaultStructuredLogger(failure: NotificationDispatchFailure) {
            val summary =
                "reminderId=${failure.reminderId} attempt=${failure.attemptsUsed} " +
                    "recoverable=${failure.isRecoverable} errorType=${failure.errorType} " +
                    "message=${failure.message}"
            if (failure.isRecoverable) {
                YaanLogger.w(LOG_TAG, failure.cause) { summary }
            } else {
                YaanLogger.e(LOG_TAG, failure.cause) { summary }
            }
        }
    }
}
