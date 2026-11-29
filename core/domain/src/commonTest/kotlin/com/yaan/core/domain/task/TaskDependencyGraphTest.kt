package com.yaan.core.domain.task

import com.yaan.core.common.result.YaanError
import com.yaan.core.common.result.YaanResult
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

class TaskDependencyGraphTest {

    @Test
    fun testAcyclicDependenciesResolveBlockingTasksAndOrder() {
        val graph = TaskDependencyGraph()
        assertTrue(graph.addDependency(taskId = "deploy", dependsOnId = "build").isSuccess)
        assertTrue(graph.addDependency(taskId = "build", dependsOnId = "compile").isSuccess)
        assertTrue(graph.addDependency(taskId = "deploy", dependsOnId = "qa").isSuccess)

        assertEquals(listOf("build", "qa"), graph.getBlockingTasks("deploy"))
        assertEquals(listOf("compile"), graph.getBlockingTasks("build"))
        assertEquals(emptyList(), graph.getBlockingTasks("compile"))

        val order = graph.topologicalOrder()
        assertTrue(order.indexOf("compile") < order.indexOf("build"))
        assertTrue(order.indexOf("build") < order.indexOf("deploy"))
        assertTrue(order.indexOf("qa") < order.indexOf("deploy"))
    }

    @Test
    fun testCircularAndSelfDependencyReturnsCircularDependencyError() {
        val graph = TaskDependencyGraph()
        assertTrue(graph.addDependency("A", "B").isSuccess)
        assertTrue(graph.addDependency("B", "C").isSuccess)

        val cycleResult = graph.addDependency("C", "A")
        val failure = assertIs<YaanResult.Failure>(cycleResult)
        assertIs<YaanError.CircularDependencyError>(failure.error)

        val selfResult = graph.addDependency("X", "X")
        val selfFailure = assertIs<YaanResult.Failure>(selfResult)
        assertIs<YaanError.CircularDependencyError>(selfFailure.error)
    }
}
