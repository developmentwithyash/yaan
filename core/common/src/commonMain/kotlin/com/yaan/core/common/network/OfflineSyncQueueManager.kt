package com.yaan.core.common.network

import com.yaan.core.common.dispatcher.CoroutineDispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

enum class NetworkState {
    Online,
    Offline,
    Metered
}

/**
 * Multiplatform connectivity monitor abstraction (Issue #109).
 */
interface NetworkConnectivityMonitor {
    val state: Flow<NetworkState>
}

/**
 * Coordinates offline payload queueing and ordered flush on [NetworkState.Online] transitions.
 */
class OfflineSyncQueueManager<T>(
    private val connectivityMonitor: NetworkConnectivityMonitor,
    private val dispatchers: CoroutineDispatchers,
    private val scope: CoroutineScope,
    private val onFlush: suspend (T) -> Boolean
) {
    private val mutex = Mutex()
    private val queue = ArrayDeque<T>()

    init {
        scope.launch(dispatchers.default) {
            connectivityMonitor.state.collectLatest { netState ->
                if (netState == NetworkState.Online) {
                    flushPending()
                }
            }
        }
    }

    suspend fun enqueue(payload: T) {
        mutex.withLock {
            queue.addLast(payload)
        }
    }

    suspend fun pendingCount(): Int = mutex.withLock {
        queue.size
    }

    suspend fun flushPending(): Int = mutex.withLock {
        var flushed = 0
        while (queue.isNotEmpty()) {
            val next = queue.first()
            val delivered = try {
                onFlush(next)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
                false
            }
            if (delivered) {
                queue.removeFirst()
                flushed++
            } else {
                break
            }
        }
        flushed
    }
}
