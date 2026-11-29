package com.yaan.core.common.streaming

import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class BoundedEventStreamTest {

    @Test
    fun testDropsOldestEventsAndTracksDroppedCountUnderBackpressure() = runTest {
        val stream = BoundedEventStream<Int>(capacity = 3)
        for (i in 1..5) {
            assertTrue(stream.trySend(i))
        }

        // Oldest items (1, 2) evicted; 3, 4, 5 retained
        assertEquals(2L, stream.droppedCount)
        val received = stream.asFlow().take(3).toList()
        assertEquals(listOf(3, 4, 5), received)
        stream.close()
    }

    @Test
    fun testNonPositiveCapacityRejected() {
        assertFailsWith<IllegalArgumentException> { BoundedEventStream<String>(0) }
        assertFailsWith<IllegalArgumentException> { BoundedEventStream<String>(-2) }
    }
}
