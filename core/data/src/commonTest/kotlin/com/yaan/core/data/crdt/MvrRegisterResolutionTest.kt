package com.yaan.core.data.crdt

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class MvrRegisterResolutionTest {

    @Test
    fun testDeterministicConflictResolutionIsOrderIndependent() {
        val regA = MvrRegister<String>().set("from-A", "nodeA")
        val regB = MvrRegister<String>().set("from-B-higher", "nodeB")
            .let { reg -> MvrRegister(listOf(MvrVersion("from-B-higher", reg.versions.first().clock.increment("nodeB")))) }

        val mergedAB = regA.merge(regB)
        val mergedBA = regB.merge(regA)
        assertTrue(mergedAB.isConflict)

        // Higher Lamport sum wins deterministically regardless of merge order
        val resolvedAB = mergedAB.resolveDeterministic()
        val resolvedBA = mergedBA.resolveDeterministic()
        assertNotNull(resolvedAB)
        assertEquals(resolvedAB, resolvedBA)
        assertEquals("from-B-higher", resolvedAB.value)

        // Equal Lamport sum breaks tie lexicographically by node ID
        val tieA = MvrRegister<String>().set("valA", "node-alpha")
        val tieB = MvrRegister<String>().set("valB", "node-beta")
        val tieMerged = tieA.merge(tieB)
        val customResolved = tieMerged.resolve { versions -> versions.minBy { it.value } }
        assertEquals("valA", customResolved?.value)
        assertEquals("valB", tieMerged.resolveDeterministic()?.value) // node-beta > node-alpha
    }

    @Test
    fun testPruneIfExceedsCapsConcurrentVersionsDeterministically() {
        val v1 = MvrVersion("v1", VectorClock(mapOf("n1" to 1L)))
        val v2 = MvrVersion("v2", VectorClock(mapOf("n2" to 2L)))
        val v3 = MvrVersion("v3", VectorClock(mapOf("n3" to 3L)))
        val v4 = MvrVersion("v4", VectorClock(mapOf("n4" to 4L)))
        val bloated = MvrRegister(listOf(v1, v2, v3, v4))

        val pruned = bloated.pruneIfExceeds(2)
        assertEquals(2, pruned.versions.size)
        assertTrue(pruned.versions.contains(v4))
        assertTrue(pruned.versions.contains(v3))

        val single = bloated.pruneIfExceeds(1)
        assertFalse(single.isConflict)
        assertEquals(listOf("v4"), single.values)

        assertFailsWith<IllegalArgumentException> { bloated.pruneIfExceeds(0) }
    }
}
