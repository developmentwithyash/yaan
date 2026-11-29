package com.yaan.backend

import com.yaan.backend.auth.JwtBearerAuthenticator
import com.yaan.backend.config.AppConfig
import com.yaan.backend.sync.CrdtRelayService
import com.yaan.backend.sync.WebSocketRateLimiter
import com.yaan.backend.sync.WebSocketSessionRegistry
import io.ktor.client.plugins.websocket.WebSockets
import io.ktor.client.plugins.websocket.webSocket
import io.ktor.client.request.header
import io.ktor.http.HttpHeaders
import io.ktor.server.testing.testApplication
import io.ktor.websocket.CloseReason
import io.ktor.websocket.Frame
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class WebSocketRelayMiddlewareTest {

    @Test
    fun `WebSocketRateLimiter enforces 100 burst and 20 msg per sec with policy violation threshold`() {
        var fakeNow = 10_000L
        val limiter = WebSocketRateLimiter(
            burstCapacity = 100,
            refillPerSecond = 20.0,
            maxConsecutiveViolations = 2,
            nowMsProvider = { fakeNow }
        )

        repeat(100) {
            assertTrue(limiter.tryConsume("peer-1"))
            assertFalse(limiter.shouldCloseConnection("peer-1"))
        }

        // First breach does not disconnect yet
        assertFalse(limiter.tryConsume("peer-1"))
        assertFalse(limiter.shouldCloseConnection("peer-1"))

        // Repeated breach hits maxConsecutiveViolations
        assertFalse(limiter.tryConsume("peer-1"))
        assertTrue(limiter.shouldCloseConnection("peer-1"))

        // 500ms refill adds 10 messages on fresh peer
        fakeNow += 500L
        assertTrue(limiter.tryConsume("peer-2"))
    }

    @Test
    fun `WebSocketSessionRegistry prunes dead unresponsive sessions on ping timeout`() {
        val registry = WebSocketSessionRegistry()
        registry.registerSession(sessionId = "s1", userId = "u1", nowMs = 1_000L)
        registry.registerSession(sessionId = "s2", userId = "u2", nowMs = 1_000L)

        // s1 responds with pong at 25_000L, s2 never responds
        registry.recordPong(sessionId = "s1", nowMs = 25_000L)

        val expiredAt35s = registry.findExpiredSessionIds(nowMs = 35_000L, timeoutMs = 30_000L)
        assertEquals(listOf("s2"), expiredAt35s)

        registry.removeSession("s2")
        assertEquals(1, registry.activeCount())
        assertEquals(emptyList(), registry.findExpiredSessionIds(nowMs = 40_000L, timeoutMs = 30_000L))
    }

    @Test
    fun `websocket endpoint accepts valid JWT and closes connection on rate limit policy violation`() = testApplication {
        val relayService = CrdtRelayService()
        val jwtAuth = JwtBearerAuthenticator(secret = "ws-test-secret-256")
        val token = jwtAuth.issueToken("ws_user_1", ttlSeconds = 300L)
        val wsRateLimiter = WebSocketRateLimiter(
            burstCapacity = 2,
            refillPerSecond = 0.001,
            maxConsecutiveViolations = 2
        )

        application {
            module(
                config = AppConfig(environment = "test"),
                relayService = relayService,
                jwtAuthenticator = jwtAuth,
                wsRateLimiter = wsRateLimiter
            )
        }

        val wsClient = createClient {
            install(WebSockets)
        }

        wsClient.webSocket(
            urlString = "/api/v1/sync/ws?userId=ws_user_1",
            request = {
                header(HttpHeaders.Authorization, "Bearer $token")
            }
        ) {
            repeat(20) {
                if (relayService.getActiveWebsocketConnections() == 1) return@repeat
                kotlinx.coroutines.delay(10)
            }
            assertEquals(1, relayService.getActiveWebsocketConnections())
            send(Frame.Text("{\"op\":\"ping-sync\"}"))
            send(Frame.Text("{\"op\":\"sync-2\"}"))
            send(Frame.Text("{\"op\":\"sync-3\"}"))
            send(Frame.Text("{\"op\":\"sync-4\"}"))

            val closeReason = closeReason.await()
            assertEquals(CloseReason.Codes.VIOLATED_POLICY.code, closeReason?.code)
        }
        repeat(20) {
            if (relayService.getActiveWebsocketConnections() == 0) return@repeat
            kotlinx.coroutines.delay(10)
        }
        assertEquals(0, relayService.getActiveWebsocketConnections())
    }
}
