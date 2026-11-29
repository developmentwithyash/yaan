package com.yaan.backend

import com.yaan.backend.auth.JwtBearerAuthenticator
import com.yaan.backend.config.AppConfig
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.server.testing.testApplication
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class JwtBearerAuthenticatorTest {

    @Test
    fun `verify validates HS256 signature and rejects expired or forged JWT tokens`() {
        var nowSec = 1_700_000_000L
        val auth = JwtBearerAuthenticator(
            secret = "test-super-secret-signing-key-256",
            nowEpochSeconds = { nowSec }
        )

        val validJwt = auth.issueToken(subject = "user_alice", ttlSeconds = 300L)
        val claims = auth.verify(validJwt)
        assertNotNull(claims)
        assertEquals("user_alice", claims.subject)

        // Tamper signature -> rejected
        val forged = validJwt.dropLast(3) + "xxx"
        assertNull(auth.verify(forged))

        // Advance beyond expiry -> rejected
        nowSec += 301L
        assertNull(auth.verify(validJwt))
    }

    @Test
    fun `websocket sync relay endpoint enforces JWT bearer authentication before upgrade`() = testApplication {
        var nowSec = 1_700_000_000L
        val jwtAuth = JwtBearerAuthenticator(
            secret = "ws-relay-secret-signing-key-256",
            nowEpochSeconds = { nowSec }
        )

        application {
            module(
                config = AppConfig(environment = "test"),
                jwtAuthenticator = jwtAuth
            )
        }

        // Missing token -> 401
        val missingRes = client.get("/api/v1/sync/ws?userId=user_bob")
        assertEquals(HttpStatusCode.Unauthorized, missingRes.status)

        // Forged JWT -> 401
        val forgedToken = jwtAuth.issueToken("user_bob", ttlSeconds = 60L).dropLast(2) + "zz"
        val forgedRes = client.get("/api/v1/sync/ws?userId=user_bob") {
            header(HttpHeaders.Authorization, "Bearer $forgedToken")
        }
        assertEquals(HttpStatusCode.Unauthorized, forgedRes.status)

        // Expired JWT -> 401
        val expiredToken = jwtAuth.issueToken("user_bob", ttlSeconds = 10L)
        nowSec += 20L
        val expiredRes = client.get("/api/v1/sync/ws?userId=user_bob") {
            header(HttpHeaders.Authorization, "Bearer $expiredToken")
        }
        assertEquals(HttpStatusCode.Unauthorized, expiredRes.status)

        // Cross-tenant subject mismatch -> 401
        val aliceToken = jwtAuth.issueToken("user_alice", ttlSeconds = 120L)
        val bolaRes = client.get("/api/v1/sync/ws?userId=user_bob") {
            header(HttpHeaders.Authorization, "Bearer $aliceToken")
        }
        assertEquals(HttpStatusCode.Unauthorized, bolaRes.status)

        assertTrue(jwtAuth.verify(aliceToken) != null)
        assertFalse(jwtAuth.verify(expiredToken) != null)
    }
}
