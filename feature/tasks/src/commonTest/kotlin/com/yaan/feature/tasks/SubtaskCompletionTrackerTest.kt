package com.yaan.feature.tasks

import kotlin.test.Test
import kotlin.test.assertEquals

class SubtaskCompletionTrackerTest {

    @Test
    fun `calculates rounded completion percentage and handles empty checklists safely`() {
        val tracker = SubtaskCompletionTracker()

        val empty = tracker.calculateProgress(emptyList())
        assertEquals(0, empty.completedCount)
        assertEquals(0, empty.totalCount)
        assertEquals(0, empty.percentage)

        val oneOfThree = tracker.calculateProgress(
            listOf(
                SubtaskItem("s1", "Design schema", isCompleted = true),
                SubtaskItem("s2", "Write tests", isCompleted = false),
                SubtaskItem("s3", "Open PR", isCompleted = false),
            )
        )
        assertEquals(1, oneOfThree.completedCount)
        assertEquals(3, oneOfThree.totalCount)
        assertEquals(33, oneOfThree.percentage)

        val parsed = tracker.parseFromMarkdownChecklist(
            """
            - [x] Verify RED tests
            - [ ] Implement calculator
            * [X] Run gradle verify
            """.trimIndent()
        )
        val parsedProgress = tracker.calculateProgress(parsed)
        assertEquals(2, parsedProgress.completedCount)
        assertEquals(3, parsedProgress.totalCount)
        assertEquals(67, parsedProgress.percentage)
    }
}
