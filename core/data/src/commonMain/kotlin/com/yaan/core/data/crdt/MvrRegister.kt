package com.yaan.core.data.crdt

import kotlinx.serialization.Serializable

/**
 * Multi-Value Register (MVR) CRDT: Holds multiple values in case of concurrent offline edits.
 */
@Serializable
data class MvrVersion<T>(
    val value: T,
    val clock: VectorClock,
)

@Serializable
data class MvrRegister<T>(
    val versions: List<MvrVersion<T>> = emptyList()
) {
    fun set(value: T, nodeId: String): MvrRegister<T> {
        val mergedClock = versions.map { it.clock }.fold(VectorClock()) { acc, c -> acc.merge(c) }
        val newClock = mergedClock.increment(nodeId)
        return MvrRegister(listOf(MvrVersion(value, newClock)))
    }

    fun merge(other: MvrRegister<T>): MvrRegister<T> {
        val combined = this.versions + other.versions
        val survivors = mutableListOf<MvrVersion<T>>()

        for (v1 in combined) {
            val isOverridden = combined.any { v2 ->
                v1 != v2 && v2.clock.compare(v1.clock) == ClockComparison.AFTER
            }
            if (!isOverridden && !survivors.contains(v1)) {
                survivors.add(v1)
            }
        }

        return MvrRegister(survivors)
    }

    val isConflict: Boolean get() = versions.size > 1
    val values: List<T> get() = versions.map { it.value }

    fun resolve(tieBreaker: (List<MvrVersion<T>>) -> MvrVersion<T>): MvrVersion<T>? {
        if (versions.isEmpty()) return null
        if (versions.size == 1) return versions.first()
        return tieBreaker(versions)
    }

    fun resolveDeterministic(): MvrVersion<T>? = resolve { candidates ->
        candidates.maxWith(deterministicComparator())
    }

    fun pruneIfExceeds(maxVersions: Int): MvrRegister<T> {
        require(maxVersions >= 1) { "maxVersions must be >= 1, was $maxVersions" }
        if (versions.size <= maxVersions) return this
        val retained = versions
            .sortedWith(deterministicComparator().reversed())
            .take(maxVersions)
        return MvrRegister(retained)
    }

    private fun deterministicComparator(): Comparator<MvrVersion<T>> = Comparator { a, b ->
        val sumA = a.clock.clocks.values.sum()
        val sumB = b.clock.clocks.values.sum()
        val sumCmp = sumA.compareTo(sumB)
        if (sumCmp != 0) return@Comparator sumCmp
        val keySigA = a.clock.clocks.entries.sortedBy { it.key }.joinToString(",") { "${it.key}:${it.value}" }
        val keySigB = b.clock.clocks.entries.sortedBy { it.key }.joinToString(",") { "${it.key}:${it.value}" }
        val sigCmp = keySigA.compareTo(keySigB)
        if (sigCmp != 0) return@Comparator sigCmp
        a.value.toString().compareTo(b.value.toString())
    }
}
