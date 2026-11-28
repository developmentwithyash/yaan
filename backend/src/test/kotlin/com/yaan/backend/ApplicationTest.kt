package com.yaan.backend

import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.options
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.server.testing.testApplication
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class ApplicationTest {

    @Test
    fun `test healthz returns healthy with 4 invariants`() = testApplication {
        application {
            module()
        }

        val response = client.get("/healthz")
        assertEquals(HttpStatusCode.OK, response.status)

        val body = response.bodyAsText()
        assertTrue(body.contains("HEALTHY"))
        assertTrue(body.contains("YAAN Asymmetric Acceleration Hub"))
        assertTrue(body.contains("Deterministic State Decoupled from Probabilistic AI"))
        assertTrue(body.contains("Zero-Knowledge E2EE Blind Relay"))
        assertTrue(body.contains("Sub-150ms Interaction Ceiling"))
    }

    @Test
    fun `test CORS preflight OPTIONS request includes Access-Control-Max-Age 86400`() = testApplication {
        application {
            module()
        }

        val response = client.options("/healthz") {
            header(HttpHeaders.Origin, "http://localhost:3000")
            header(HttpHeaders.AccessControlRequestMethod, HttpMethod.Post.value)
            header(HttpHeaders.AccessControlRequestHeaders, "${HttpHeaders.Authorization},${HttpHeaders.ContentType}")
        }

        assertEquals(HttpStatusCode.OK, response.status)
        assertNotNull(response.headers[HttpHeaders.AccessControlAllowOrigin])
        assertEquals(CORS_PREFLIGHT_MAX_AGE_SECONDS.toString(), response.headers[HttpHeaders.AccessControlMaxAge])
        assertEquals("86400", response.headers[HttpHeaders.AccessControlMaxAge])

        val syncPreflight = client.options("/api/v1/sync/pull") {
            header(HttpHeaders.Origin, "https://app.yaan.ai")
            header(HttpHeaders.AccessControlRequestMethod, HttpMethod.Get.value)
        }
        assertEquals(HttpStatusCode.OK, syncPreflight.status)
        assertEquals("86400", syncPreflight.headers[HttpHeaders.AccessControlMaxAge])
    }
}
