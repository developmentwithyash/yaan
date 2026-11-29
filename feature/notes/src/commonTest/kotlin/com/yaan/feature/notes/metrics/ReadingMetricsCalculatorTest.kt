package com.yaan.feature.notes.metrics

import com.yaan.feature.notes.NoteEditorState
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ReadingMetricsCalculatorTest {

    @Test
    fun `calculates 200 wpm reading time and Flesch-Kincaid grade across text complexity levels`() {
        val empty = ReadingMetricsCalculator.calculate("")
        assertEquals(0, empty.wordCount)
        assertEquals(0, empty.estimatedReadingMinutes)
        assertEquals(0.0, empty.fleschKincaidGrade)

        val shortSimple = "Cat sat on mat. Dog ran to park. Sun is out now."
        val shortMetrics = ReadingMetricsCalculator.calculate(shortSimple)
        assertEquals(12, shortMetrics.wordCount)
        assertEquals(1, shortMetrics.estimatedReadingMinutes)
        assertTrue(shortMetrics.fleschKincaidGrade < 5.0, "Simple sentences should be low grade: ${shortMetrics.fleschKincaidGrade}")

        val medium400Words = List(400) { "project" }.joinToString(" ") + "."
        val mediumMetrics = ReadingMetricsCalculator.calculate(medium400Words)
        assertEquals(400, mediumMetrics.wordCount)
        assertEquals(2, mediumMetrics.estimatedReadingMinutes)

        val academic = """
            Cryptographic epistemological verification necessitates deterministic state reconciliation
            across asynchronous distributed topologies notwithstanding adversarial partitioning.
            Computational complexity escalates commensurately with Byzantine fault-tolerance guarantees.
        """.trimIndent()
        val academicMetrics = ReadingMetricsCalculator.calculate(academic)
        assertTrue(academicMetrics.fleschKincaidGrade >= 12.0, "Academic text should yield high FK grade: ${academicMetrics.fleschKincaidGrade}")
        assertTrue(
            academicMetrics.difficultyLabel == ReadingDifficulty.ADVANCED ||
                academicMetrics.difficultyLabel == ReadingDifficulty.ACADEMIC
        )

        val state = NoteEditorState.fromContent(title = "Paper", content = medium400Words)
        assertEquals(2, state.readingMetrics.estimatedReadingMinutes)
    }
}
