package com.yaan.app.navigation

sealed interface DeepLinkTarget {
    val destination: YaanDestination

    data class NoteDetail(val noteId: String) : DeepLinkTarget {
        override val destination: YaanDestination = YaanDestination.Notes
    }

    data class TaskDetail(val taskId: String) : DeepLinkTarget {
        override val destination: YaanDestination = YaanDestination.Plan
    }

    data class AskQuery(val query: String) : DeepLinkTarget {
        override val destination: YaanDestination = YaanDestination.AskYaan
    }

    data object VoiceCapture : DeepLinkTarget {
        override val destination: YaanDestination = YaanDestination.Home
    }
}

sealed interface DeepLinkParseResult {
    data class Valid(val target: DeepLinkTarget) : DeepLinkParseResult
    data class Invalid(val reason: String) : DeepLinkParseResult
}

/**
 * Parses and validates internal `yaan://` deep-link URIs into type-safe [DeepLinkTarget] routes (#159).
 */
object DeepLinkRouter {
    const val SCHEME: String = "yaan"
    const val MAX_QUERY_LENGTH: Int = 1024
    const val MAX_ID_LENGTH: Int = 128

    private val SAFE_ID_REGEX = Regex("""^[A-Za-z0-9._-]+$""")

    fun parse(rawUri: String): DeepLinkParseResult {
        val trimmed = rawUri.trim()
        if (trimmed.isEmpty()) {
            return DeepLinkParseResult.Invalid("Deep link URI cannot be blank")
        }
        if (trimmed.any { it.isISOControl() }) {
            return DeepLinkParseResult.Invalid("Deep link URI contains invalid control characters")
        }

        val schemeDelimiter = trimmed.indexOf("://")
        if (schemeDelimiter <= 0) {
            return DeepLinkParseResult.Invalid("Missing yaan:// scheme")
        }
        val scheme = trimmed.substring(0, schemeDelimiter).lowercase()
        if (scheme != SCHEME) {
            return DeepLinkParseResult.Invalid("Unsupported URI scheme: $scheme")
        }

        val afterScheme = trimmed.substring(schemeDelimiter + 3).substringBefore('#')
        if (afterScheme.contains('\\')) {
            return DeepLinkParseResult.Invalid("Backslashes are forbidden in deep link URIs")
        }

        val queryIdx = afterScheme.indexOf('?')
        val authorityAndPath = if (queryIdx >= 0) afterScheme.substring(0, queryIdx) else afterScheme
        val rawQuery = if (queryIdx >= 0) afterScheme.substring(queryIdx + 1) else ""

        if (rawQuery.length > MAX_QUERY_LENGTH) {
            return DeepLinkParseResult.Invalid("Query payload exceeds $MAX_QUERY_LENGTH characters")
        }

        val slashIdx = authorityAndPath.indexOf('/')
        val host = (if (slashIdx >= 0) authorityAndPath.substring(0, slashIdx) else authorityAndPath).lowercase()
        val rawPath = if (slashIdx >= 0) authorityAndPath.substring(slashIdx + 1) else ""

        val pathSegments = if (rawPath.isEmpty()) {
            emptyList()
        } else {
            rawPath.split('/')
        }

        if (hasPathTraversal(rawPath, pathSegments)) {
            return DeepLinkParseResult.Invalid("Path traversal sequences are not allowed")
        }

        return when (host) {
            "notes" -> parseEntityRoute(pathSegments) { id -> DeepLinkTarget.NoteDetail(noteId = id) }
            "tasks" -> parseEntityRoute(pathSegments) { id -> DeepLinkTarget.TaskDetail(taskId = id) }
            "ask" -> parseAskRoute(pathSegments, rawQuery)
            "voice" -> {
                if (pathSegments.isNotEmpty()) {
                    DeepLinkParseResult.Invalid("Voice deep link does not accept extra path segments")
                } else {
                    DeepLinkParseResult.Valid(DeepLinkTarget.VoiceCapture)
                }
            }
            else -> DeepLinkParseResult.Invalid("Unknown deep link host: $host")
        }
    }

