package com.yaan.feature.memory.retrieval

import com.yaan.core.common.datetime.nowInstant
import com.yaan.core.domain.model.MemoryItem
import com.yaan.feature.memory.embedding.EmbeddingModelEngine
import com.yaan.feature.memory.embedding.LocalSemanticEmbeddingEngine
import kotlinx.datetime.Instant
import kotlin.math.exp
import kotlin.math.ln

data class ScoredMemory(
    val memory: MemoryItem,
    val score: Float
)

/**
 * Retrieves semantic memories relevant to a query using on-device vector similarity
 * modulated by exponential recency decay with half-life exemption for pinned memories (#108).
 */
class SemanticMemoryRetriever(
    private val embeddingEngine: EmbeddingModelEngine,
    private val halfLifeDays: Double = DEFAULT_HALF_LIFE_DAYS,
    private val clockNow: () -> Instant = { nowInstant() },
) {
    private val decayConstant: Double = if (halfLifeDays > 0.0) ln(2.0) / halfLifeDays else 0.0

    fun applyTemporalDecay(
        similarity: Float,
        createdAt: Instant,
        now: Instant = clockNow(),
        isExempt: Boolean = false,
    ): Float {
        if (isExempt || decayConstant <= 0.0) return similarity
        val deltaMillis = (now - createdAt).inWholeMilliseconds.coerceAtLeast(0L)
        val deltaDays = deltaMillis.toDouble() / MILLIS_PER_DAY
        val factor = exp(-decayConstant * deltaDays)
        return (similarity * factor).toFloat()
    }

    suspend fun retrieveRelevantMemories(
        query: String,
        candidates: List<MemoryItem>,
        similarityThreshold: Float = 0.70f,
        limit: Int = 10,
        exemptIds: Set<String> = emptySet(),
    ): List<ScoredMemory> {
        if (candidates.isEmpty() || query.isBlank()) {
            return emptyList()
        }

        val now = clockNow()
        val queryEmbedding = embeddingEngine.generateEmbedding(query)

        val scored = candidates.mapNotNull { candidate ->
            val candidateText = "${candidate.subject} ${candidate.predicate}".trim()
            if (candidateText.isBlank()) return@mapNotNull null

            val candidateEmbedding = embeddingEngine.generateEmbedding(candidateText)
            val rawSimilarity = LocalSemanticEmbeddingEngine.cosineSimilarity(queryEmbedding, candidateEmbedding)
            val decayedScore = applyTemporalDecay(
                similarity = rawSimilarity,
                createdAt = candidate.createdAt,
                now = now,
                isExempt = candidate.isPinned || candidate.id in exemptIds,
            )

            if (decayedScore >= similarityThreshold) {
                ScoredMemory(memory = candidate, score = decayedScore)
            } else {
                null
            }
        }

        return scored
            .sortedByDescending { it.score }
            .take(limit)
    }

    companion object {
        const val DEFAULT_HALF_LIFE_DAYS: Double = 30.0
        private const val MILLIS_PER_DAY: Double = 86_400_000.0
    }
}
