package com.yaan.feature.capture

import kotlinx.coroutines.withTimeoutOrNull

sealed interface CaptureItem {
    data class WebBookmark(
        val url: String,
        val ogTitle: String?,
        val ogDescription: String?,
        val ogImageUrl: String?,
    ) : CaptureItem
}

/**
 * Pure-Kotlin OpenGraph `<meta property="og:*">` extractor with bounded stream timeouts (#104).
 */
class OpenGraphMetadataParser {

    fun parseHtml(sourceUrl: String, html: String): CaptureItem.WebBookmark {
        if (html.isBlank()) {
            return CaptureItem.WebBookmark(sourceUrl, ogTitle = null, ogDescription = null, ogImageUrl = null)
        }

        val props = mutableMapOf<String, String>()
        for (tagMatch in META_TAG_REGEX.findAll(html)) {
            val tagBody = tagMatch.value
            val property = extractAttribute(tagBody, "property")
                ?: extractAttribute(tagBody, "name")
                ?: continue
            val normalizedProp = property.trim().lowercase()
            if (!normalizedProp.startsWith("og:")) continue

            val content = extractAttribute(tagBody, "content")?.let(::decodeBasicEntities)?.trim()
            if (!content.isNullOrEmpty() && normalizedProp !in props) {
                props[normalizedProp] = content
            }
        }

        return CaptureItem.WebBookmark(
            url = sourceUrl,
            ogTitle = props["og:title"],
            ogDescription = props["og:description"],
            ogImageUrl = props["og:image"],
        )
    }

    suspend fun parseFromStream(
        sourceUrl: String,
        timeoutMs: Long = DEFAULT_TIMEOUT_MS,
        fetchHtml: suspend (String) -> String,
    ): CaptureItem.WebBookmark {
        val html = withTimeoutOrNull(timeoutMs) {
            runCatching { fetchHtml(sourceUrl) }.getOrNull()
        } ?: ""
        return parseHtml(sourceUrl, html)
    }

    private fun extractAttribute(tag: String, attrName: String): String? {
        val regex = Regex("""\b$attrName\s*=\s*(?:"([^"]*)"|'([^']*)')""", RegexOption.IGNORE_CASE)
        val match = regex.find(tag) ?: return null
        return match.groupValues[1].ifEmpty { match.groupValues[2] }
    }

    private fun decodeBasicEntities(value: String): String =
        value
            .replace("&amp;", "&")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
            .replace("&lt;", "<")
            .replace("&gt;", ">")

    companion object {
        const val DEFAULT_TIMEOUT_MS: Long = 3_000L
        private val META_TAG_REGEX = Regex("""<meta\b[^>]*>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
    }
}
