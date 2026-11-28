package com.yaan.core.domain.text

/**
 * Pure domain writing statistics for note drafting and preview metrics.
 */
data class TextStatistics(
    val characterCount: Int = 0,
    val characterCountWithoutSpaces: Int = 0,
    val wordCount: Int = 0,
    val lineCount: Int = 0,
    val estimatedReadingTimeMinutes: Int = 0,
    val estimatedReadingTimeSeconds: Int = 0,
)

/**
 * Pure-Kotlin multilingual text statistics calculator using a 200 WPM reading standard.
 */
object TextStatisticsCalculator {
    const val DEFAULT_WORDS_PER_MINUTE = 200

    private val WHITESPACE_REGEX = Regex("""\s+""")

    fun calculate(
        text: String,
        wordsPerMinute: Int = DEFAULT_WORDS_PER_MINUTE,
    ): TextStatistics {
        require(wordsPerMinute > 0) { "wordsPerMinute must be positive, was $wordsPerMinute" }
        if (text.isEmpty()) {
            return TextStatistics()
        }

        val charCount = text.length
        val nonSpaceCharCount = text.count { !it.isWhitespace() }
        val lineCount = text.lines().size

        val trimmed = text.trim()
        val wordCount = if (trimmed.isEmpty()) {
            0
        } else {
            WHITESPACE_REGEX.split(trimmed)
                .count { token -> token.any { ch -> ch.isLetterOrDigit() } }
        }

        val readingSeconds = if (wordCount == 0) {
            0
        } else {
            (wordCount * 60 + wordsPerMinute - 1) / wordsPerMinute
        }
        val readingMinutes = if (wordCount == 0) {
            0
        } else {
            (wordCount + wordsPerMinute - 1) / wordsPerMinute
        }

        return TextStatistics(
            characterCount = charCount,
            characterCountWithoutSpaces = nonSpaceCharCount,
            wordCount = wordCount,
            lineCount = lineCount,
            estimatedReadingTimeMinutes = readingMinutes,
            estimatedReadingTimeSeconds = readingSeconds,
        )
    }
}
