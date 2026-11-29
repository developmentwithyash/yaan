package com.yaan.backend.sync

import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap

sealed interface IdempotencyLookupResult {
    data object Miss : IdempotencyLookupResult
    data class Hit(val response: SyncPushResponse) : IdempotencyLookupResult
    data object Conflict : IdempotencyLookupResult
}

/**
 * In-memory 60-second TTL cache for HTTP `Idempotency-Key` deduplication on sync mutations (Issue #106).
 */
class IdempotencyKeyStore(
    val ttlMs: Long = DEFAULT_TTL_MS,
    private val nowMsProvider: () -> Long = { System.currentTimeMillis() },
) {
    init {
        require(ttlMs > 0L) { "ttlMs must be > 0" }
    }

    private data class Entry(
        val requestHash: String,
        val response: SyncPushResponse,
        val createdAtMs: Long,
    )

    private val entries = ConcurrentHashMap<String, Entry>()

    fun get(userId: String, key: String, requestHash: String): IdempotencyLookupResult {
        val now = nowMsProvider()
        val compositeKey = "$userId:$key"
        val existing = entries[compositeKey] ?: return IdempotencyLookupResult.Miss
        if ((now - existing.createdAtMs) > ttlMs) {
            entries.remove(compositeKey, existing)
            return IdempotencyLookupResult.Miss
        }
        return if (existing.requestHash == requestHash) {
            IdempotencyLookupResult.Hit(existing.response)
        } else {
            IdempotencyLookupResult.Conflict
        }
    }

    fun put(userId: String, key: String, requestHash: String, response: SyncPushResponse) {
        val now = nowMsProvider()
        if (entries.size >= MAX_ENTRIES) {
            pruneExpired(now)
        }
        entries["$userId:$key"] = Entry(requestHash = requestHash, response = response, createdAtMs = now)
    }

    fun pruneExpired(nowMs: Long = nowMsProvider()) {
        entries.entries.removeIf { (_, entry) -> (nowMs - entry.createdAtMs) > ttlMs }
    }

    companion object {
        const val DEFAULT_TTL_MS = 60_000L
        private const val MAX_ENTRIES = 10_000

        fun sha256Payload(payload: String): String {
            val digest = MessageDigest.getInstance("SHA-256").digest(payload.toByteArray(Charsets.UTF_8))
            return digest.joinToString("") { "%02x".format(it) }
        }
    }
}
