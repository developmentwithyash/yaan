package com.yaan.backend.sync

import com.yaan.backend.auth.AuthGuard
import com.yaan.backend.auth.JwtBearerAuthenticator
import com.yaan.backend.ratelimit.RateLimitingMiddleware
import com.yaan.backend.ratelimit.TokenBucketRateLimiter
import com.yaan.backend.ratelimit.installRateLimiting
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.createRouteScopedPlugin
import io.ktor.server.application.install
import io.ktor.server.request.receiveText
import io.ktor.server.response.header
import io.ktor.server.response.respond
import io.ktor.server.response.respondText
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.route
import io.ktor.server.websocket.webSocket
import io.ktor.util.AttributeKey
import io.ktor.websocket.CloseReason
import io.ktor.websocket.Frame
import io.ktor.websocket.close
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import java.util.UUID

/**
 * Sync Routes
 *
 * Exposes endpoints for blind CRDT state relaying:
 * - POST /api/v1/sync/push (with Idempotency-Key deduplication)
 * - GET  /api/v1/sync/pull
 * - WS   /api/v1/sync/ws (JWT bearer auth + WebSocket token bucket + heartbeat keep-alive)
 */
fun Route.syncRoutes(
    relayService: CrdtRelayService,
    rateLimiter: TokenBucketRateLimiter = TokenBucketRateLimiter(),
    idempotencyKeyStore: IdempotencyKeyStore = IdempotencyKeyStore(),
    jwtAuthenticator: JwtBearerAuthenticator = JwtBearerAuthenticator(),
    wsRateLimiter: WebSocketRateLimiter = WebSocketRateLimiter(),
    wsSessionRegistry: WebSocketSessionRegistry = WebSocketSessionRegistry(),
) {
    val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    val syncRateLimitingMiddleware = RateLimitingMiddleware(
        burstCapacity = rateLimiter.capacity,
        refillPerSecond = rateLimiter.refillTokensPerSecond,
        rateLimiter = rateLimiter,
    )

    route("/api/v1/sync") {
        installRateLimiting(syncRateLimitingMiddleware)
        post("/push") {
            try {
                val rawBody = call.receiveText()
                val request = json.decodeFromString<SyncPushRequest>(rawBody)
                if (!AuthGuard.validateUserAuth(call, request.userId, jwtAuthenticator)) {
                    call.respond(HttpStatusCode.Unauthorized, mapOf("error" to "Unauthorized: Invalid client token"))
                    return@post
                }

                val idempotencyKey = call.request.headers["Idempotency-Key"]?.trim()?.takeIf { it.isNotEmpty() }
                val requestHash = if (idempotencyKey != null) IdempotencyKeyStore.sha256Payload(rawBody) else null
                if (idempotencyKey != null && requestHash != null) {
                    when (val lookup = idempotencyKeyStore.get(request.userId, idempotencyKey, requestHash)) {
                        is IdempotencyLookupResult.Hit -> {
                            call.response.header("X-Idempotency-Replayed", "true")
                            call.respond(HttpStatusCode.OK, lookup.response)
                            return@post
                        }
                        is IdempotencyLookupResult.Conflict -> {
                            call.respond(
                                HttpStatusCode.Conflict,
                                mapOf("error" to "Idempotency-Key already used with a different request payload.")
                            )
                            return@post
                        }
                        is IdempotencyLookupResult.Miss -> Unit
                    }
                }

                val response = relayService.push(request)
                if (idempotencyKey != null && requestHash != null) {
                    idempotencyKeyStore.put(request.userId, idempotencyKey, requestHash, response)
                }
                call.respond(HttpStatusCode.OK, response)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                call.respond(HttpStatusCode.BadRequest, mapOf("error" to (e.message ?: "Invalid push payload")))
            }
        }

        get("/pull") {
            val userId = call.request.queryParameters["userId"]
            if (userId.isNullOrBlank()) {
                call.respond(HttpStatusCode.BadRequest, mapOf("error" to "Missing userId parameter"))
                return@get
            }

            if (!AuthGuard.validateUserAuth(call, userId, jwtAuthenticator)) {
                call.respond(HttpStatusCode.Unauthorized, mapOf("error" to "Unauthorized: Access denied"))
                return@get
            }

            if (!rateLimiter.tryAcquire(userId)) {
                call.response.header("Retry-After", "1")
                call.respond(HttpStatusCode.TooManyRequests, mapOf("error" to "Rate limit exceeded for sync pull."))
                return@get
            }

            val sinceLamport = call.request.queryParameters["since"]?.toLongOrNull()?.coerceAtLeast(0L) ?: 0L
            val limit = (call.request.queryParameters["limit"]?.toIntOrNull() ?: 100).coerceIn(1, 500)

            val response = relayService.pull(userId = userId, sinceLamport = sinceLamport, limit = limit)
            call.respond(HttpStatusCode.OK, response)
        }

        route("/ws") {
            val wsAuthRejectedKey = AttributeKey<Boolean>("WsAuthRejected")
            val wsJwtAuthPlugin = createRouteScopedPlugin("WebSocketJwtAuthPlugin") {
                onCall { call ->
                    val userId = call.request.queryParameters["userId"]
                    if (userId.isNullOrBlank()) {
                        call.attributes.put(wsAuthRejectedKey, true)
                        call.respondText(
                            """{"error":"Missing userId parameter"}""",
                            ContentType.Application.Json,
                            HttpStatusCode.BadRequest
                        )
                        return@onCall
                    }
                    if (!AuthGuard.validateJwtBearer(call, jwtAuthenticator, targetUserId = userId)) {
                        call.attributes.put(wsAuthRejectedKey, true)
                        call.respondText(
                            """{"error":"Unauthorized: Invalid or expired bearer token"}""",
                            ContentType.Application.Json,
                            HttpStatusCode.Unauthorized
                        )
                        return@onCall
                    }
                }
            }
            install(wsJwtAuthPlugin)

            get {
                if (!call.attributes.contains(wsAuthRejectedKey)) {
                    call.respondText(
                        """{"error":"WebSocket upgrade required"}""",
                        ContentType.Application.Json,
                        HttpStatusCode.UpgradeRequired
                    )
                }
            }

            webSocket {
                if (call.attributes.contains(wsAuthRejectedKey)) {
                    close(CloseReason(CloseReason.Codes.VIOLATED_POLICY, "Unauthorized"))
                    return@webSocket
                }
                val userId = call.request.queryParameters["userId"].orEmpty()
                val sessionId = "${userId}_${UUID.randomUUID()}"
                val peerKey = "$userId:$sessionId"

                relayService.onWebsocketConnected()
                wsSessionRegistry.registerSession(sessionId = sessionId, userId = userId)

                val fanoutJob = launch {
                    relayService.streamDeltas(userId).collect { env ->
                        if (isActive) {
                            send(Frame.Text(json.encodeToString(EncryptedSyncEnvelope.serializer(), env)))
                        }
                    }
                }

                val heartbeatJob = launch {
                    while (isActive) {
                        delay(wsSessionRegistry.heartbeatIntervalMs)
                        val expired = wsSessionRegistry.findExpiredSessionIds()
                        if (sessionId in expired) {
                            close(CloseReason(CloseReason.Codes.GOING_AWAY, "Heartbeat ping timeout"))
                            break
                        }
                        runCatching { send(Frame.Ping(ByteArray(0))) }
                    }
                }

                try {
                    for (frame in incoming) {
                        wsSessionRegistry.recordPong(sessionId)
                        if (frame is Frame.Pong) continue
                        if (!wsRateLimiter.tryConsume(peerKey)) {
                            if (wsRateLimiter.shouldCloseConnection(peerKey)) {
                                close(CloseReason(CloseReason.Codes.VIOLATED_POLICY, "WebSocket rate limit exceeded"))
                                break
                            }
                        }
                    }
                } finally {
                    heartbeatJob.cancel()
                    fanoutJob.cancel()
                    wsRateLimiter.clearPeer(peerKey)
                    wsSessionRegistry.removeSession(sessionId)
                    relayService.onWebsocketDisconnected()
                }
            }
        }
    }
}
