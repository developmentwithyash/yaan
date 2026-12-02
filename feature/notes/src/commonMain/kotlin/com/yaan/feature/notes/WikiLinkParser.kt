package com.yaan.feature.notes

import com.yaan.core.domain.model.Note

/**
 * Represents a parsed `[[Target]]` or `[[Target|Alias]]` wiki-style backlink reference.
 */
data class WikiLink(
    val target: String,
    val targetSlug: String,
    val alias: String? = null,
    val rawText: String,
    val startOffset: Int,
    val endOffset: Int,
) {
    val displayText: String
        get() = alias ?: target
}

/**
 * Offline parser for `[[Target]]` and `[[Target|Alias]]` wiki links.
 * Ignores escaped brackets (`\[[...]]`), inline code spans, fenced code blocks,
 * multiline/unclosed links, and empty targets.
 */
object WikiLinkParser {

    private val NON_SLUG_CHAR_REGEX = Regex("""[^a-z0-9_-]+""")
    private val MULTI_DASH_REGEX = Regex("""-{2,}""")

    fun normalizeSlug(title: String): String {
        val baseTitle = title.substringBefore('#').trim().lowercase()
        if (baseTitle.isEmpty()) return ""
        return baseTitle
            .replace(NON_SLUG_CHAR_REGEX, "-")
            .replace(MULTI_DASH_REGEX, "-")
            .trim('-')
    }

    fun parse(markdown: String): List<WikiLink> {
        if (markdown.isEmpty()) return emptyList()

        val results = mutableListOf<WikiLink>()
        val n = markdown.length
        var i = 0

        while (i < n) {
            // 1. Fenced code block at start of line (``` or ~~~ with optional up to 3 leading spaces)
            if (isAtLineStart(markdown, i)) {
                val fenceEnd = trySkipFencedCodeBlock(markdown, i)
                if (fenceEnd > i) {
                    i = fenceEnd
                    continue
                }
            }

            val ch = markdown[i]

            // 2. Backslash escape: skip escaped character so \[[...]] is ignored while \\[[...]] is parsed
            if (ch == '\\' && i + 1 < n) {
                i += 2
                continue
            }

            // 3. Inline code span: `...` or ``...``
            if (ch == '`') {
                i = skipInlineCodeSpan(markdown, i)
                continue
            }

            // 4. Opening wiki-link bracket [[
            if (ch == '[' && i + 1 < n && markdown[i + 1] == '[') {
                val parsedEnd = tryParseWikiLink(markdown, i, results)
                i = parsedEnd
                continue
            }

            i++
        }

        return results
    }

    private fun tryParseWikiLink(
        markdown: String,
        openStart: Int,
        out: MutableList<WikiLink>,
    ): Int {
        val n = markdown.length
        var j = openStart + 2

        while (j < n) {
            val c = markdown[j]
            if (c == '\n' || c == '\r') {
                // Reject multiline unclosed brackets; resume after opening [[
                return openStart + 2
            }
            if (c == '\\' && j + 1 < n) {
                j += 2
                continue
            }
            if (c == '[' && j + 1 < n && markdown[j + 1] == '[') {
                // Nested `[[` encountered before closing `]]`: abandon malformed outer prefix at inner `[[`
                return j
            }
            if (c == ']' && j + 1 < n && markdown[j + 1] == ']') {
                val inner = markdown.substring(openStart + 2, j)
                val pipeIndex = inner.indexOf('|')
                val target = (if (pipeIndex >= 0) inner.substring(0, pipeIndex) else inner).trim()
                val alias = if (pipeIndex >= 0) {
                    inner.substring(pipeIndex + 1).trim().takeIf { it.isNotEmpty() }
                } else {
                    null
                }
                val slug = normalizeSlug(target)
                if (target.isNotEmpty() && slug.isNotEmpty()) {
                    out.add(
                        WikiLink(
                            target = target,
                            targetSlug = slug,
                            alias = alias,
                            rawText = markdown.substring(openStart, j + 2),
                            startOffset = openStart,
                            endOffset = j + 2,
                        )
                    )
                }
                return j + 2
            }
            j++
        }

        // Unclosed [[ at EOF
        return openStart + 2
    }

    private fun isAtLineStart(text: String, index: Int): Boolean =
        index == 0 || text[index - 1] == '\n'

