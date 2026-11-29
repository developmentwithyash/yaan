package com.yaan.feature.briefing.digest

import com.yaan.core.data.repository.InMemoryNoteRepository
import com.yaan.core.data.repository.InMemoryTaskRepository
import com.yaan.core.domain.model.Note
import com.yaan.core.domain.model.Task
import com.yaan.core.domain.model.TaskStatus
import com.yaan.core.domain.model.VaultTag
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.days

class WeeklyExecutiveDigestGeneratorTest {

    @Test
    fun `aggregates 7-day completed tasks and top 5 note categories into markdown summary`() = runTest {
        val now = Instant.fromEpochMilliseconds(1_700_000_000_000L)
        val taskRepo = InMemoryTaskRepository()
        val noteRepo = InMemoryNoteRepository()

        // Within 7d: 2 completed, 1 pending; Outside 7d: 1 old completed (ignored)
        taskRepo.upsertTask(
            Task(
                id = "t1",
                title = "Ship E2EE Sync",
                status = TaskStatus.COMPLETED,
                completedAt = now - 1.days,
                createdAt = now - 2.days
            )
        )
        taskRepo.upsertTask(
            Task(
                id = "t2",
                title = "Finalize Audit",
                status = TaskStatus.COMPLETED,
                completedAt = now - 6.days,
                createdAt = now - 6.days
            )
        )
        taskRepo.upsertTask(
            Task(
                id = "t3",
                title = "Prepare Demo",
                status = TaskStatus.PENDING,
                createdAt = now - 2.days
            )
        )
        taskRepo.upsertTask(
            Task(
                id = "t_old",
                title = "Legacy Migration",
                status = TaskStatus.COMPLETED,
                completedAt = now - 10.days,
                createdAt = now - 12.days
            )
        )

        val categoryCounts = listOf(
            "architecture" to 4,
            "security" to 3,
            "voice" to 3,
            "android" to 2,
            "backend" to 2,
            "misc" to 1,
        )
        var noteIdx = 0
        for ((tag, count) in categoryCounts) {
            repeat(count) {
                noteRepo.upsertNote(
                    Note(
                        id = "n_${noteIdx++}",
                        title = "Highlight $tag #$it",
                        contentCiphertext = "Summary $tag",
                        tags = listOf(VaultTag(tag)),
                        createdAt = now - 2.days,
                        updatedAt = now - 2.days
                    )
                )
            }
        }
        // Old note outside 7d should not inflate category count
        noteRepo.upsertNote(
            Note(
                id = "n_old",
                title = "Stale note",
                contentCiphertext = "Old",
                tags = listOf(VaultTag("legacy")),
                createdAt = now - 9.days,
                updatedAt = now - 9.days
            )
        )

        val generator = WeeklyExecutiveDigestGenerator(taskRepo, noteRepo, clockNow = { now })
        val digest = generator.generate()

        assertEquals(2, digest.completedCount)
        assertEquals(5, digest.topCategories.size)
        assertEquals("architecture", digest.topCategories.first().name)
        assertFalse(digest.topCategories.any { it.name == "legacy" || it.name == "misc" })
        assertTrue(digest.markdownSummary.contains("Weekly Executive Digest"))
        assertTrue(digest.markdownSummary.contains("Ship E2EE Sync"))
        assertFalse(digest.markdownSummary.contains("Legacy Migration"))
    }
}
