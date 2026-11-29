package com.yaan.backend

import com.yaan.backend.server.HealthCheckPayload
import com.yaan.backend.sync.CrdtRelayService
import com.yaan.backend.sync.EncryptedSyncEnvelope
import com.yaan.backend.sync.EntityType
import com.yaan.backend.sync.SyncPushRequest
import com.yaan.backend.vault.VaultBackupEnvelope
import com.yaan.backend.vault.VaultBackupService
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpStatusCode
import io.ktor.server.testing.testApplication
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class HealthEndpointTest {

    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun `GET health returns 200 with status timestamp uptimeMs database and relay metrics`() = testApplication {
        val relayService = CrdtRelayService()
        val vaultService = VaultBackupService()

        relayService.onWebsocketConnected()
        relayService.onWebsocketConnected()
        relayService.push(
            SyncPushRequest(
                userId = "user_health_1",
                deviceId = "dev_1",
                envelopes = listOf(
                    EncryptedSyncEnvelope(
                        id = "env_1",
                        userId = "user_health_1",
                        deviceId = "dev_1",
                        entityType = EntityType.NOTE,
                        ciphertext = "abc",
                        nonce = "nonce_1",
                        lamportClock = 42L,
                        timestampMs = 1_000L
                    )
                )
            )
        )
        vaultService.saveBackup(
            VaultBackupEnvelope(
                backupId = "bak_1",
                userId = "user_health_1",
                ciphertextBlob = "cipher",
                sha256Checksum = "00".repeat(32),
                sizeBytes = 128L,
                createdAtMs = 1_000L
            )
        )

        val startedAt = System.currentTimeMillis() - 1_500L

        application {
            module(
                relayService = relayService,
                vaultService = vaultService,
                serverStartedAtMs = startedAt
            )
        }

        val response = client.get("/health")
        assertEquals(HttpStatusCode.OK, response.status)

        val payload = json.decodeFromString<HealthCheckPayload>(response.bodyAsText())
        assertEquals("UP", payload.status)
        assertTrue(payload.timestamp >= startedAt)
        assertTrue(payload.uptimeMs >= 1_500L)
        assertEquals(2, payload.activeWebsocketConnections)
        assertEquals("UP", payload.database.status)
        assertEquals(1, payload.database.backupEnvelopesCount)
        assertEquals("UP", payload.relay.status)
        assertEquals(1, payload.relay.activeUsers)
        assertEquals(1L, payload.relay.totalEnvelopes)
        assertEquals(42L, payload.relay.highestLamport)
    }

    @Test
    fun `websocket connection counter decrements cleanly without going negative`() {
        val relayService = CrdtRelayService()
        relayService.onWebsocketDisconnected()
        assertEquals(0, relayService.getActiveWebsocketConnections())

        relayService.onWebsocketConnected()
        assertEquals(1, relayService.getActiveWebsocketConnections())
        relayService.onWebsocketDisconnected()
        assertEquals(0, relayService.getActiveWebsocketConnections())
    }
}
