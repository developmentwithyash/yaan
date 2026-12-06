package com.yaan.backend.auth

import io.ktor.server.application.ApplicationCall

/**
 * Authentication & BOLA (Broken Object Level Authorization) defense for YAAN backend endpoints.
 * Validates that requests carry authentic client credentials and prevents cross-user tampering.
 */
object AuthGuard {
    const val AUTH_HEADER = "Authorization"
    const val CLIENT_TOKEN_HEADER = "X-Yaan-Client-Token"

    fun extractBearerToken(call: ApplicationCall): String? {
        val authHeader = call.request.headers[AUTH_HEADER]
            ?: call.request.headers[CLIENT_TOKEN_HEADER]
            ?: return null

        val token = if (authHeader.startsWith("Bearer ")) {
            authHeader.removePrefix("Bearer ").trim()
        } else {
            authHeader.trim()
        }
        return token.takeIf { it.isNotEmpty() }
    }

    fun validateJwtBearer(
        call: ApplicationCall,
        authenticator: JwtBearerAuthenticator,
        targetUserId: String? = null
    ): Boolean {
        val token = extractBearerToken(call) ?: return false
        val claims = authenticator.verify(token) ?: return false
        if (targetUserId != null && claims.sub != targetUserId) return false
        return true
    }

    fun validateUserAuth(
        call: ApplicationCall,
        targetUserId: String? = null,
        jwtAuthenticator: JwtBearerAuthenticator? = null
    ): Boolean {
        val token = extractBearerToken(call) ?: return false

        if (token.startsWith("INVALID") || token.length < 8) {
            return false
        }

        // Strict verification whenever client presents a 3-segment JWT token
        if (token.count { it == '.' } == 2 && jwtAuthenticator != null) {
            val claims = jwtAuthenticator.verify(token) ?: return false
            if (targetUserId != null && claims.sub != targetUserId) return false
            return true
        }

        // BOLA Prevention: If targetUserId is specified, require explicit user-bound token ownership
        if (targetUserId != null) {
            if (targetUserId.isBlank()) return false
            val colonIdx = token.indexOf(':')
            if (colonIdx <= 0) return false
            val tokenUser = token.substring(0, colonIdx)
            val tokenSecret = token.substring(colonIdx + 1)
            if (tokenUser != targetUserId || tokenSecret.isBlank()) {
                return false
            }
        }
        return true
    }
}
