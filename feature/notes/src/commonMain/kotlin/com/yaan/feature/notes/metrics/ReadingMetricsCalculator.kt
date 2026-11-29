package com.yaan.feature.notes.metrics

import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.round

enum class ReadingDifficulty {
    VERY_EASY,
    EASY,
    STANDARD,
    ADVANCED,
    ACADEMIC,
}

data class ReadingMetrics(
    val wordCount: Int,
    val sentenceCount: Int,
    val syllableCount: Int,
    val estimatedReadingSeconds: Int,
    val estimatedReadingMinutes: Int,
    val fleschKincaidGrade: Double,
    val difficultyLabel: ReadingDifficulty,
)

/**
 * Computes estimated reading time (200 WPM) and Flesch-Kincaid grade difficulty (#141).
 */
object ReadingMetricsCalculator {
    const val STANDARD_WORDS_PER_MINUTE: Int = 200

    private val WORD_REGEX = Regex("""[A-Za-z0-9]+(?:['’-][A-Za-z0-9]+)*""")
    private val SENTENCE_SPLIT_REGEX = Regex("""[.!?]+""")
    private val VOWELS = setOf('a', 'e', 'i', 'o', 'u', 'y')

    fun calculate(text: String): ReadingMetrics {
        if (text.isBlank()) {
            return ReadingMetrics(
                wordCount = 0,
                sentenceCount = 0,
                syllableCount = 0,
                estimatedReadingSeconds = 0,
                estimatedReadingMinutes = 0,
                fleschKincaidGrade = 0.0,
                difficultyLabel = ReadingDifficulty.VERY_EASY,
            )
        }

        val words = WORD_REGEX.findAll(text).map { it.value }.toList()
        val wordCount = words.size
        if (wordCount == 0) {
            return ReadingMetrics(
                wordCount = 0,
                sentenceCount = 0,
                syllableCount = 0,
                estimatedReadingSeconds = 0,
                estimatedReadingMinutes = 0,
                fleschKincaidGrade = 0.0,
                difficultyLabel = ReadingDifficulty.VERY_EASY,
            )
        }

        val sentenceCount = max(1, SENTENCE_SPLIT_REGEX.split(text).count { it.isNotBlank() })
        val syllableCount = words.sumOf(::countSyllables)

        val rawFkGrade =
            (0.39 * (wordCount.toDouble() / sentenceCount.toDouble())) +
                (11.8 * (syllableCount.toDouble() / wordCount.toDouble())) -
                15.59
        val fkGrade = round(max(0.0, rawFkGrade) * 100.0) / 100.0

        val readingSeconds = ceil((wordCount.toDouble() * 60.0) / STANDARD_WORDS_PER_MINUTE.toDouble()).toInt()
        val readingMinutes = max(1, ceil(wordCount.toDouble() / STANDARD_WORDS_PER_MINUTE.toDouble()).toInt())

        val difficulty = when {
            fkGrade <= 5.0 -> ReadingDifficulty.VERY_EASY
            fkGrade <= 8.0 -> ReadingDifficulty.EASY
            fkGrade <= 11.0 -> ReadingDifficulty.STANDARD
            fkGrade <= 14.0 -> ReadingDifficulty.ADVANCED
            else -> ReadingDifficulty.ACADEMIC
        }

        return ReadingMetrics(
            wordCount = wordCount,
            sentenceCount = sentenceCount,
            syllableCount = syllableCount,
            estimatedReadingSeconds = readingSeconds,
            estimatedReadingMinutes = readingMinutes,
            fleschKincaidGrade = fkGrade,
            difficultyLabel = difficulty,
        )
    }

    internal fun countSyllables(rawWord: String): Int {
        val letters = rawWord.lowercase().filter { it in 'a'..'z' }
        if (letters.isEmpty()) return 1
        if (letters.length <= 3) return 1

        var groups = 0
        var prevVowel = false
        for (ch in letters) {
            val isVowel = ch in VOWELS
            if (isVowel && !prevVowel) {
                groups++
            }
            prevVowel = isVowel
        }

        val strippedE = if (letters.endsWith('e') && !letters.endsWith("le")) {
            groups - 1
        } else {
            groups
        }
        return max(1, strippedE)
    }
}

typealias ReadingTimeEstimator = ReadingMetricsCalculator
