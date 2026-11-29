package com.yaan.feature.capture

/**
 * Pure-Kotlin regex utility for extracting normalized hashtag labels from quick capture text
 * while ignoring URL fragments, email addresses, mid-word `#` tokens, and pure-numeric references.
 */
object HashtagExtractor {

    private val URL_REGEX = Regex("""(?i)\bhttps?://[^\s<>"{}|\\^`]+""")
    private val HASHTAG_REGEX = Regex("""(?:^|[\s(\[,])#([A-Za-z0-9][A-Za-z0-9_-]{0,49})(?=$|[\s.,;!?\)\]])""")

    fun extractTags(text: String): List<String> {
        if (text.isBlank()) return emptyList()

        // Blank out URLs with spaces so URL anchors (e.g. https://yaan.ai/docs#security)
        // never trigger tag extraction while preserving surrounding token boundaries.
        val withoutUrls = URL_REGEX.replace(text, " ")
        val seen = linkedSetOf<String>()

        for (match in HASHTAG_REGEX.findAll(withoutUrls)) {
            val candidate = match.groupValues[1].trimEnd('-', '_')
            if (candidate.isEmpty()) continue
            if (candidate.none { it in 'a'..'z' || it in 'A'..'Z' }) continue
            seen.add(candidate.lowercase())
        }

        return seen.toList()
    }
}
