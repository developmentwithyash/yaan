package com.yaan.feature.capture

import com.yaan.core.data.crypto.Sha256PureKotlin

/**
 * Sliding-window content deduplicator preventing accidental multi-tap duplicate draft submissions (#121).
 */
class QuickCaptureDeduplicator(
    private val windowMs: Long = DEFAULT_WINDOW_MS,
) {
    private val recentSubmissions = mutableMapOf<String, Long>()

    fun isDuplicate(content: String, timestampMs: Long): Boolean {
        val normalized = normalize(content)
        if (normalized.isEmpty()) return false

        pruneExpired(timestampMs)

        val key = Sha256PureKotlin.digest(normalized.encodeToByteArray()).joinToString("") { b ->
            val v = b.toInt() and 0xFF
            v.toString(16).padStart(2, '0')
        }

        val previousMs = recentSubmissions[key]
        if (previousMs != null && (timestampMs - previousMs) in 0 until windowMs) {
            return true
        }
        recentSubmissions[key] = timestampMs
        return false
    }

    private fun pruneExpired(nowMs: Long) {
        val iterator = recentSubmissions.entries.iterator()
        while (iterator.hasNext()) {
            val entry = iterator.next()
            if (nowMs - entry.value >= windowMs) {
                iterator.remove()
            }
        }
    }

    private fun normalize(raw: String): String =
        raw.trim().replace(WHITESPACE_REGEX, " ")

    companion object {
        const val DEFAULT_WINDOW_MS: Long = 5_000L
        private val WHITESPACE_REGEX = Regex("""\s+""")
    }
}
