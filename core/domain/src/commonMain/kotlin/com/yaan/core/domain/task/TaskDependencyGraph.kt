package com.yaan.core.domain.task

import com.yaan.core.common.result.YaanError
import com.yaan.core.common.result.YaanResult

/**
 * Directed Acyclic Graph (DAG) tracking blocking dependencies between tasks with cycle protection (Issue #100).
 * Edge `(taskId -> dependsOnId)` means `taskId` is blocked by `dependsOnId`.
 */
class TaskDependencyGraph {

    private val blockersByTask = linkedMapOf<String, LinkedHashSet<String>>()
    private val allNodes = linkedSetOf<String>()

    fun addDependency(taskId: String, dependsOnId: String): YaanResult<Unit> {
        if (taskId.isBlank() || dependsOnId.isBlank()) {
            return YaanResult.Failure(
                YaanError.ValidationError("taskId", "Task IDs cannot be blank")
            )
        }
        if (taskId == dependsOnId) {
            return YaanResult.Failure(
                YaanError.CircularDependencyError(
                    message = "Task '$taskId' cannot depend on itself",
                    cyclePath = listOf(taskId, taskId)
                )
            )
        }

        val pathFromDependsOnToTask = findPath(start = dependsOnId, target = taskId)
        if (pathFromDependsOnToTask != null) {
            val cycle = listOf(taskId) + pathFromDependsOnToTask
            return YaanResult.Failure(
                YaanError.CircularDependencyError(
                    message = "Circular dependency detected: ${cycle.joinToString(" -> ")}",
                    cyclePath = cycle
                )
            )
        }

        allNodes.add(taskId)
        allNodes.add(dependsOnId)
        blockersByTask.getOrPut(taskId) { linkedSetOf() }.add(dependsOnId)
        return YaanResult.Success(Unit)
    }

    fun getBlockingTasks(taskId: String): List<String> =
        blockersByTask[taskId]?.toList() ?: emptyList()

    fun topologicalOrder(): List<String> {
        val state = mutableMapOf<String, Int>() // 0 = unvisited, 1 = visiting, 2 = visited
        val result = mutableListOf<String>()

        fun dfs(node: String) {
            when (state[node] ?: 0) {
                2 -> return
                1 -> return
            }
            state[node] = 1
            for (dep in blockersByTask[node].orEmpty()) {
                dfs(dep)
            }
            state[node] = 2
            result.add(node)
        }

        for (node in allNodes) {
            if ((state[node] ?: 0) == 0) {
                dfs(node)
            }
        }
        return result
    }

    private fun findPath(start: String, target: String): List<String>? {
        val visited = mutableSetOf<String>()
        val stack = mutableListOf<String>()

        fun dfs(current: String): Boolean {
            if (!visited.add(current)) return false
            stack.add(current)
            if (current == target) return true
            for (next in blockersByTask[current].orEmpty()) {
                if (dfs(next)) return true
            }
            stack.removeAt(stack.lastIndex)
            return false
        }

        return if (dfs(start)) stack else null
    }
}
