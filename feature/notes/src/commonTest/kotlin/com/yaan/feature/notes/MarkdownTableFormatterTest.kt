package com.yaan.feature.notes

import kotlin.test.Test
import kotlin.test.assertEquals

class MarkdownTableFormatterTest {

    @Test
    fun `formats unaligned markdown table with max column widths and aligned pipes`() {
        val raw = """
            | Name|Role|Location |
            |---|---|---|
            |Alice|Staff Engineer|NYC|
            | Bob |PM | San Francisco |
        """.trimIndent()

        val expected = """
            | Name  | Role           | Location      |
            | ----- | -------------- | ------------- |
            | Alice | Staff Engineer | NYC           |
            | Bob   | PM             | San Francisco |
        """.trimIndent()

        assertEquals(expected, MarkdownTableFormatter.format(raw))
    }

    @Test
    fun `preserves header alignment markers and pads to column width`() {
        val raw = """
            | Left | Center | Right | Default |
            |:---|:---:|---:|---|
            | a | middle | 123456 | x |
        """.trimIndent()

        val expected = """
            | Left | Center | Right  | Default |
            | :--- | :----: | -----: | ------- |
            | a    | middle | 123456 | x       |
        """.trimIndent()

        assertEquals(expected, MarkdownTableFormatter.format(raw))
    }

    @Test
    fun `normalizes mismatched cell counts and empty cells cleanly`() {
        val raw = """
            | Col1 | Col2 |
            | --- | --- |
            | onlyone |
            | | empty_first | extra_cell |
        """.trimIndent()

        val expected = """
            | Col1    | Col2        |            |
            | ------- | ----------- | ---------- |
            | onlyone |             |            |
            |         | empty_first | extra_cell |
        """.trimIndent()

        assertEquals(expected, MarkdownTableFormatter.format(raw))
    }

    @Test
    fun `supports tables without outer pipes and respects escaped pipes in cells`() {
        val raw = """
            Expr | Meaning
            --- | ---
            a \| b | Logical OR
        """.trimIndent()

        val expected = """
            | Expr   | Meaning    |
            | ------ | ---------- |
            | a \| b | Logical OR |
        """.trimIndent()

        assertEquals(expected, MarkdownTableFormatter.format(raw))
    }

    @Test
    fun `formatDocument normalizes embedded tables while preserving prose and fenced code blocks`() {
        val doc = """
            # Weekly Sync

            | Item|Owner|
            |---|---|
            |API|Yash|

            ```markdown
            | Do | Not |
            |---|---|
            |Touch|Code|
            ```

            Done.
        """.trimIndent()

        val expected = """
            # Weekly Sync

            | Item | Owner |
            | ---- | ----- |
            | API  | Yash  |

            ```markdown
            | Do | Not |
            |---|---|
            |Touch|Code|
            ```

            Done.
        """.trimIndent()

        assertEquals(expected, MarkdownTableFormatter.formatDocument(doc))
    }

    @Test
    fun `returns blank or non-table input unchanged`() {
        assertEquals("", MarkdownTableFormatter.format(""))
        assertEquals("   ", MarkdownTableFormatter.format("   "))
        val prose = "Just a normal paragraph without pipes."
        assertEquals(prose, MarkdownTableFormatter.format(prose))
    }
}
