package com.yaan.core.domain.validation

import com.yaan.core.domain.model.Note
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class NoteDuplicateDetectorTest {

    @Test
    fun testIdenticalAndNearDuplicateNotesFlaggedAboveThreshold() {
        val n1 = Note(
            id = "n1",
            title = "Weekly Architecture Sync",
            contentCiphertext = "Discuss encrypted SQLite schema indexing and battery budgets for Android workers"
        )
        val n2 = Note(
            id = "n2",
            title = "Weekly Architecture Sync",
            contentCiphertext = "Discuss encrypted SQLite schema indexing and battery budgets for Android workers today"
        )
        val n3 = Note(
            id = "n3",
            title = "Recipe",
            contentCiphertext = "Mix flour eggs sugar and bake for thirty minutes"
        )

        val sim12 = NoteDuplicateDetector.jaccardSimilarity(n1, n2)
        val sim13 = NoteDuplicateDetector.jaccardSimilarity(n1, n3)
        assertTrue(sim12 >= 0.85, "Expected high similarity, got $sim12")
        assertTrue(sim13 < 0.25, "Expected low similarity, got $sim13")

        val duplicates = NoteDuplicateDetector.findDuplicates(listOf(n1, n2, n3), threshold = 0.85)
        assertEquals(1, duplicates.size)
        assertEquals("n1", duplicates[0].firstNoteId)
        assertEquals("n2", duplicates[0].secondNoteId)
    }
}
