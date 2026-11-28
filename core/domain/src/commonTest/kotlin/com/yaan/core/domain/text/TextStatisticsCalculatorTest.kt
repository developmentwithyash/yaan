package com.yaan.core.domain.text

import kotlin.test.Test
import kotlin.test.assertEquals

class TextStatisticsCalculatorTest {

    @Test
    fun `empty text yields zero counts and zero reading time`() {
        val stats = TextStatisticsCalculator.calculate("")

        assertEquals(0, stats.characterCount)
        assertEquals(0, stats.characterCountWithoutSpaces)
        assertEquals(0, stats.wordCount)
        assertEquals(0, stats.lineCount)
        assertEquals(0, stats.estimatedReadingTimeMinutes)
        assertEquals(0, stats.estimatedReadingTimeSeconds)
    }

    @Test
    fun `whitespace and punctuation-only tokens yield zero words`() {
        val stats = TextStatisticsCalculator.calculate("   \n\t --- ... !!! ???  ")

        assertEquals(23, stats.characterCount)
        assertEquals(12, stats.characterCountWithoutSpaces)
        assertEquals(0, stats.wordCount)
        assertEquals(2, stats.lineCount)
        assertEquals(0, stats.estimatedReadingTimeMinutes)
    }

    @Test
    fun `counts multilingual words, punctuation, and multiline text accurately`() {
        val sample = "Café résumé naïve!\nनमस्ते दुनिया — 2026\nEnd-to-end test."
        val stats = TextStatisticsCalculator.calculate(sample)

        assertEquals(sample.length, stats.characterCount)
        assertEquals(8, stats.wordCount) // Café, résumé, naïve!, नमस्ते, दुनिया, 2026, End-to-end, test.
        assertEquals(3, stats.lineCount)
        assertEquals(1, stats.estimatedReadingTimeMinutes)
    }

    @Test
    fun `computes reading time using 200 words per minute ceiling`() {
        val words200 = (1..200).joinToString(" ") { "word" }
        val words201 = (1..201).joinToString(" ") { "word" }
        val words450 = (1..450).joinToString(" ") { "word" }

        assertEquals(1, TextStatisticsCalculator.calculate(words200).estimatedReadingTimeMinutes)
        assertEquals(60, TextStatisticsCalculator.calculate(words200).estimatedReadingTimeSeconds)
        assertEquals(2, TextStatisticsCalculator.calculate(words201).estimatedReadingTimeMinutes)
        assertEquals(3, TextStatisticsCalculator.calculate(words450).estimatedReadingTimeMinutes)
    }
}
