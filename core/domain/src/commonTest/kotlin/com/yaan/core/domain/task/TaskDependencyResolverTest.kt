package com.yaan.core.domain.task

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

class TaskDependencyResolverTest {

    @Test
    fun testResolvesValidExecutionOrderAndDetectsCircularDeadlockTrace() {
        val resolver = TaskDependencyResolver()

        val acyclic = resolver.resolve(
            dependencies = mapOf(
                "ship" to listOf("test", "docs"),
                "test" to listOf("code"),
                "docs" to listOf("code"),
                "code" to emptyList()
            )
        )
        val resolved = assertIs<DependencyResolutionResult.Resolved>(acyclic)
        assertTrue(resolved.executionOrder.indexOf("code") < resolved.executionOrder.indexOf("test"))
        assertTrue(resolved.executionOrder.indexOf("test") < resolved.executionOrder.indexOf("ship"))

        val cyclic = resolver.resolve(
            dependencies = mapOf(
                "A" to listOf("B"),
                "B" to listOf("C"),
                "C" to listOf("A")
            )
        )
        val deadlock = assertIs<DependencyResolutionResult.CycleDetected>(cyclic)
        assertEquals(deadlock.cycleTrace.first(), deadlock.cycleTrace.last())
        assertTrue(deadlock.cycleTrace.size >= 4)
    }
}
