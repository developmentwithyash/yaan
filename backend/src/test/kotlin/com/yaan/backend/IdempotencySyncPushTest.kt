package com.yaan.backend

import com.yaan.backend.config.AppConfig
import com.yaan.backend.sync.CrdtRelayService
import com.yaan.backend.sync.EncryptedSyncEnvelope
import com.yaan.backend.sync.EntityType
import com.yaan.backend.sync.IdempotencyKeyStore
import com.yaan.backend.sync.IdempotencyLookupResult
import com.yaan.backend.sync.SyncPushRequest
import com.yaan.backend.sync.SyncPushResponse
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.server.testing.testApplication
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class IdempotencySyncPushTest {

    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun `POST sync push replays cached response on duplicate Idempotency-Key without duplicate processing`() = testApplication {
        val relayService = CrdtRelayService()
        val idempotencyStore = IdempotencyKeyStore(ttlMs = 60_000L)

        application {
            module(
                config = AppConfig(environment = "test"),
                relayService = relayService,
                idempotencyKeyStore = idempotencyStore
            )
        }

        val req = SyncPushRequest(
            userId = "user_idem",
            deviceId = "dev_1",
            envelopes = listOf(
                EncryptedSyncEnvelope(
                    id = "env_idem_1",
                    userId = "user_idem",
                    deviceId = "dev_1",
                    entityType = EntityType.NOTE,
                    ciphertext = "cipher_1",
                    nonce = "nonce_1",
                    lamportClock = 1L,
                    timestampMs = 1000L
                )
            )
        )
        val body = Json.encodeToString(req)

        val res1 = client.post("/api/v1/sync/push") {
            contentType(ContentType.Application.Json)
            header(HttpHeaders.Authorization, "Bearer user_idem:tok123456")
            header("Idempotency-Key", "key-abc-001")
            setBody(body)
        }
        assertEquals(HttpStatusCode.OK, res1.status)
        val parsed1 = json.decodeFromString<SyncPushResponse>(res1.bodyAsText())
        assertEquals(1, parsed1.acceptedCount)

        // Retry with same Idempotency-Key + same payload -> replayed cached response (still acceptedCount == 1!)
        val res2 = client.post("/api/v1/sync/push") {
            contentType(ContentType.Application.Json)
            header(HttpHeaders.Authorization, "Bearer user_idem:tok123456")
            header("Idempotency-Key", "key-abc-001")
            setBody(body)
        }
        assertEquals(HttpStatusCode.OK, res2.status)
        assertEquals("true", res2.headers["X-Idempotency-Replayed"])
        val parsed2 = json.decodeFromString<SyncPushResponse>(res2.bodyAsText())
        assertEquals(1, parsed2.acceptedCount)

        // Reuse same Idempotency-Key with different payload -> 409 Conflict
        val modifiedBody = Json.encodeToString(req.copy(deviceId = "dev_other"))
        val resConflict = client.post("/api/v1/sync/push") {
            contentType(ContentType.Application.Json)
            header(HttpHeaders.Authorization, "Bearer user_idem:tok123456")
            header("Idempotency-Key", "key-abc-001")
            setBody(modifiedBody)
        }
        assertEquals(HttpStatusCode.Conflict, resConflict.status)
    }

    @Test
    fun `IdempotencyKeyStore evicts entries after 60 second TTL`() {
        var fakeNow = 10_000L
        val store = IdempotencyKeyStore(ttlMs = 60_000L, nowMsProvider = { fakeNow })
        val sample = SyncPushResponse(success = true, acceptedCount = 2, highestLamport = 5L, serverTimestampMs = 10_000L)

        store.put("user_1", "key_1", "hash_a", sample)
        assertTrue(store.get("user_1", "key_1", "hash_a") is IdempotencyLookupResult.Hit)

        fakeNow += 59_999L
        assertTrue(store.get("user_1", "key_1", "hash_a") is IdempotencyLookupResult.Hit)

        fakeNow += 2L
        assertNull((store.get("user_1", "key_1", "hash_a") as? IdempotencyLookupResult.Hit)?.response)
    }
}
