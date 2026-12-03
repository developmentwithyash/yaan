package com.yaan.feature.capture

/**
 * Structured report describing what [ContentSanitizer] removed from raw input.
 */
data class ContentSanitizationReport(
    val sanitizedText: String,
    val strippedAnsiSequences: Int = 0,
    val strippedControlChars: Int = 0,
    val strippedBidiChars: Int = 0,
    val strippedBinarySegments: Int = 0,
) {
    val hadModifications: Boolean
        get() = strippedAnsiSequences > 0 ||
            strippedControlChars > 0 ||
            strippedBidiChars > 0 ||
            strippedBinarySegments > 0
}

/**
 * Sanitizes incoming clipboard, share-sheet, and intent text for `:feature:capture` (#170).
 * Strips ANSI escape sequences, null bytes, C0/C1 control characters, Unicode bidirectional
 * spoofing overrides/isolates, and binary/replacement-character blobs while preserving tabs,
 * newlines, URLs, hashtags, emojis, and international Unicode scripts.
 */
object ContentSanitizer {

    // Matches ANSI OSC (\e] ... \a or ST), CSI (\e[ ... final), 8-bit CSI (\u009B ... final),
    // and two-byte ESC sequences (\e + byte in 0x40..0x5F).
    private val ANSI_OSC_REGEX = Regex("""\u001B\][^\u0007\u001B]*(?:\u0007|\u001B\\)""")
    private val ANSI_CSI_REGEX = Regex("""(?:\u001B\[|\u009B)[0-?]*[ -/]*[@-~]""")
    private val ANSI_ESC_REGEX = Regex("""\u001B[@-_]""")

    // Matches embedded base64 binary data URIs or runs of U+FFFD replacement characters
    private val DATA_URI_BINARY_REGEX = Regex("""data:[a-zA-Z0-9.+_-]+/[a-zA-Z0-9.+_-]+;base64,[A-Za-z0-9+/=]{16,}""")
    private val REPLACEMENT_BLOB_REGEX = Regex("""\uFFFD+""")

    private val BIDI_SPOOF_CHARS: Set<Char> = setOf(
        '\u061C', // Arabic Letter Mark
        '\u200E', // Left-to-Right Mark
        '\u200F', // Right-to-Left Mark
        '\u202A', // Left-to-Right Embedding
        '\u202B', // Right-to-Left Embedding
        '\u202C', // Pop Directional Formatting
        '\u202D', // Left-to-Right Override
        '\u202E', // Right-to-Left Override (Trojan Source)
        '\u2066', // Left-to-Right Isolate
        '\u2067', // Right-to-Left Isolate
        '\u2068', // First Strong Isolate
        '\u2069', // Pop Directional Isolate
        '\uFEFF', // BOM / Zero-Width No-Break Space
    )

    fun sanitize(raw: String): String = sanitizeWithReport(raw).sanitizedText

    fun sanitizeWithReport(raw: String): ContentSanitizationReport {
        if (raw.isEmpty()) {
            return ContentSanitizationReport(sanitizedText = "")
        }

        var working = raw
        var ansiCount = 0
        var binaryCount = 0

        // 1. Strip ANSI OSC, CSI, and single ESC sequences before control-char filtering
        working = ANSI_OSC_REGEX.replace(working) { ansiCount++; "" }
        working = ANSI_CSI_REGEX.replace(working) { ansiCount++; "" }
        working = ANSI_ESC_REGEX.replace(working) { ansiCount++; "" }

        // 2. Strip embedded base64 binary blobs and U+FFFD replacement-char bursts
        working = DATA_URI_BINARY_REGEX.replace(working) { binaryCount++; "" }
        working = REPLACEMENT_BLOB_REGEX.replace(working) { binaryCount++; "" }

        // 3. Normalize CRLF / CR line endings to LF before stripping remaining control chars
        working = working.replace("\r\n", "\n").replace('\r', '\n')

        // 4. Filter remaining C0/C1 control chars (preserving '\n' and '\t') & bidi spoofing chars
        var controlCount = 0
        var bidiCount = 0
        val out = StringBuilder(working.length)

        for (ch in working) {
            when {
                ch == '\n' || ch == '\t' -> out.append(ch)
                ch in BIDI_SPOOF_CHARS -> bidiCount++
                isDisallowedControl(ch) -> controlCount++
                else -> out.append(ch)
            }
        }

        return ContentSanitizationReport(
            sanitizedText = out.toString(),
            strippedAnsiSequences = ansiCount,
            strippedControlChars = controlCount,
            strippedBidiChars = bidiCount,
            strippedBinarySegments = binaryCount,
        )
    }

    private fun isDisallowedControl(ch: Char): Boolean {
        val code = ch.code
        return (code in 0x0000..0x001F) || code == 0x007F || (code in 0x0080..0x009F)
    }
}
