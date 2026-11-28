package com.yaan.core.data.cache

import com.yaan.core.domain.model.Note
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Snapshot of LRU note cache observability counters.
 */
data class CacheMetrics(
    val hits: Long,
    val misses: Long,
    val evictions: Long,
    val size: Int,
    val capacity: Int
) {
    val hitRate: Double
        get() {
            val total = hits + misses
            return if (total == 0L) 0.0 else hits.toDouble() / total.toDouble()
        }
}

/**
 * Thread-safe, bounded KMP in-memory LRU cache for decrypted [Note] lookups.
 * Uses access-order eviction backed by [LinkedHashMap] guarded by a coroutine [Mutex].
 */
class LruNoteCache(
    val capacity: Int = DEFAULT_CAPACITY
) {
    init {
        require(capacity > 0) { "LRU cache capacity must be positive, was $capacity" }
    }

    private val mutex = Mutex()
    private val entries = LinkedHashMap<String, Note>()

    private var hits: Long = 0L
    private var misses: Long = 0L
    private var evictions: Long = 0L

    suspend fun get(id: String): Note? = mutex.withLock {
        val existing = entries.remove(id)
        if (existing != null) {
            // Re-insert at tail to mark as most-recently-used
            entries[id] = existing
            hits++
            existing
        } else {
            misses++
            null
        }
    }

    suspend fun put(note: Note) = mutex.withLock {
        if (entries.containsKey(note.id)) {
            entries.remove(note.id)
        } else if (entries.size >= capacity) {
            val lruKey = entries.keys.firstOrNull()
            if (lruKey != null) {
                entries.remove(lruKey)
                evictions++
            }
        }
        entries[note.id] = note
    }

    suspend fun invalidate(id: String) = mutex.withLock {
        entries.remove(id)
        Unit
    }

    suspend fun invalidateAll(ids: Iterable<String>) = mutex.withLock {
        for (id in ids) {
            entries.remove(id)
        }
    }

    suspend fun clear() = mutex.withLock {
        entries.clear()
    }

    suspend fun metrics(): CacheMetrics = mutex.withLock {
        CacheMetrics(
            hits = hits,
            misses = misses,
            evictions = evictions,
            size = entries.size,
            capacity = capacity
        )
    }

    companion object {
        const val DEFAULT_CAPACITY = 100
    }
}
