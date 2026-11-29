package com.yaan.feature.memory.graph

import com.yaan.core.domain.model.Note
import com.yaan.core.domain.model.Task
import com.yaan.core.domain.model.VaultTag
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class SemanticTagGraphClustererTest {

    @Test
    fun `builds tag co-occurrence adjacency map and returns top 3 Jaccard-related entities`() {
        val clusterer = SemanticTagGraphClusterer()

        val notes = listOf(
            Note(
                id = "n_hub",
                title = "Core Architecture",
                contentCiphertext = "Hub",
                tags = listOf(VaultTag("kmp"), VaultTag("sync"), VaultTag("crypto"))
            ),
            Note(
                id = "n_exact_2",
                title = "Sync Spec",
                contentCiphertext = "Match 2 of 3",
                tags = listOf(VaultTag("kmp"), VaultTag("sync"))
            ),
            Note(
                id = "n_one",
                title = "Key Derivation",
                contentCiphertext = "Match 1 of 4",
                tags = listOf(VaultTag("crypto"), VaultTag("argon2"))
            ),
            Note(
                id = "n_unrelated",
                title = "Groceries",
                contentCiphertext = "Milk",
                tags = listOf(VaultTag("shopping"))
            ),
        )

        val tasks = listOf(
            Task(id = "t_all_3", title = "Audit #kmp #sync #crypto"),
            Task(id = "t_two_wide", title = "Review #kmp #sync #mobile #perf"),
        )

        val graph = clusterer.buildGraph(notes = notes, tasks = tasks)

        // Co-occurrence map links kmp <-> sync twice cleanly
        assertTrue((graph.coOccurrenceAdjacency["kmp"]?.get("sync") ?: 0) >= 3)

        val related = graph.findRelated(targetId = "n_hub", limit = 3)
        assertEquals(3, related.size)
        // t_all_3 has Jaccard 1.0, n_exact_2 has 2/3=0.67, t_two_wide has 2/5=0.40
        assertEquals(listOf("t_all_3", "n_exact_2", "t_two_wide"), related.map { it.entity.id })
        assertEquals(1.0, related[0].jaccardSimilarity, 1e-6)
        assertTrue(related[1].jaccardSimilarity > related[2].jaccardSimilarity)
    }
}
