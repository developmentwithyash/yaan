package com.yaan.core.domain.task

sealed interface DependencyResolutionResult {
    data class Resolved(val executionOrder: List<String>) : DependencyResolutionResult
    data class CycleDetected(val cycleTrace: List<String>) : DependencyResolutionResult
}

/**
 * Three-color DFS dependency resolver detecting circular prerequisite deadlocks (Issue #142).
 */
class TaskDependencyResolver {

    private enum class Color {
        UNVISITED,
        VISITING,
        VISITED,
    }

    fun resolve(dependencies: Map<String, List<String>>): DependencyResolutionResult {
        val allNodes = linkedSetOf<String>().apply {
            addAll(dependencies.keys)
            dependencies.values.forEach { addAll(it) }
        }
        val color = mutableMapOf<String, Color>()
        val path = mutableListOf<String>()
        val order = mutableListOf<String>()

        fun dfs(node: String): List<String>? {
            color[node] = Color.VISITING
            path.add(node)

            for (prereq in dependencies[node].orEmpty()) {
                when (color[prereq] ?: Color.UNVISITED) {
                    Color.VISITING -> {
                        val cycleStart = path.indexOf(prereq)
                        return path.subList(cycleStart, path.size).toList() + prereq
                    }
                    Color.UNVISITED -> {
                        val nestedCycle = dfs(prereq)
                        if (nestedCycle != null) return nestedCycle
                    }
                    Color.VISITED -> Unit
                }
            }

            path.removeAt(path.lastIndex)
            color[node] = Color.VISITED
            order.add(node)
            return null
        }

        for (node in allNodes) {
            if ((color[node] ?: Color.UNVISITED) == Color.UNVISITED) {
                val cycle = dfs(node)
                if (cycle != null) {
                    return DependencyResolutionResult.CycleDetected(cycle)
                }
            }
        }

        return DependencyResolutionResult.Resolved(order)
    }
}
