package com.yaan.core.domain.ai

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class PromptTemplateEngineTest {

    @Test
    fun testRenderVariablesEscapingAndEmptyStrings() {
        val engine = PromptTemplateEngine()
        val template = "Hello {{name}}, context: {{snippet}}, escaped: \\{{literal}}"
        val rendered = engine.render(
            template = template,
            variables = mapOf("name" to "Yash", "snippet" to "")
        )
        assertEquals("Hello Yash, context: , escaped: {{literal}}", rendered)
        assertEquals(setOf("name", "snippet"), engine.extractVariables(template))
    }

    @Test
    fun testMissingRequiredVariableFailsFast() {
        val engine = PromptTemplateEngine()
        val ex = assertFailsWith<MissingTemplateVariableException> {
            engine.render(
                template = "Summarize {{noteTitle}} by {{author}}",
                variables = mapOf("noteTitle" to "Q4 Roadmap")
            )
        }
        assertTrue(ex.missingVariables.contains("author"))
    }
}
