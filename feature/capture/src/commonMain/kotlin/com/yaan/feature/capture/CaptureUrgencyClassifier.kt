package com.yaan.feature.capture

enum class CaptureUrgencyLevel {
    HIGH,
    MEDIUM,
    LOW,
}

/**
 * Keyword-based heuristic classifying quick-capture text into urgency tiers (#131).
 */
object CaptureUrgencyClassifier {

    private val HIGH_KEYWORDS = listOf(
        "critical bug",
        "prod down",
        "server down",
        "asap",
        "immediately",
        "urgent",
        "emergency",
        "outage",
        "blocker",
        "sev0",
        "sev1",
        "p0",
    )

    private val MEDIUM_KEYWORDS = listOf(
        "important",
        "tomorrow",
        "follow up",
        "follow-up",
        "deadline",
        "priority",
        "reminder",
        "review",
        "soon",
    )

    fun classify(text: String): CaptureUrgencyLevel {
        val normalized = text.lowercase()
        if (normalized.isBlank()) return CaptureUrgencyLevel.LOW
        if (HIGH_KEYWORDS.any { containsTerm(normalized, it) }) return CaptureUrgencyLevel.HIGH
        if (MEDIUM_KEYWORDS.any { containsTerm(normalized, it) }) return CaptureUrgencyLevel.MEDIUM
        return CaptureUrgencyLevel.LOW
    }

    private fun containsTerm(haystack: String, term: String): Boolean {
        if (' ' in term || '-' in term) return term in haystack
        val pattern = Regex("""\b${Regex.escape(term)}\b""")
        return pattern.containsMatchIn(haystack)
    }
}
