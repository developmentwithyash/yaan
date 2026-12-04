package com.yaan.backend.ratelimit

import com.yaan.backend.config.AppConfig
import com.yaan.backend.module
import com.yaan.backend.sync.CrdtRelayService
import com.yaan.backend.sync.EncryptedSyncEnvelope
import com.yaan.backend.sync.EntityType
import com.yaan.backend.sync.SyncPushRequest
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.server.response.respondText
import io.ktor.server.routing.get
import io.ktor.server.routing.route
import io.ktor.server.routing.routing
import io.ktor.server.testing.testApplication
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class RateLimitingMiddlewareTest {

    @Test
    fun `constructor rejects non-positive burstCapacity, refillPerSecond, or retryAfterSeconds`() {
        assertFailsWith<IllegalArgumentException> {
            RateLimitingMiddleware(burstCapacity = 0, refillPerSecond = 5.0)
        }
        assertFailsWith<IllegalArgumentException> {
            RateLimitingMiddleware(burstCapacity = 10, refillPerSecond = 0.0)
        }
        assertFailsWith<IllegalArgumentException> {
            RateLimitingMiddleware(burstCapacity = 10, refillPerSecond = Double.NaN)
        }
        assertFailsWith<IllegalArgumentException> {
            RateLimitingMiddleware(burstCapacity = 10, refillPerSecond = 5.0, retryAfterSeconds = 0)
        }
    }

    @Test
    fun `middleware enforces per-client IP and token burst capacity and refills over time`() = testApplication {
        var fakeNow = 10_000L
        val middleware = RateLimitingMiddleware(
            burstCapacity = 2,
            refillPerSecond = 1.0,
            retryAfterSeconds = 2,
            nowMsProvider = { fakeNow },
        )

        application {
            routing {
                route("/crdt") {
                    installRateLimiting(middleware)
                    get("/ping") {
                        call.respondText("ok")
                    }
                }
            }
        }

        // Client A (identified by bearer token) gets 2 requests then 429
        assertEquals(
            HttpStatusCode.OK,
            client.get("/crdt/ping") { header(HttpHeaders.Authorization, "Bearer token_client_a") }.status
        )
        assertEquals(
            HttpStatusCode.OK,
            client.get("/crdt/ping") { header(HttpHeaders.Authorization, "Bearer token_client_a") }.status
        )
        val throttledA = client.get("/crdt/ping") { header(HttpHeaders.Authorization, "Bearer token_client_a") }
        assertEquals(HttpStatusCode.TooManyRequests, throttledA.status)
        assertEquals("2", throttledA.headers["Retry-After"])
        assertTrue(throttledA.bodyAsText().contains("Rate limit exceeded"))

        // Independent Client B (identified by X-Forwarded-For IP) still has full burst
        assertEquals(
            HttpStatusCode.OK,
            client.get("/crdt/ping") { header("X-Forwarded-For", "203.0.113.10") }.status
        )
        assertEquals(
            HttpStatusCode.OK,
            client.get("/crdt/ping") { header("X-Forwarded-For", "203.0.113.10") }.status
        )
        val throttledB = client.get("/crdt/ping") { header("X-Forwarded-For", "203.0.113.10") }
        assertEquals(HttpStatusCode.TooManyRequests, throttledB.status)

        // Advance virtual clock by 1 second -> 1 token refilled for Client A
        fakeNow += 1_000L
        assertEquals(
            HttpStatusCode.OK,
            client.get("/crdt/ping") { header(HttpHeaders.Authorization, "Bearer token_client_a") }.status
        )
        assertEquals(
            HttpStatusCode.TooManyRequests,
            client.get("/crdt/ping") { header(HttpHeaders.Authorization, "Bearer token_client_a") }.status
        )
    }

    @Test
    fun `CRDT sync pull and push endpoints return 429 Too Many Requests on burst exhaustion`() = testApplication {
        val limiter = TokenBucketRateLimiter(capacity = 2, refillTokensPerSecond = 0.01)
        val relayService = CrdtRelayService()

        application {
            module(
                config = AppConfig(environment = "test"),
                relayService = relayService,
                syncRateLimiter = limiter,
            )
        }

        val token = "Bearer user_rl_1:valid_secret_1234"
        val pull1 = client.get("/api/v1/sync/pull?userId=user_rl_1") {
            header(HttpHeaders.Authorization, token)
        }
        assertEquals(HttpStatusCode.OK, pull1.status)

        val pushReq = SyncPushRequest(
            userId = "user_rl_1",
            deviceId = "dev_1",
            envelopes = listOf(
                EncryptedSyncEnvelope(
                    id = "env_rl_1",
                    userId = "user_rl_1",
                    deviceId = "dev_1",
                    entityType = EntityType.NOTE,
                    ciphertext = "cipher",
                    nonce = "nonce",
                    lamportClock = 1L,
                    timestampMs = 1_000L,
                )
            )
        )
        val push2 = client.post("/api/v1/sync/push") {
            contentType(ContentType.Application.Json)
            header(HttpHeaders.Authorization, token)
            setBody(Json.encodeToString(pushReq))
        }
        assertEquals(HttpStatusCode.OK, push2.status)

        // 3rd request exhausts burst -> 429 Too Many Requests
        val pull3 = client.get("/api/v1/sync/pull?userId=user_rl_1") {
            header(HttpHeaders.Authorization, token)
        }
        assertEquals(HttpStatusCode.TooManyRequests, pull3.status)
        assertEquals("1", pull3.headers["Retry-After"])
    }
}
