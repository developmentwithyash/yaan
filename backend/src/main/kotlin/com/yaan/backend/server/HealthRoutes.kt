package com.yaan.backend.server

import com.yaan.backend.sync.CrdtRelayService
import com.yaan.backend.vault.VaultBackupService
import io.ktor.http.HttpStatusCode
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import kotlinx.serialization.Serializable

@Serializable
data class DatabaseHealthStatus(
    val status: String,
    val backupEnvelopesCount: Int
)

@Serializable
data class RelayHealthStatus(
    val status: String,
    val activeUsers: Int,
    val totalEnvelopes: Long,
    val highestLamport: Long
)

@Serializable
data class HealthCheckPayload(
    val status: String,
    val timestamp: Long,
    val uptimeMs: Long,
    val activeWebsocketConnections: Int,
    val database: DatabaseHealthStatus,
    val relay: RelayHealthStatus
)

/**
 * Lightweight liveness & readiness health probe at `GET /health`.
 */
fun Route.healthRoutes(
    relayService: CrdtRelayService,
    vaultService: VaultBackupService,
    startedAtMs: Long
) {
    get("/health") {
        val now = System.currentTimeMillis()
        val uptimeMs = (now - startedAtMs).coerceAtLeast(0L)
        call.respond(
            HttpStatusCode.OK,
            HealthCheckPayload(
                status = "UP",
                timestamp = now,
                uptimeMs = uptimeMs,
                activeWebsocketConnections = relayService.getActiveWebsocketConnections(),
                database = DatabaseHealthStatus(
                    status = "UP",
                    backupEnvelopesCount = vaultService.getTotalBackupCount()
                ),
                relay = RelayHealthStatus(
                    status = "UP",
                    activeUsers = relayService.getActiveUserCount(),
                    totalEnvelopes = relayService.getTotalEnvelopeCount(),
                    highestLamport = relayService.getHighestLamport()
                )
            )
        )
    }
}
