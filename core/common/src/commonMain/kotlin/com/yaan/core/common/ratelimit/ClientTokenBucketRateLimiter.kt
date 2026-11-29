package com.yaan.core.common.ratelimit

import com.yaan.core.common.datetime.SystemYaanClock
import com.yaan.core.common.datetime.YaanClock
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlin.math.ceil

/**
 * Thread-safe token bucket rate limiter for client-side API throttling (Issue #114).
 */
class ClientTokenBucketRateLimiter(
    val capacity: Int,
    val refillTokensPerSecond: Double,
    private val clock: YaanClock = SystemYaanClock
) {
    init {
        require(capacity > 0) { "capacity must be positive, was $capacity" }
        require(refillTokensPerSecond.isFinite() && refillTokensPerSecond > 0.0) {
            "refillTokensPerSecond must be finite and positive, was $refillTokensPerSecond"
        }
    }

    private val mutex = Mutex()
    private var availableTokens: Double = capacity.toDouble()
    private var lastRefillEpochMs: Long = clock.nowEpochMs()

    fun tryAcquire(tokens: Int = 1): Boolean {
        require(tokens in 1..capacity) { "tokens ($tokens) must be in 1..$capacity" }
        while (!mutex.tryLock()) {
            // Spin-wait briefly for synchronous lock in multi-threaded callers
        }
        try {
            refillLocked()
            return if (availableTokens >= tokens.toDouble()) {
                availableTokens -= tokens.toDouble()
                true
            } else {
                false
            }
        } finally {
            mutex.unlock()
        }
    }

    suspend fun acquire(
        tokens: Int = 1,
        delayFn: suspend (Long) -> Unit = { delay(it) }
    ) {
        require(tokens in 1..capacity) { "tokens ($tokens) must be in 1..$capacity" }
        while (true) {
            val waitMs = computeWaitIfInsufficient(tokens)
            if (waitMs <= 0L) return
            delayFn(waitMs)
        }
    }

    private fun computeWaitIfInsufficient(tokens: Int): Long {
        while (!mutex.tryLock()) {
            // Wait for lock
        }
        try {
            refillLocked()
            return if (availableTokens >= tokens.toDouble()) {
                availableTokens -= tokens.toDouble()
                0L
            } else {
                val deficit = tokens.toDouble() - availableTokens
                val waitMs = ceil((deficit / refillTokensPerSecond) * 1000.0).toLong()
                waitMs.coerceAtLeast(1L)
            }
        } finally {
            mutex.unlock()
        }
    }

    private fun refillLocked() {
        val nowMs = clock.nowEpochMs()
        if (nowMs > lastRefillEpochMs) {
            val elapsedSec = (nowMs - lastRefillEpochMs) / 1000.0
            availableTokens = (availableTokens + elapsedSec * refillTokensPerSecond)
                .coerceAtMost(capacity.toDouble())
            lastRefillEpochMs = nowMs
        }
    }
}

typealias TokenBucketRateLimiter = ClientTokenBucketRateLimiter
