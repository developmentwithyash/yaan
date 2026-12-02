package com.yaan.backend.sync

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.filter
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

/**
 * Blind CRDT State Relay Service.
 *
 * Implements Zero-Knowledge state convergence across devices without decryption.
 * Uses Lamport vector clocks for causal ordering and SharedFlow for real-time fanout.
 */
class CrdtRelayService {

    // In-memory multi-tenant envelope repository: userId -> list of envelopes
    private val store = ConcurrentHashMap<String, MutableList<EncryptedSyncEnvelope>>()
    private val highestLamportPerUser = ConcurrentHashMap<String, AtomicLong>()
    private val activeWebsocketConnections = AtomicInteger(0)

    // Global bus for real-time delta fanout (SSE / WebSockets)
    private val deltaFlow = MutableSharedFlow<EncryptedSyncEnvelope>(extraBufferCapacity = 512)

    fun push(request: SyncPushRequest): SyncPushResponse {
        val userList = store.computeIfAbsent(request.userId) { mutableListOf() }
        val userLamport = highestLamportPerUser.computeIfAbsent(request.userId) { AtomicLong(0) }

        var accepted = 0
        synchronized(userList) {
            for (env in request.envelopes) {
                // Ensure Lamport clock is strictly monotonically increasing
                val currentMax = userLamport.get()
                if (env.lamportClock > currentMax) {
                    userLamport.set(env.lamportClock)
                }

                // Deduplicate by envelope ID
                if (userList.none { it.id == env.id }) {
                    userList.add(env)
                    accepted++
                    deltaFlow.tryEmit(env)
                }
            }
        }

        return SyncPushResponse(
            success = true,
            acceptedCount = accepted,
            highestLamport = userLamport.get(),
            serverTimestampMs = System.currentTimeMillis()
        )
    }

    fun pull(userId: String, sinceLamport: Long, limit: Int = 100): SyncPullResponse {
        require(sinceLamport >= 0L) { "sinceLamport must be non-negative: $sinceLamport" }
        require(limit > 0) { "limit must be positive: $limit" }

        val userList = store[userId] ?: emptyList()
        val userLamport = highestLamportPerUser[userId]?.get() ?: 0L

        val (page, hasMore) = synchronized(userList) {
            val matching = userList
                .asSequence()
                .filter { it.lamportClock > sinceLamport }
                .sortedWith(compareBy<EncryptedSyncEnvelope> { it.lamportClock }.thenBy { it.id })
                .toList()
            matching.take(limit) to (matching.size > limit)
        }

        return SyncPullResponse(
            userId = userId,
            envelopes = page,
            highestLamport = userLamport,
            hasMore = hasMore
        )
    }

    fun streamDeltas(userId: String, excludeDeviceId: String? = null): Flow<EncryptedSyncEnvelope> {
        return deltaFlow.asSharedFlow().filter { env ->
            env.userId == userId && (excludeDeviceId == null || env.deviceId != excludeDeviceId)
        }
    }

    fun clear(userId: String) {
        store.remove(userId)
        highestLamportPerUser.remove(userId)
    }

    fun getActiveUserCount(): Int = store.size

    fun getTotalEnvelopeCount(): Long = store.values.sumOf { synchronized(it) { it.size.toLong() } }

    fun getHighestLamport(): Long = highestLamportPerUser.values.maxOfOrNull { it.get() } ?: 0L

    fun onWebsocketConnected(): Int = activeWebsocketConnections.incrementAndGet()

    fun onWebsocketDisconnected(): Int = activeWebsocketConnections.updateAndGet { current -> maxOf(0, current - 1) }

    fun getActiveWebsocketConnections(): Int = activeWebsocketConnections.get()
}