    private inline fun parseEntityRoute(
        segments: List<String>,
        build: (String) -> DeepLinkTarget,
    ): DeepLinkParseResult {
        if (segments.size != 1) {
            return DeepLinkParseResult.Invalid("Expected single identifier segment")
        }
        val decodedId = decodePercentComponent(segments[0], plusAsSpace = false)
            ?: return DeepLinkParseResult.Invalid("Malformed percent encoding in entity ID")
        if (decodedId.isEmpty() || decodedId.length > MAX_ID_LENGTH || decodedId == "." || decodedId == ".." || !SAFE_ID_REGEX.matches(decodedId)) {
            return DeepLinkParseResult.Invalid("Invalid route identifier parameter")
        }
        return DeepLinkParseResult.Valid(build(decodedId))
    }

    private fun parseAskRoute(segments: List<String>, rawQuery: String): DeepLinkParseResult {
        if (segments.isNotEmpty()) {
            return DeepLinkParseResult.Invalid("Ask route does not accept path segments")
        }
        if (rawQuery.isEmpty()) {
            return DeepLinkParseResult.Invalid("Ask route requires non-empty 'q' parameter")
        }
        val params = parseQueryParams(rawQuery)
            ?: return DeepLinkParseResult.Invalid("Malformed query encoding")
        val q = params["q"]?.trim().orEmpty()
        if (q.isEmpty() || q.length > MAX_QUERY_LENGTH) {
            return DeepLinkParseResult.Invalid("Ask query 'q' must be 1..$MAX_QUERY_LENGTH characters")
        }
        return DeepLinkParseResult.Valid(DeepLinkTarget.AskQuery(query = q))
    }

    private fun hasPathTraversal(rawPath: String, segments: List<String>): Boolean {
        val lowerRaw = rawPath.lowercase()
        if (".." in lowerRaw || "%2e%2e" in lowerRaw || "%2f" in lowerRaw || "%5c" in lowerRaw) {
            return true
        }
        return segments.any { seg ->
            val decoded = decodePercentComponent(seg, plusAsSpace = false) ?: return@any true
            decoded.isEmpty() || decoded == "." || decoded == ".." || '/' in decoded || '\\' in decoded
        }
    }

    private fun parseQueryParams(rawQuery: String): Map<String, String>? {
        val map = linkedMapOf<String, String>()
        for (pair in rawQuery.split('&')) {
            if (pair.isEmpty()) continue
            val eqIdx = pair.indexOf('=')
            val rawKey = if (eqIdx >= 0) pair.substring(0, eqIdx) else pair
            val rawVal = if (eqIdx >= 0) pair.substring(eqIdx + 1) else ""
            val key = decodePercentComponent(rawKey, plusAsSpace = true) ?: return null
            val value = decodePercentComponent(rawVal, plusAsSpace = true) ?: return null
            map[key] = value
        }
        return map
    }

    private fun decodePercentComponent(input: String, plusAsSpace: Boolean): String? {
        val out = StringBuilder(input.length)
        var i = 0
        while (i < input.length) {
            val ch = input[i]
            when {
                plusAsSpace && ch == '+' -> {
                    out.append(' ')
                    i++
                }
                ch == '%' -> {
                    if (i + 2 >= input.length) return null
                    val hi = input[i + 1].digitToIntOrNull(16) ?: return null
                    val lo = input[i + 2].digitToIntOrNull(16) ?: return null
                    val byteVal = (hi shl 4) or lo
                    if (byteVal < 0x20 && byteVal != 0x09) return null
                    out.append(byteVal.toChar())
                    i += 3
                }
                else -> {
                    out.append(ch)
                    i++
                }
            }
        }
        return out.toString()
    }
}
