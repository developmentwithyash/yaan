package com.yaan.core.domain.ai

import com.yaan.core.common.result.YaanError
import com.yaan.core.common.result.YaanResult

class MissingTemplateVariableException(
    val missingVariables: List<String>
) : IllegalArgumentException("Missing required template variables: ${missingVariables.joinToString(", ")}")

/**
 * Lightweight mustache-style prompt template engine with missing-variable guards (Issue #116).
 * Supports `{{variable}}` placeholders and `\{{escaped}}` literal braces.
 */
class PromptTemplateEngine {

    private val escapedPlaceholder = "\u0000YAAN_ESCAPED_OPEN\u0000"
    private val variableRegex = Regex("""\{\{\s*([A-Za-z0-9_.-]+)\s*}}""")

    fun extractVariables(template: String): Set<String> {
        val unescaped = template.replace("\\{{", escapedPlaceholder)
        return variableRegex.findAll(unescaped)
            .map { it.groupValues[1] }
            .toCollection(linkedSetOf())
    }

    fun render(template: String, variables: Map<String, String>): String {
        val prepared = template.replace("\\{{", escapedPlaceholder)
        val missing = mutableListOf<String>()
        val rendered = variableRegex.replace(prepared) { match ->
            val key = match.groupValues[1]
            val value = variables[key]
            if (value == null) {
                missing.add(key)
                match.value
            } else {
                value
            }
        }
        if (missing.isNotEmpty()) {
            throw MissingTemplateVariableException(missing.distinct())
        }
        return rendered.replace(escapedPlaceholder, "{{")
    }

    fun renderSafe(template: String, variables: Map<String, String>): YaanResult<String> {
        return try {
            YaanResult.Success(render(template, variables))
        } catch (e: MissingTemplateVariableException) {
            YaanResult.Failure(
                YaanError.ValidationError(
                    field = e.missingVariables.firstOrNull() ?: "variables",
                    message = e.message ?: "Missing required template variables"
                )
            )
        }
    }
}
