package com.yaan.feature.memory.graph

import com.yaan.core.domain.model.Note
import com.yaan.core.domain.model.Task

enum class VaultEntityKind {
    NOTE,
    TASK,
}

data class VaultGraphEntity(
    val id: String,
    val kind: VaultEntityKind,
    val title: String,
    val tags: Set<String>,
)

data class RelatedVaultEntity(
    val entity: VaultGraphEntity,
    val jaccardSimilarity: Double,
    val sharedTags: Set<String>,
)

data class SemanticTagGraph(
    val entities: List<VaultGraphEntity>,
    val coOccurrenceAdjacency: Map<String, Map<String, Int>>,
) {
    private val entitiesById = entities.associateBy { it.id }

    fun findRelated(targetId: String, limit: Int = 3): List<RelatedVaultEntity> {
        val target = entitiesById[targetId] ?: return emptyList()
        if (target.tags.isEmpty() || limit <= 0) return emptyList()

        return entities
            .asSequence()
            .filter { it.id != targetId && it.tags.isNotEmpty() }
            .mapNotNull { candidate ->
                val intersection = target.tags.intersect(candidate.tags)
                if (intersection.isEmpty()) return@mapNotNull null
                val unionSize = target.tags.union(candidate.tags).size
                val jaccard = intersection.size.toDouble() / unionSize.toDouble()
                RelatedVaultEntity(
                    entity = candidate,
                    jaccardSimilarity = jaccard,
                    sharedTags = intersection,
                )
            }
            .sortedWith(
                compareByDescending<RelatedVaultEntity> { it.jaccardSimilarity }
                    .thenByDescending { it.sharedTags.size }
                    .thenBy { it.entity.id }
            )
            .take(limit)
            .toList()
    }
}

/**
 * Builds a semantic tag co-occurrence graph across notes and tasks and computes Jaccard recommendations (#90).
 */
class SemanticTagGraphClusterer {

    fun buildGraph(
        notes: List<Note>,
        tasks: List<Task> = emptyList(),
        extraTaskTags: Map<String, Set<String>> = emptyMap(),
    ): SemanticTagGraph {
        val noteEntities = notes.map { note ->
            val tags = note.tags.mapNotNull { normalizeTag(it.name) }.toSet()
            VaultGraphEntity(
                id = note.id,
                kind = VaultEntityKind.NOTE,
                title = note.title,
                tags = tags,
            )
        }

        val taskEntities = tasks.map { task ->
            val inlineTags = extractInlineTags("${task.title} ${task.notes}")
            val manualTags = extraTaskTags[task.id].orEmpty().mapNotNull(::normalizeTag)
            VaultGraphEntity(
                id = task.id,
                kind = VaultEntityKind.TASK,
                title = task.title,
                tags = inlineTags + manualTags,
            )
        }

        val allEntities = noteEntities + taskEntities
        val adjacency = mutableMapOf<String, MutableMap<String, Int>>()

        for (entity in allEntities) {
            val tagList = entity.tags.toList()
            for (i in tagList.indices) {
                for (j in i + 1 until tagList.size) {
                    val a = tagList[i]
                    val b = tagList[j]
                    adjacency.getOrPut(a) { mutableMapOf() }[b] =
                        (adjacency[a]?.get(b) ?: 0) + 1
                    adjacency.getOrPut(b) { mutableMapOf() }[a] =
                        (adjacency[b]?.get(a) ?: 0) + 1
                }
            }
        }

        val frozenAdjacency = adjacency.mapValues { (_, neighbors) -> neighbors.toMap() }
        return SemanticTagGraph(entities = allEntities, coOccurrenceAdjacency = frozenAdjacency)
    }

    private fun extractInlineTags(text: String): Set<String> =
        HASHTAG_REGEX.findAll(text)
            .mapNotNull { normalizeTag(it.groupValues[1]) }
            .toSet()

    private fun normalizeTag(raw: String): String? =
        raw.trim().removePrefix("#").lowercase().takeIf { it.isNotEmpty() }

    companion object {
        private val HASHTAG_REGEX = Regex("""#([A-Za-z0-9_-]+)""")
    }
}
