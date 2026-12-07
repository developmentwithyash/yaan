package com.yaan.backend

import com.yaan.backend.config.AppConfig
import com.yaan.backend.sync.CrdtRelayService
import com.yaan.backend.sync.EncryptedSyncEnvelope
import com.yaan.backend.sync.EntityType
import com.yaan.backend.sync.SyncPullResponse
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
import io.ktor.server.testing.testApplication
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SyncRelayTest {

    @Test
    fun `test push and pull of encrypted deltas preserves lamport order`() {
        val service = CrdtRelayService()
        val userId = "user-789"
        val deviceId = "pixel-6a"

        val env1 = EncryptedSyncEnvelope(
            id = "env-1",
            userId = userId,
            deviceId = deviceId,
            entityType = EntityType.TASK,
            ciphertext = "cipher_payload_1",
            nonce = "nonce_1",
            lamportClock = 10L,
            epoch = 1L,
            timestampMs = 1000L
        )

        val env2 = EncryptedSyncEnvelope(
            id = "env-2",
            userId = userId,
            deviceId = deviceId,
            entityType = EntityType.NOTE,
            ciphertext = "cipher_payload_2",
            nonce = "nonce_2",
            lamportClock = 15L,
            epoch = 1L,
            timestampMs = 2000L
        )

        val pushResponse = service.push(
            SyncPushRequest(
                userId = userId,
                deviceId = deviceId,
                envelopes = listOf(env1, env2)
            )
        )

        assertTrue(pushResponse.success)
        assertEquals(2, pushResponse.acceptedCount)
        assertEquals(15L, pushResponse.highestLamport)

        // Pull with sinceLamport = 10 -> should only return env2
        val pullResponse = service.pull(userId = userId, sinceLamport = 10L)
        assertEquals(1, pullResponse.envelopes.size)
        assertEquals("env-2", pullResponse.envelopes.first().id)
        assertEquals(15L, pullResponse.highestLamport)
    }

    @Test
    fun `test envelope deduplication`() {
        val service = CrdtRelayService()
        val userId = "user-dedup"
        val env = EncryptedSyncEnvelope(
            id = "duplicate-id",
            userId = userId,
            deviceId = "dev-1",
            entityType = EntityType.MEMORY,
            ciphertext = "encrypted_bits",
            nonce = "n",
            lamportClock = 5L,
            timestampMs = 500L
        )

        val res1 = service.push(SyncPushRequest(userId, "dev-1", listOf(env)))
        assertEquals(1, res1.acceptedCount)

        // Push identical envelope again
        val res2 = service.push(SyncPushRequest(userId, "dev-1", listOf(env)))
        assertEquals(0, res2.acceptedCount) // Deduplicated
    }

    @Test
    fun `pull hasMore is false when exact limit remaining envelopes exist after sinceLamport`() {
        val service = CrdtRelayService()
        val userId = "user-pagination"
        val envelopes = (1L..5L).map { lamport ->
            EncryptedSyncEnvelope(
                id = "env-$lamport",
                userId = userId,
                deviceId = "dev-1",
                entityType = EntityType.NOTE,
                ciphertext = "cipher_$lamport",
                nonce = "nonce_$lamport",
                lamportClock = lamport,
                timestampMs = lamport * 1000L
            )
        }
        service.push(SyncPushRequest(userId, "dev-1", envelopes))

        // Historical = 1, 2, 3. Remaining > 3 = [4, 5] (exact limit = 2) -> hasMore MUST be false
        val exactPage = service.pull(userId = userId, sinceLamport = 3L, limit = 2)
        assertEquals(listOf("env-4", "env-5"), exactPage.envelopes.map { it.id })
        assertFalse(exactPage.hasMore, "Exact remaining count matching limit should not falsely set hasMore=true")

        // Remaining > 2 = [3, 4, 5] with limit = 2 -> returns [3, 4] and hasMore MUST be true
        val partialPage = service.pull(userId = userId, sinceLamport = 2L, limit = 2)
        assertEquals(listOf("env-3", "env-4"), partialPage.envelopes.map { it.id })
        assertTrue(partialPage.hasMore)

        assertFailsWith<IllegalArgumentException> {
            service.pull(userId = userId, sinceLamport = 0L, limit = 0)
        }
        assertFailsWith<IllegalArgumentException> {
            service.pull(userId = userId, sinceLamport = -1L, limit = 10)
        }
    }

    @Test
    fun `sync routes reject unbound opaque bearer token without colon delimiter`() = testApplication {
        application { module() }

        val opaqueToken = "Bearer arbitrary_opaque_token"
        val pullRes = client.get("/api/v1/sync/pull?userId=user_target") {
            header(HttpHeaders.Authorization, opaqueToken)
        }
        assertEquals(HttpStatusCode.Unauthorized, pullRes.status)

        val pushRes = client.post("/api/v1/sync/push") {
            contentType(ContentType.Application.Json)
            header(HttpHeaders.Authorization, opaqueToken)
            setBody(
                Json.encodeToString(
                    SyncPushRequest(userId = "user_target", deviceId = "dev_1", envelopes = emptyList())
                )
            )
        }
        assertEquals(HttpStatusCode.Unauthorized, pushRes.status)
    }

    @Test
    fun `GET sync pull clamps negative zero and excessive limit values to 1 through 500`() = testApplication {
        val relayService = CrdtRelayService()
        val userId = "user-clamp"
        val envelopes = (1L..505L).map { lamport ->
            EncryptedSyncEnvelope(
                id = "env-clamp-$lamport",
                userId = userId,
                deviceId = "dev-1",
                entityType = EntityType.NOTE,
                ciphertext = "cipher_$lamport",
                nonce = "nonce_$lamport",
                lamportClock = lamport,
                timestampMs = lamport * 1000L
            )
        }
        relayService.push(SyncPushRequest(userId, "dev-1", envelopes))

        application {
            module(
                config = AppConfig(environment = "test"),
                relayService = relayService
            )
        }

        val json = Json { ignoreUnknownKeys = true }

        val zeroLimitResp = client.get("/api/v1/sync/pull?userId=$userId&since=0&limit=0") {
            header(HttpHeaders.Authorization, "Bearer $userId:valid_secret")
        }
        assertEquals(HttpStatusCode.OK, zeroLimitResp.status)
        val zeroLimitBody = json.decodeFromString(
            SyncPullResponse.serializer(),
            zeroLimitResp.bodyAsText()
        )
        assertEquals(1, zeroLimitBody.envelopes.size)
        assertTrue(zeroLimitBody.hasMore)

        val negativeLimitResp = client.get("/api/v1/sync/pull?userId=$userId&since=0&limit=-25") {
            header(HttpHeaders.Authorization, "Bearer $userId:valid_secret")
        }
        assertEquals(HttpStatusCode.OK, negativeLimitResp.status)
        val negativeLimitBody = json.decodeFromString(
            SyncPullResponse.serializer(),
            negativeLimitResp.bodyAsText()
        )
        assertEquals(1, negativeLimitBody.envelopes.size)
        assertTrue(negativeLimitBody.hasMore)

        val excessiveLimitResp = client.get("/api/v1/sync/pull?userId=$userId&since=0&limit=9999") {
            header(HttpHeaders.Authorization, "Bearer $userId:valid_secret")
        }
        assertEquals(HttpStatusCode.OK, excessiveLimitResp.status)
        val excessiveLimitBody = json.decodeFromString(
            SyncPullResponse.serializer(),
            excessiveLimitResp.bodyAsText()
        )
        assertEquals(500, excessiveLimitBody.envelopes.size)
        assertTrue(excessiveLimitBody.hasMore)
    }
}
