package com.yaan.core.common.security

/**
 * Log sanitizer scrubbing API keys, Bearer tokens, JWTs, and inline secret parameters (Issue #117).
 */
object SecureKeySanitizer {

    private const val REDACTED = "[REDACTED]"

    private val BEARER_PATTERN = Regex("""(?i)\bBearer\s+[A-Za-z0-9\-._~+/]+=*""")
    private val JWT_PATTERN = Regex("""\beyJ[A-Za-z0-9_-]{4,}\.[A-Za-z0-9_-]{4,}\.[A-Za-z0-9_-]{4,}\b""")
    private val OPENAI_KEY_PATTERN = Regex("""\bsk-(?:proj-|svcacct-)?[A-Za-z0-9_-]{16,}\b""")
    private val ANTHROPIC_KEY_PATTERN = Regex("""\bsk-ant-[A-Za-z0-9_-]{12,}\b""")
    private val GOOGLE_KEY_PATTERN = Regex("""\bAIza[0-9A-Za-z_-]{20,}\b""")
    private val GROQ_KEY_PATTERN = Regex("""\bgsk_[A-Za-z0-9_-]{16,}\b""")
    private val SECRET_KV_PATTERN = Regex(
        """(?i)\b(password|passwd|secret|api[_-]?key|access[_-]?token|refresh[_-]?token|token)\s*([=:])\s*("[^"]+"|'[^']+'|[^\s,&;]+)"""
    )

    fun sanitize(logMessage: String): String {
        if (logMessage.isEmpty()) return logMessage
        var result = logMessage
        result = BEARER_PATTERN.replace(result, "Bearer $REDACTED")
        result = JWT_PATTERN.replace(result, REDACTED)
        result = ANTHROPIC_KEY_PATTERN.replace(result, REDACTED)
        result = OPENAI_KEY_PATTERN.replace(result, REDACTED)
        result = GOOGLE_KEY_PATTERN.replace(result, REDACTED)
        result = GROQ_KEY_PATTERN.replace(result, REDACTED)
        result = SECRET_KV_PATTERN.replace(result) { match ->
            val key = match.groupValues[1]
            val sep = match.groupValues[2]
            "$key$sep$REDACTED"
        }
        return result
    }
}
