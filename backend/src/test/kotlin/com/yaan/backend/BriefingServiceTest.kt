package com.yaan.backend

import com.yaan.backend.briefing.BriefingWorkerService
import com.yaan.backend.briefing.GenerateBriefingRequest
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
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class BriefingServiceTest {

    @Test
    fun `test precomputed briefing generation with schedule conflicts and custom displayName`() {
        val service = BriefingWorkerService()
        val userId = "elena-exec"

        val request = GenerateBriefingRequest(
            userId = userId,
            targetDate = "2026-10-24",
            calendarItemsCount = 4,
            displayName = "Alex",
        )

        val briefing = service.generateBriefing(request)
        assertEquals(userId, briefing.userId)
        assertEquals("Good morning, Alex", briefing.headline)
        assertEquals(4, briefing.commitmentsCount)
        assertTrue(briefing.isPrecomputed)
        assertEquals("LIGHT", briefing.cognitiveLoad)
        assertEquals(1, briefing.conflicts.size)
        assertTrue(briefing.conflicts.first().title.contains("Dentist"))

        // Default displayName does not hardcode Elena
        val defaultBriefing = service.generateBriefing(
            GenerateBriefingRequest(
                userId = "other-user",
                targetDate = "2026-10-24",
                calendarItemsCount = 1,
            )
        )
        assertFalse(defaultBriefing.headline.contains("Elena"))

        // Retrieve latest
        val cached = service.getLatestBriefing(userId)
        assertNotNull(cached)
        assertEquals(briefing.briefingId, cached.briefingId)
    }

    @Test
    fun `POST briefing generate and GET briefing latest reject unauthenticated requests with 401`() = testApplication {
        application { module() }

        val req = GenerateBriefingRequest(
            userId = "user_alpha",
            targetDate = "2026-12-06",
            calendarItemsCount = 2,
            displayName = "Yash",
        )

        val postRes = client.post("/api/v1/briefing/generate") {
            contentType(ContentType.Application.Json)
            setBody(Json.encodeToString(req))
        }
        assertEquals(HttpStatusCode.Unauthorized, postRes.status)
        assertTrue(postRes.bodyAsText().contains("Unauthorized"))

        val getRes = client.get("/api/v1/briefing/latest?userId=user_alpha")
        assertEquals(HttpStatusCode.Unauthorized, getRes.status)
        assertTrue(getRes.bodyAsText().contains("Unauthorized"))
    }

    @Test
    fun `briefing endpoints enforce BOLA and allow authorized owner access`() = testApplication {
        application { module() }

        val req = GenerateBriefingRequest(
            userId = "victim_user",
            targetDate = "2026-12-06",
            calendarItemsCount = 3,
            displayName = "Victim",
        )

        // Cross-tenant BOLA write rejected
        val bolaPostRes = client.post("/api/v1/briefing/generate") {
            contentType(ContentType.Application.Json)
            header(HttpHeaders.Authorization, "Bearer attacker_user:token_123456")
            setBody(Json.encodeToString(req))
        }
        assertEquals(HttpStatusCode.Unauthorized, bolaPostRes.status)

        // Owner write succeeds with personalized greeting
        val ownerPostRes = client.post("/api/v1/briefing/generate") {
            contentType(ContentType.Application.Json)
            header(HttpHeaders.Authorization, "Bearer victim_user:token_123456")
            setBody(Json.encodeToString(req))
        }
        assertEquals(HttpStatusCode.OK, ownerPostRes.status)
        assertTrue(ownerPostRes.bodyAsText().contains("Good morning, Victim"))

        // Cross-tenant BOLA read rejected
        val bolaGetRes = client.get("/api/v1/briefing/latest?userId=victim_user") {
            header(HttpHeaders.Authorization, "Bearer attacker_user:token_123456")
        }
        assertEquals(HttpStatusCode.Unauthorized, bolaGetRes.status)

        // Owner read succeeds
        val ownerGetRes = client.get("/api/v1/briefing/latest?userId=victim_user") {
            header(HttpHeaders.Authorization, "Bearer victim_user:token_123456")
        }
        assertEquals(HttpStatusCode.OK, ownerGetRes.status)
        assertTrue(ownerGetRes.bodyAsText().contains("Good morning, Victim"))
    }
}
