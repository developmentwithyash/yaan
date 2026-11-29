package com.yaan.core.domain.validation

/**
 * Canonical tag slug formatter with hash stripping, hyphen collapse, and max-length enforcement (Issue #154).
 */
object TagNormalizer {

    const val MAX_TAG_LENGTH = 32
    private val WHITESPACE_RUN = Regex("""\s+""")
    private val EDGE_HYPHENS = Regex("""^-+|-+$""")

    fun normalize(raw: String): String? {
        val stripped = raw.trim().trimStart('#').trim().lowercase()
        if (stripped.isEmpty()) return null
        val slug = stripped
            .replace(WHITESPACE_RUN, "-")
            .replace(EDGE_HYPHENS, "")
        if (slug.isEmpty() || slug.length > MAX_TAG_LENGTH) return null
        return slug
    }

    fun normalizeList(tags: Iterable<String>): List<String> {
        val seen = linkedSetOf<String>()
        for (raw in tags) {
            val normalized = normalize(raw) ?: continue
            seen.add(normalized)
        }
        return seen.toList()
    }
}
