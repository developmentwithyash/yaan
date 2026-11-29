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

enum class EvictionReason {
    CAPACITY,
    EXPLICIT_INVALIDATION,
    CLEARED,
}

/**
 * Listener notified when entries are evicted or removed from an in-memory LRU cache (Issue #115).
 */
fun interface CacheEvictionListener<K, V> {
    fun onEvicted(key: K, value: V, reason: EvictionReason)
}

typealias MemoryCacheEvictionListener<K, V> = CacheEvictionListener<K, V>

/**
 * Thread-safe, bounded KMP in-memory LRU cache for decrypted [Note] lookups.
 * Uses access-order eviction backed by [LinkedHashMap] guarded by a coroutine [Mutex].
 */
class LruNoteCache(
    val capacity: Int = DEFAULT_CAPACITY,
    private val evictionListener: CacheEvictionListener<String, Note>? = null,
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

    suspend fun put(note: Note) {
        var evicted: Pair<String, Note>? = null
        mutex.withLock {
            if (entries.containsKey(note.id)) {
                entries.remove(note.id)
            } else if (entries.size >= capacity) {
                val lruKey = entries.keys.firstOrNull()
                if (lruKey != null) {
                    val removed = entries.remove(lruKey)
                    if (removed != null) {
                        evictions++
                        evicted = lruKey to removed
                    }
                }
            }
            entries[note.id] = note
        }
        evicted?.let { (key, value) ->
            evictionListener?.onEvicted(key, value, EvictionReason.CAPACITY)
        }
    }

    suspend fun invalidate(id: String) {
        val removed = mutex.withLock {
            entries.remove(id)
        }
        if (removed != null) {
            evictionListener?.onEvicted(id, removed, EvictionReason.EXPLICIT_INVALIDATION)
        }
    }

    suspend fun invalidateAll(ids: Iterable<String>) {
        val removedEntries = mutex.withLock {
            ids.mapNotNull { id -> entries.remove(id)?.let { id to it } }
        }
        for ((key, value) in removedEntries) {
            evictionListener?.onEvicted(key, value, EvictionReason.EXPLICIT_INVALIDATION)
        }
    }

    suspend fun clear() {
        val clearedEntries = mutex.withLock {
            entries.entries.map { it.key to it.value }.also { entries.clear() }
        }
        for ((key, value) in clearedEntries) {
            evictionListener?.onEvicted(key, value, EvictionReason.CLEARED)
        }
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
