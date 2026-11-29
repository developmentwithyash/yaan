package com.yaan.backend.auth

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.util.Base64
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

@Serializable
data class JwtClaims(
    val sub: String,
    val exp: Long,
    val iat: Long = 0L,
) {
    val subject: String get() = sub
}

@Serializable
private data class JwtHeader(
    val alg: String = "HS256",
    val typ: String = "JWT",
)

/**
 * Pure-JVM HS256 JWT bearer token issuer & cryptographic validator for Ktor CRDT relay endpoints (Issue #145).
 */
class JwtBearerAuthenticator(
    private val secret: String = DEFAULT_SECRET,
    private val nowEpochSeconds: () -> Long = { System.currentTimeMillis() / 1000L },
) {
    private val json = Json { ignoreUnknownKeys = true }
    private val urlEncoder = Base64.getUrlEncoder().withoutPadding()
    private val urlDecoder = Base64.getUrlDecoder()

    fun issueToken(subject: String, ttlSeconds: Long = 3600L): String {
        val now = nowEpochSeconds()
        val headerB64 = urlEncoder.encodeToString(json.encodeToString(JwtHeader()).toByteArray(StandardCharsets.UTF_8))
        val claimsB64 = urlEncoder.encodeToString(
            json.encodeToString(JwtClaims(sub = subject, exp = now + ttlSeconds, iat = now)).toByteArray(StandardCharsets.UTF_8)
        )
        val signingInput = "$headerB64.$claimsB64"
        val sig = signHmacSha256(signingInput)
        return "$signingInput.$sig"
    }

    fun verify(token: String): JwtClaims? {
        val parts = token.trim().split('.')
        if (parts.size != 3 || parts.any { it.isBlank() }) return null

        return try {
            val headerJson = String(urlDecoder.decode(parts[0]), StandardCharsets.UTF_8)
            val header = json.decodeFromString<JwtHeader>(headerJson)
            if (!header.alg.equals("HS256", ignoreCase = true)) return null

            val expectedSig = signHmacSha256Bytes("${parts[0]}.${parts[1]}")
            val actualSig = urlDecoder.decode(parts[2])
            if (!MessageDigest.isEqual(expectedSig, actualSig)) return null

            val claimsJson = String(urlDecoder.decode(parts[1]), StandardCharsets.UTF_8)
            val claims = json.decodeFromString<JwtClaims>(claimsJson)
            if (claims.sub.isBlank() || claims.exp <= nowEpochSeconds()) return null
            claims
        } catch (_: Exception) {
            null
        }
    }

    private fun signHmacSha256(input: String): String =
        urlEncoder.encodeToString(signHmacSha256Bytes(input))

    private fun signHmacSha256Bytes(input: String): ByteArray {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(secret.toByteArray(StandardCharsets.UTF_8), "HmacSHA256"))
        return mac.doFinal(input.toByteArray(StandardCharsets.UTF_8))
    }

    companion object {
        val DEFAULT_SECRET: String = System.getenv("YAAN_JWT_SECRET")
            ?.takeIf { it.isNotBlank() }
            ?: "yaan-local-dev-hs256-jwt-secret-key"
    }
}