    private fun trySkipFencedCodeBlock(text: String, lineStart: Int): Int {
        val n = text.length
        var cursor = lineStart
        var spaces = 0
        while (cursor < n && text[cursor] == ' ' && spaces < 3) {
            cursor++
            spaces++
        }
        if (cursor >= n) return lineStart

        val fenceChar = text[cursor]
        if (fenceChar != '`' && fenceChar != '~') return lineStart

        var fenceLen = 0
        while (cursor + fenceLen < n && text[cursor + fenceLen] == fenceChar) {
            fenceLen++
        }
        if (fenceLen < 3) return lineStart

        // Move to end of opening fence line
        var pos = cursor + fenceLen
        while (pos < n && text[pos] != '\n') {
            pos++
        }
        if (pos < n) pos++ // skip '\n'

        // Scan subsequent lines for closing fence
        while (pos < n) {
            var lineCursor = pos
            var indent = 0
            while (lineCursor < n && text[lineCursor] == ' ' && indent < 3) {
                lineCursor++
                indent++
            }
            var closeLen = 0
            while (lineCursor + closeLen < n && text[lineCursor + closeLen] == fenceChar) {
                closeLen++
            }
            var afterFence = lineCursor + closeLen
            while (afterFence < n && (text[afterFence] == ' ' || text[afterFence] == '\t' || text[afterFence] == '\r')) {
                afterFence++
            }
            if (closeLen >= fenceLen && (afterFence >= n || text[afterFence] == '\n')) {
                return if (afterFence < n) afterFence + 1 else n
            }
            while (pos < n && text[pos] != '\n') {
                pos++
            }
            if (pos < n) pos++
        }

        return n
    }

    private fun skipInlineCodeSpan(text: String, start: Int): Int {
        val n = text.length
        var tickCount = 0
        while (start + tickCount < n && text[start + tickCount] == '`') {
            tickCount++
        }
        var pos = start + tickCount
        while (pos < n) {
            if (text[pos] == '`') {
                var run = 0
                while (pos + run < n && text[pos + run] == '`') {
                    run++
                }
                if (run == tickCount) {
                    return pos + run
                }
                pos += run
            } else {
                pos++
            }
        }
        // Unclosed backtick run: skip opening ticks only
        return start + tickCount
    }
}

/**
 * Bidirectional reference index mapping normalized target slugs to referencing note IDs
 * and supporting cycle-safe graph traversal.
 */
class BacklinkIndex private constructor(
    val outgoingLinks: Map<String, Set<String>>,
    val backlinks: Map<String, Set<String>>,
    val titleSlugToNoteIds: Map<String, Set<String>>,
    private val noteIdToTitleSlug: Map<String, String>,
) {

    fun outgoingTargetsForNote(noteId: String): Set<String> =
        outgoingLinks[noteId].orEmpty()

    fun referencingNotesForSlug(slug: String): Set<String> {
        val normalized = WikiLinkParser.normalizeSlug(slug)
        if (normalized.isEmpty()) return emptySet()
        return backlinks[normalized].orEmpty()
    }

    fun referencingNotesForTitle(title: String): Set<String> =
        referencingNotesForSlug(title)

    fun referencingNotesForNote(noteId: String, includeSelf: Boolean = false): Set<String> {
        val slug = noteIdToTitleSlug[noteId] ?: return emptySet()
        val refs = backlinks[slug].orEmpty()
        return if (includeSelf) refs else refs.filterTo(linkedSetOf()) { it != noteId }
    }

    /**
     * Performs a cycle-safe breadth-first traversal of resolved outgoing note references
     * starting from [startNoteId], returning reachable note IDs (excluding [startNoteId]).
     */
    fun reachableNoteIds(startNoteId: String, maxDepth: Int = Int.MAX_VALUE): Set<String> {
        if (startNoteId !in noteIdToTitleSlug || maxDepth <= 0) return emptySet()

        val visited = linkedSetOf(startNoteId)
        val reachable = linkedSetOf<String>()
        val queue = ArrayDeque<Pair<String, Int>>()
        queue.addLast(startNoteId to 0)

        while (queue.isNotEmpty()) {
            val (currentId, depth) = queue.removeFirst()
            if (depth >= maxDepth) continue

            val targets = outgoingLinks[currentId].orEmpty()
            for (targetSlug in targets) {
                val targetIds = titleSlugToNoteIds[targetSlug].orEmpty()
                for (nextId in targetIds) {
                    if (visited.add(nextId)) {
                        reachable.add(nextId)
                        queue.addLast(nextId to (depth + 1))
                    }
                }
            }
        }

        return reachable
    }

    companion object {
        fun build(notes: List<Note>): BacklinkIndex {
            val outgoing = linkedMapOf<String, MutableSet<String>>()
            val incoming = linkedMapOf<String, MutableSet<String>>()
            val slugToIds = linkedMapOf<String, MutableSet<String>>()
            val idToSlug = linkedMapOf<String, String>()

            for (note in notes) {
                val titleSlug = WikiLinkParser.normalizeSlug(note.title)
                if (titleSlug.isNotEmpty()) {
                    idToSlug[note.id] = titleSlug
                    slugToIds.getOrPut(titleSlug) { linkedSetOf() }.add(note.id)
                }

                val parsedLinks = WikiLinkParser.parse(note.contentCiphertext)
                val targetSlugs = outgoing.getOrPut(note.id) { linkedSetOf() }
                for (link in parsedLinks) {
                    targetSlugs.add(link.targetSlug)
                    incoming.getOrPut(link.targetSlug) { linkedSetOf() }.add(note.id)
                }
            }

            return BacklinkIndex(
                outgoingLinks = outgoing.mapValues { it.value.toSet() },
                backlinks = incoming.mapValues { it.value.toSet() },
                titleSlugToNoteIds = slugToIds.mapValues { it.value.toSet() },
                noteIdToTitleSlug = idToSlug.toMap(),
            )
        }
    }
}
