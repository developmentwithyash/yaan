package com.yaan.feature.notes

import com.yaan.core.domain.model.Note
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class WikiLinkParserTest {

    @Test
    fun `extracts standard and aliased wiki links with normalized slugs`() {
        val markdown = """
            Review [[Project Roadmap]] and coordinate with [[Q4 OKRs|Quarterly Goals]].
            Also check [[Architecture#Sync Layer|Sync Design]].
        """.trimIndent()

        val links = WikiLinkParser.parse(markdown)

        assertEquals(3, links.size)
        assertEquals("Project Roadmap", links[0].target)
        assertEquals("project-roadmap", links[0].targetSlug)
        assertEquals(null, links[0].alias)
        assertEquals("Project Roadmap", links[0].displayText)

        assertEquals("Q4 OKRs", links[1].target)
        assertEquals("q4-okrs", links[1].targetSlug)
        assertEquals("Quarterly Goals", links[1].alias)
        assertEquals("Quarterly Goals", links[1].displayText)

        assertEquals("Architecture#Sync Layer", links[2].target)
        assertEquals("architecture", links[2].targetSlug)
        assertEquals("Sync Design", links[2].alias)
    }

    @Test
    fun `ignores escaped brackets, inline code spans, and fenced code blocks`() {
        val markdown = """
            Escaped: \[[Not A Link]] and double-escaped: \\[[Real Escaped Link]]
            Inline code: `[[Inline Code Link]]` and ``[[Double Backtick]]``
            ```kotlin
            val example = "[[Fenced Code Link]]"
            ```
            ~~~
            [[Tilde Fenced Link]]
            ~~~
            Valid after fence: [[Valid Target]]
        """.trimIndent()

        val links = WikiLinkParser.parse(markdown)

        assertEquals(listOf("Real Escaped Link", "Valid Target"), links.map { it.target })
    }

    @Test
    fun `handles malformed, empty, multiline, and nested brackets safely`() {
        val markdown = """
            Empty: [[]] and [[   ]] and [[|Only Alias]]
            Unclosed: [[Dangling link without end
            Multiline: [[Line One
            Line Two]]
            Nested open: [[Outer [[Inner Link]] trailing]]
            Single brackets: [regular markdown](https://yaan.app) and [[Outer [Bracket] Note]]
        """.trimIndent()

        val links = WikiLinkParser.parse(markdown)

        assertEquals(
            listOf("Inner Link", "Outer [Bracket] Note"),
            links.map { it.target },
        )
    }

    @Test
    fun `builds bidirectional BacklinkIndex and traverses cycles safely`() {
        val noteA = Note(
            id = "note-a",
            title = "Alpha Note",
            contentCiphertext = "Links to [[Beta Note]] and self [[Alpha Note]] and missing [[Ghost Topic]].",
        )
        val noteB = Note(
            id = "note-b",
            title = "Beta Note",
            contentCiphertext = "References [[Alpha Note|Alpha]] and [[Gamma Note]].",
        )
        val noteC = Note(
            id = "note-c",
            title = "Gamma Note",
            contentCiphertext = "Closes loop back to [[Alpha Note]].",
        )

        val index = BacklinkIndex.build(listOf(noteA, noteB, noteC))

        // Backlinks for Alpha Note (excluding self by default)
        assertEquals(setOf("note-b", "note-c"), index.referencingNotesForNote("note-a"))
        // Including self when requested
        assertEquals(setOf("note-a", "note-b", "note-c"), index.referencingNotesForNote("note-a", includeSelf = true))
        // Unresolved target slug still tracked in backlinks
        assertEquals(setOf("note-a"), index.referencingNotesForTitle("Ghost Topic"))
        // Outgoing targets
        assertEquals(setOf("beta-note", "alpha-note", "ghost-topic"), index.outgoingTargetsForNote("note-a"))

        // Cycle-safe graph traversal from note-a should visit note-b and note-c without infinite recursion
        val reachable = index.reachableNoteIds("note-a")
        assertEquals(setOf("note-b", "note-c"), reachable)
        assertTrue(index.reachableNoteIds("non-existent").isEmpty())
    }
}
