package com.yaan.core.domain.validation

import com.yaan.core.domain.model.Note

data class NoteDuplicateCandidate(
    val firstNoteId: String,
    val secondNoteId: String,
    val similarity: Double,
)

/**
 * Pure domain duplicate detector using Jaccard token/shingle similarity (Issue #139).
 */
object NoteDuplicateDetector {

    const val DEFAULT_SIMILARITY_THRESHOLD = 0.85

    fun jaccardSimilarity(first: Note, second: Note, ngramSize: Int = 2): Double {
        val textA = "${first.title} ${first.contentCiphertext}".trim()
        val textB = "${second.title} ${second.contentCiphertext}".trim()
        return jaccardTextSimilarity(textA, textB, ngramSize)
    }

    fun jaccardTextSimilarity(textA: String, textB: String, ngramSize: Int = 2): Double {
        require(ngramSize >= 1) { "ngramSize must be >= 1" }
        val gramsA = buildNgrams(textA, ngramSize)
        val gramsB = buildNgrams(textB, ngramSize)
        if (gramsA.isEmpty() && gramsB.isEmpty()) return if (textA.isBlank() && textB.isBlank()) 1.0 else 0.0
        if (gramsA.isEmpty() || gramsB.isEmpty()) return 0.0
        val intersection = gramsA.intersect(gramsB).size.toDouble()
        val union = gramsA.union(gramsB).size.toDouble()
        return if (union == 0.0) 0.0 else intersection / union
    }

    fun findDuplicates(
        notes: List<Note>,
        threshold: Double = DEFAULT_SIMILARITY_THRESHOLD,
        ngramSize: Int = 2,
    ): List<NoteDuplicateCandidate> {
        require(threshold.isFinite() && threshold in 0.0..1.0) { "threshold ($threshold) must be in 0.0..1.0" }
        val duplicates = mutableListOf<NoteDuplicateCandidate>()
        for (i in notes.indices) {
            for (j in i + 1 until notes.size) {
                val similarity = jaccardSimilarity(notes[i], notes[j], ngramSize)
                if (similarity >= threshold) {
                    duplicates.add(
                        NoteDuplicateCandidate(
                            firstNoteId = notes[i].id,
                            secondNoteId = notes[j].id,
                            similarity = similarity
                        )
                    )
                }
            }
        }
        return duplicates
    }

    private fun buildNgrams(raw: String, n: Int): Set<String> {
        val tokens = raw.lowercase()
            .split(Regex("""\s+"""))
            .map { it.trim { ch -> !ch.isLetterOrDigit() } }
            .filter { it.isNotEmpty() }
        if (tokens.isEmpty()) return emptySet()
        if (tokens.size <= n) return setOf(tokens.joinToString(" "))
        val grams = linkedSetOf<String>()
        for (i in 0..tokens.size - n) {
            grams.add(tokens.subList(i, i + n).joinToString(" "))
        }
        return grams
    }
}
