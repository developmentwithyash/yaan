package com.yaan.backend.sync

import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

/**
 * Per-peer WebSocket CRDT relay token bucket middleware (Issue #88).
 * Enforces default burst of 100 messages and steady refill rate of 20 msg/sec.
 */
class WebSocketRateLimiter(
    val burstCapacity: Int = DEFAULT_BURST_CAPACITY,
    val refillPerSecond: Double = DEFAULT_REFILL_PER_SECOND,
    val maxConsecutiveViolations: Int = DEFAULT_MAX_VIOLATIONS,
    private val nowMsProvider: () -> Long = { System.currentTimeMillis() },
) {
    init {
        require(burstCapacity > 0) { "burstCapacity must be > 0" }
        require(refillPerSecond.isFinite() && refillPerSecond > 0.0) { "refillPerSecond must be finite > 0" }
        require(maxConsecutiveViolations >= 1) { "maxConsecutiveViolations must be >= 1" }
    }

    private data class PeerBucket(
        val tokens: Double,
        val lastRefillMs: Long,
        val consecutiveViolations: Int = 0,
    )

    private val buckets = ConcurrentHashMap<String, PeerBucket>()

    fun tryConsume(peerKey: String, cost: Int = 1): Boolean {
        require(cost > 0) { "cost must be > 0" }
        val nowMs = nowMsProvider()
        var allowed = false
        buckets.compute(peerKey) { _, existing ->
            val current = existing ?: PeerBucket(tokens = burstCapacity.toDouble(), lastRefillMs = nowMs)
            val elapsedSec = if (nowMs > current.lastRefillMs) (nowMs - current.lastRefillMs) / 1000.0 else 0.0
            val monotonicLast = maxOf(nowMs, current.lastRefillMs)
            val refilled = (current.tokens + elapsedSec * refillPerSecond).coerceAtMost(burstCapacity.toDouble())
            if (refilled >= cost.toDouble()) {
                allowed = true
                PeerBucket(tokens = refilled - cost.toDouble(), lastRefillMs = monotonicLast, consecutiveViolations = 0)
            } else {
                allowed = false
                PeerBucket(
                    tokens = refilled,
                    lastRefillMs = monotonicLast,
                    consecutiveViolations = current.consecutiveViolations + 1
                )
            }
        }
        return allowed
    }

    fun shouldCloseConnection(peerKey: String): Boolean =
        (buckets[peerKey]?.consecutiveViolations ?: 0) >= maxConsecutiveViolations

    fun clearPeer(peerKey: String) {
        buckets.remove(peerKey)
    }

    companion object {
        const val DEFAULT_BURST_CAPACITY = 100
        const val DEFAULT_REFILL_PER_SECOND = 20.0
        const val DEFAULT_MAX_VIOLATIONS = 3
    }
}
