package com.yaan.backend.ratelimit

import com.yaan.backend.auth.AuthGuard
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.ApplicationCall
import io.ktor.server.application.createRouteScopedPlugin
import io.ktor.server.application.install
import io.ktor.server.response.header
import io.ktor.server.response.respondText
import io.ktor.server.routing.Route

/**
 * Configurable token bucket rate-limiting middleware for Ktor CRDT routes (Issue #171).
 * Identifies clients by bearer/client token first and falls back to client IP address.
 */
class RateLimitingMiddleware(
    val burstCapacity: Int = DEFAULT_BURST_CAPACITY,
    val refillPerSecond: Double = DEFAULT_REFILL_PER_SECOND,
    val retryAfterSeconds: Int = DEFAULT_RETRY_AFTER_SECONDS,
    private val nowMsProvider: () -> Long = { System.currentTimeMillis() },
    private val rateLimiter: TokenBucketRateLimiter = TokenBucketRateLimiter(
        capacity = burstCapacity,
        refillTokensPerSecond = refillPerSecond,
    ),
    private val keyExtractor: (ApplicationCall) -> String = ::defaultClientKey,
) {
    init {
        require(burstCapacity > 0) { "burstCapacity must be > 0, was $burstCapacity" }
        require(refillPerSecond.isFinite() && refillPerSecond > 0.0) {
            "refillPerSecond must be finite and > 0, was $refillPerSecond"
        }
        require(retryAfterSeconds >= 1) { "retryAfterSeconds must be >= 1, was $retryAfterSeconds" }
    }

    fun tryAcquire(call: ApplicationCall): Boolean {
        val clientKey = keyExtractor(call)
        return rateLimiter.tryAcquire(
            key = clientKey,
            tokensToConsume = 1,
            nowMs = nowMsProvider(),
        )
    }

    fun reset() {
        rateLimiter.reset()
    }

    companion object {
        const val DEFAULT_BURST_CAPACITY: Int = 30
        const val DEFAULT_REFILL_PER_SECOND: Double = 5.0
        const val DEFAULT_RETRY_AFTER_SECONDS: Int = 1

        fun defaultClientKey(call: ApplicationCall): String {
            val token = AuthGuard.extractBearerToken(call)
            if (!token.isNullOrBlank()) {
                return "token:$token"
            }

            val forwardedIp = call.request.headers["X-Forwarded-For"]
                ?.split(',')
                ?.firstOrNull()
                ?.trim()
                ?.takeIf { it.isNotEmpty() }
            val realIp = call.request.headers["X-Real-IP"]?.trim()?.takeIf { it.isNotEmpty() }
            val clientIp = forwardedIp ?: realIp ?: call.request.local.remoteHost
            return "ip:$clientIp"
        }
    }
}

class RateLimitingMiddlewareConfig {
    var middleware: RateLimitingMiddleware = RateLimitingMiddleware()
}

val RateLimitingPlugin = createRouteScopedPlugin(
    name = "RateLimitingMiddleware",
    createConfiguration = ::RateLimitingMiddlewareConfig
) {
    val activeMiddleware = pluginConfig.middleware
    onCall { call ->
        val upgradeHeader = call.request.headers[HttpHeaders.Upgrade]
        if (upgradeHeader != null && upgradeHeader.equals("websocket", ignoreCase = true)) {
            return@onCall
        }
        if (!activeMiddleware.tryAcquire(call)) {
            call.response.header("Retry-After", activeMiddleware.retryAfterSeconds.toString())
            call.respondText(
                text = """{"error":"Rate limit exceeded. Too many requests."}""",
                contentType = ContentType.Application.Json,
                status = HttpStatusCode.TooManyRequests,
            )
        }
    }
}

fun Route.installRateLimiting(middleware: RateLimitingMiddleware = RateLimitingMiddleware()) {
    install(RateLimitingPlugin) {
        this.middleware = middleware
    }
}
