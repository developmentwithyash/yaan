package com.yaan.core.common.network

import com.yaan.core.common.dispatcher.TestCoroutineDispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals

private class FakeNetworkConnectivityMonitor(
    initial: NetworkState = NetworkState.Offline
) : NetworkConnectivityMonitor {
    private val _state = MutableStateFlow(initial)
    override val state: Flow<NetworkState> = _state

    fun setState(next: NetworkState) {
        _state.value = next
    }
}

class OfflineSyncQueueManagerTest {

    @Test
    fun testQueueHoldsPayloadsWhileOfflineAndFlushesOnOnlineTransition() = runTest {
        val monitor = FakeNetworkConnectivityMonitor(NetworkState.Offline)
        val dispatcher = StandardTestDispatcher(testScheduler)
        val delivered = mutableListOf<String>()
        val manager = OfflineSyncQueueManager<String>(
            connectivityMonitor = monitor,
            dispatchers = TestCoroutineDispatchers(dispatcher),
            scope = backgroundScope,
            onFlush = { payload ->
                delivered.add(payload)
                true
            }
        )
        runCurrent()

        manager.enqueue("delta-1")
        manager.enqueue("delta-2")
        runCurrent()
        assertEquals(2, manager.pendingCount())
        assertTrueEmpty(delivered)

        // Transition to Online triggers ordered flush
        monitor.setState(NetworkState.Online)
        runCurrent()
        assertEquals(listOf("delta-1", "delta-2"), delivered)
        assertEquals(0, manager.pendingCount())
    }

    @Test
    fun testFailedFlushRetainsRemainingPayloadsWithoutDropping() = runTest {
        val monitor = FakeNetworkConnectivityMonitor(NetworkState.Metered)
        val dispatcher = StandardTestDispatcher(testScheduler)
        var failSecond = true
        val delivered = mutableListOf<String>()
        val manager = OfflineSyncQueueManager<String>(
            connectivityMonitor = monitor,
            dispatchers = TestCoroutineDispatchers(dispatcher),
            scope = backgroundScope,
            onFlush = { payload ->
                if (payload == "p2" && failSecond) {
                    false
                } else {
                    delivered.add(payload)
                    true
                }
            }
        )
        runCurrent()

        manager.enqueue("p1")
        manager.enqueue("p2")
        manager.enqueue("p3")
        monitor.setState(NetworkState.Online)
        runCurrent()

        // p1 flushed; p2 failed and halted further flush preserving order
        assertEquals(listOf("p1"), delivered)
        assertEquals(2, manager.pendingCount())

        failSecond = false
        val flushedCount = manager.flushPending()
        assertEquals(2, flushedCount)
        assertEquals(listOf("p1", "p2", "p3"), delivered)
        assertEquals(0, manager.pendingCount())
    }

    private fun assertTrueEmpty(list: List<*>) {
        assertEquals(0, list.size)
    }
}
