package com.yaan.core.common.retry

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlin.math.pow
import kotlin.math.roundToLong
import kotlin.random.Random

/**
 * Pure-Kotlin exponential backoff retry configuration with capped jitter (Issue #152).
 */
data class RetryPolicy(
    val maxAttempts: Int = 3,
    val initialDelayMs: Long = 100L,
    val maxDelayMs: Long = 5_000L,
    val backoffMultiplier: Double = 2.0,
    val jitterRatio: Double = 0.2
) {
    init {
        require(maxAttempts >= 1) { "maxAttempts must be >= 1, was $maxAttempts" }
        require(initialDelayMs >= 0L) { "initialDelayMs must be >= 0, was $initialDelayMs" }
        require(maxDelayMs >= initialDelayMs) { "maxDelayMs ($maxDelayMs) must be >= initialDelayMs ($initialDelayMs)" }
        require(backoffMultiplier.isFinite() && backoffMultiplier >= 1.0) {
            "backoffMultiplier must be finite and >= 1.0, was $backoffMultiplier"
        }
        require(jitterRatio.isFinite() && jitterRatio in 0.0..1.0) {
            "jitterRatio must be in 0.0..1.0, was $jitterRatio"
        }
    }

    fun computeDelayMs(
        attemptIndex: Int,
        randomFraction: Double = Random.nextDouble()
    ): Long {
        require(attemptIndex >= 0) { "attemptIndex must be >= 0" }
        val scaled = initialDelayMs.toDouble() * backoffMultiplier.pow(attemptIndex)
        val capped = if (scaled.isFinite()) {
            scaled.coerceAtMost(maxDelayMs.toDouble())
        } else {
            maxDelayMs.toDouble()
        }
        val clampedRand = randomFraction.coerceIn(0.0, 1.0)
        val jitterOffset = capped * jitterRatio * (2.0 * clampedRand - 1.0)
        return (capped + jitterOffset).roundToLong().coerceIn(0L, maxDelayMs)
    }
}

suspend fun <T> retryWithBackoff(
    policy: RetryPolicy = RetryPolicy(),
    shouldRetry: (Throwable) -> Boolean = { true },
    delayFn: suspend (Long) -> Unit = { delay(it) },
    block: suspend (attempt: Int) -> T
): T {
    var lastError: Throwable? = null
    for (attempt in 1..policy.maxAttempts) {
        try {
            return block(attempt)
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            lastError = t
            if (attempt >= policy.maxAttempts || !shouldRetry(t)) {
                throw t
            }
            val delayMs = policy.computeDelayMs(attemptIndex = attempt - 1)
            if (delayMs > 0L) {
                delayFn(delayMs)
            }
        }
    }
    throw lastError ?: IllegalStateException("Retry loop terminated without result or exception")
}
