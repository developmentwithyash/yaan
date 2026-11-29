package com.yaan.core.common.security

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SecureKeySanitizerTest {

    @Test
    fun testSanitizeRedactsBearerJwtOpenAiAnthropicGoogleKeysAndPasswords() {
        val log = buildString {
            append("Authorization: Bearer eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9.eyJzdWIiOiIxMjMifQ.sig123456 ")
            append("openai=sk-proj-abc12345678901234567890 ")
            append("claude=sk-ant-api03-abcdef1234567890 ")
            append("gemini=AIzaSyDummyGoogleApiKey1234567890123 ")
            append("groq=gsk_1234567890abcdef1234567890 ")
            append("password=SuperSecretPass!99 ")
            append("api_key=\"my-secret-key-val\"")
        }

        val sanitized = SecureKeySanitizer.sanitize(log)
        assertFalse(sanitized.contains("sig123456"))
        assertFalse(sanitized.contains("sk-proj-"))
        assertFalse(sanitized.contains("sk-ant-"))
        assertFalse(sanitized.contains("AIzaSy"))
        assertFalse(sanitized.contains("gsk_123456"))
        assertFalse(sanitized.contains("SuperSecretPass!99"))
        assertFalse(sanitized.contains("my-secret-key-val"))
        assertTrue(sanitized.contains("[REDACTED]"))
    }

    @Test
    fun testSanitizePreservesNormalDiagnosticText() {
        val clean = "Sync cycle finished: uploaded 12 envelopes in 45ms for user=usr_42"
        assertEquals(clean, SecureKeySanitizer.sanitize(clean))
        assertEquals("", SecureKeySanitizer.sanitize(""))
    }
}
