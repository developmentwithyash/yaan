package com.yaan.feature.memory.retrieval

import com.yaan.core.domain.model.MemoryItem
import com.yaan.feature.memory.embedding.EmbeddingModelEngine
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours

class MemoryDecayScoringTest {

    private class EqualSimilarityEngine : EmbeddingModelEngine {
        override val dimension: Int = 4
        override suspend fun generateEmbedding(text: String): FloatArray = floatArrayOf(1.0f, 0.0f, 0.0f, 0.0f)
    }

    @Test
    fun `applies 30-day exponential decay bias while keeping pinned evergreen memories exempt`() = runBlocking {
        val now = Instant.fromEpochMilliseconds(1_700_000_000_000L)
        val retriever = SemanticMemoryRetriever(
            embeddingEngine = EqualSimilarityEngine(),
            halfLifeDays = 30.0,
            clockNow = { now }
        )

        val fresh = MemoryItem(
            id = "m_fresh",
            subject = "Sync",
            predicate = "protocol notes",
            confidenceScore = 0.9,
            createdAt = now - 2.hours,
            isPinned = false
        )
        val thirtyDayOld = MemoryItem(
            id = "m_30d",
            subject = "Sync",
            predicate = "architecture draft",
            confidenceScore = 0.9,
            createdAt = now - 30.days,
            isPinned = false
        )
        val pinnedOld = MemoryItem(
            id = "m_pinned",
            subject = "Sync",
            predicate = "master spec",
            confidenceScore = 0.9,
            createdAt = now - 180.days,
            isPinned = true
        )

        val results = retriever.retrieveRelevantMemories(
            query = "Sync",
            candidates = listOf(thirtyDayOld, pinnedOld, fresh),
            similarityThreshold = 0.30f
        )

        assertEquals(3, results.size)
        // Pinned evergreen stays 1.0, fresh (~2h) ~0.998, 30d old halves to ~0.5
        val byId = results.associateBy { it.memory.id }
        assertEquals(1.0f, byId.getValue("m_pinned").score, 0.01f)
        assertTrue(byId.getValue("m_fresh").score > 0.99f)
        assertEquals(0.5f, byId.getValue("m_30d").score, 0.02f)
    }
}
