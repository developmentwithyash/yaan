package com.yaan.backend.sync

import java.util.concurrent.ConcurrentHashMap

/**
 * Tracks active WebSocket CRDT relay sessions, last keep-alive pong timestamps, and heartbeat expiry (Issue #132).
 */
class WebSocketSessionRegistry(
    val heartbeatIntervalMs: Long = DEFAULT_HEARTBEAT_INTERVAL_MS,
    val pongTimeoutMs: Long = DEFAULT_PONG_TIMEOUT_MS,
) {
    data class SessionRecord(
        val sessionId: String,
        val userId: String,
        val lastPongMs: Long,
    )

    private val sessions = ConcurrentHashMap<String, SessionRecord>()

    fun registerSession(sessionId: String, userId: String, nowMs: Long = System.currentTimeMillis()) {
        sessions[sessionId] = SessionRecord(sessionId = sessionId, userId = userId, lastPongMs = nowMs)
    }

    fun recordPong(sessionId: String, nowMs: Long = System.currentTimeMillis()) {
        sessions.computeIfPresent(sessionId) { _, existing ->
            existing.copy(lastPongMs = maxOf(existing.lastPongMs, nowMs))
        }
    }

    fun removeSession(sessionId: String) {
        sessions.remove(sessionId)
    }

    fun findExpiredSessionIds(
        nowMs: Long = System.currentTimeMillis(),
        timeoutMs: Long = pongTimeoutMs,
    ): List<String> = sessions.values
        .filter { (nowMs - it.lastPongMs) > timeoutMs }
        .map { it.sessionId }
        .sorted()

    fun activeCount(): Int = sessions.size

    companion object {
        const val DEFAULT_HEARTBEAT_INTERVAL_MS = 30_000L
        const val DEFAULT_PONG_TIMEOUT_MS = 30_000L
    }
}
