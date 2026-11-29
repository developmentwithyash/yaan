package com.yaan.core.common.streaming

import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlin.concurrent.Volatile

/**
 * Bounded event stream dropping oldest buffered items under backpressure and counting evictions (Issue #147).
 */
class BoundedEventStream<T>(
    val capacity: Int
) {
    init {
        require(capacity > 0) { "capacity must be positive, was $capacity" }
    }

    @Volatile
    private var isClosed: Boolean = false

    @Volatile
    var droppedCount: Long = 0L
        private set

    private val channel = Channel<T>(
        capacity = capacity,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
        onUndeliveredElement = {
            if (!isClosed) {
                droppedCount++
            }
        }
    )

    fun trySend(element: T): Boolean {
        if (isClosed) return false
        return channel.trySend(element).isSuccess
    }

    fun asFlow(): Flow<T> = channel.receiveAsFlow()

    fun close() {
        isClosed = true
        channel.close()
    }
}
