package com.yaan.feature.notes

/**
 * Formats and normalizes ASCII Markdown tables with aligned pipes, column padding,
 * preserved header alignments, and mismatched cell-count normalization (#167).
 */
object MarkdownTableFormatter {

    private enum class ColumnAlignment {
        NONE,
        LEFT,
        CENTER,
        RIGHT,
    }

    private const val MIN_COLUMN_WIDTH = 3
    private val SEPARATOR_CELL_REGEX = Regex("""^:?-{1,}:?$""")

    /**
     * Formats a standalone Markdown table string. Returns [rawTable] unchanged if blank
     * or if the input does not represent a valid Markdown table with a header separator row.
     */
    fun format(rawTable: String): String {
        if (rawTable.isBlank()) return rawTable
        val lines = rawTable.lines()
        val formatted = formatTableLines(lines) ?: return rawTable
        return formatted.joinToString("\n")
    }

    /**
     * Scans a Markdown document and formats every top-level Markdown table block
     * while leaving prose and fenced code blocks untouched.
     */
    fun formatDocument(markdown: String): String {
        if (markdown.isEmpty()) return markdown
        val lines = markdown.lines()
        val output = mutableListOf<String>()
        var i = 0
        var activeFenceChar: Char? = null
        var activeFenceLength = 0

        while (i < lines.size) {
            val line = lines[i]
            val trimmedStart = line.trimStart()

            if (activeFenceChar != null) {
                output.add(line)
                if (isClosingFence(trimmedStart, activeFenceChar, activeFenceLength)) {
                    activeFenceChar = null
                    activeFenceLength = 0
                }
                i++
                continue
            }

            val fence = parseOpeningFence(trimmedStart)
            if (fence != null) {
                activeFenceChar = fence.first
                activeFenceLength = fence.second
                output.add(line)
                i++
                continue
            }

            if (i + 1 < lines.size && looksLikeTableStart(lines[i], lines[i + 1])) {
                val tableStart = i
                var end = i + 2
                while (end < lines.size && lines[end].isNotBlank() && '|' in lines[end]) {
                    end++
                }
                val tableSlice = lines.subList(tableStart, end)
                val formatted = formatTableLines(tableSlice)
                if (formatted != null) {
                    output.addAll(formatted)
                    i = end
                    continue
                }
            }

            output.add(line)
            i++
        }

        return output.joinToString("\n")
    }

    private fun looksLikeTableStart(headerLine: String, separatorLine: String): Boolean {
        if ('|' !in headerLine || '|' !in separatorLine) return false
        val sepCells = splitCells(separatorLine)
        return sepCells.isNotEmpty() && sepCells.all { SEPARATOR_CELL_REGEX.matches(it) }
    }

    private fun formatTableLines(rawLines: List<String>): List<String>? {
        val nonBlankLines = rawLines.filter { it.isNotBlank() }
        if (nonBlankLines.size < 2) return null

        val parsedRows = nonBlankLines.map(::splitCells)
        val separatorRow = parsedRows[1]
        if (separatorRow.isEmpty() || !separatorRow.all { SEPARATOR_CELL_REGEX.matches(it) }) {
            return null
        }

        val columnCount = parsedRows.maxOf { it.size }.coerceAtLeast(1)
        val alignments = List(columnCount) { col ->
            parseAlignment(separatorRow.getOrElse(col) { "---" })
        }

        val normalizedRows = parsedRows.map { row ->
            List(columnCount) { col -> row.getOrElse(col) { "" } }
        }

        val columnWidths = IntArray(columnCount) { col ->
            val minAlignmentWidth = when (alignments[col]) {
                ColumnAlignment.NONE -> MIN_COLUMN_WIDTH
                ColumnAlignment.LEFT, ColumnAlignment.RIGHT -> MIN_COLUMN_WIDTH + 1
                ColumnAlignment.CENTER -> MIN_COLUMN_WIDTH + 2
            }
            val maxContentWidth = normalizedRows
                .filterIndexed { rowIdx, _ -> rowIdx != 1 }
                .maxOfOrNull { it[col].length }
                ?: 0
            maxOf(minAlignmentWidth, maxContentWidth)
        }

        return normalizedRows.mapIndexed { rowIdx, row ->
            val formattedCells = row.mapIndexed { col, cell ->
                if (rowIdx == 1) {
                    formatSeparatorCell(alignments[col], columnWidths[col])
                } else {
                    cell.padEnd(columnWidths[col], ' ')
                }
            }
            "| ${formattedCells.joinToString(" | ")} |"
        }
    }

    private fun splitCells(rawLine: String): List<String> {
        var trimmed = rawLine.trim()
        if (trimmed.isEmpty()) return emptyList()

        if (trimmed.startsWith('|')) {
            trimmed = trimmed.substring(1)
        }
        if (hasUnescapedTrailingPipe(trimmed)) {
            trimmed = trimmed.substring(0, trimmed.length - 1)
        }

        val cells = mutableListOf<String>()
        val current = StringBuilder()
        var i = 0
        while (i < trimmed.length) {
            val ch = trimmed[i]
            if (ch == '\\' && i + 1 < trimmed.length) {
                current.append(ch).append(trimmed[i + 1])
                i += 2
                continue
            }
            if (ch == '|') {
                cells.add(current.toString().trim())
                current.clear()
            } else {
                current.append(ch)
            }
            i++
        }
        cells.add(current.toString().trim())
        return cells
    }

    private fun hasUnescapedTrailingPipe(text: String): Boolean {
        if (!text.endsWith('|')) return false
        var backslashes = 0
        var idx = text.length - 2
        while (idx >= 0 && text[idx] == '\\') {
            backslashes++
            idx--
        }
        return backslashes % 2 == 0
    }

    private fun parseAlignment(cell: String): ColumnAlignment {
        val leftColon = cell.startsWith(':')
        val rightColon = cell.endsWith(':')
        return when {
            leftColon && rightColon -> ColumnAlignment.CENTER
            leftColon -> ColumnAlignment.LEFT
            rightColon -> ColumnAlignment.RIGHT
            else -> ColumnAlignment.NONE
        }
    }

    private fun formatSeparatorCell(alignment: ColumnAlignment, width: Int): String = when (alignment) {
        ColumnAlignment.NONE -> "-".repeat(width)
        ColumnAlignment.LEFT -> ":" + "-".repeat((width - 1).coerceAtLeast(1))
        ColumnAlignment.RIGHT -> "-".repeat((width - 1).coerceAtLeast(1)) + ":"
        ColumnAlignment.CENTER -> ":" + "-".repeat((width - 2).coerceAtLeast(1)) + ":"
    }

    private fun parseOpeningFence(trimmedStart: String): Pair<Char, Int>? {
        if (trimmedStart.length < 3) return null
        val ch = trimmedStart[0]
        if (ch != '`' && ch != '~') return null
        var count = 0
        while (count < trimmedStart.length && trimmedStart[count] == ch) {
            count++
        }
        if (count < 3) return null
        if (ch == '`' && trimmedStart.substring(count).contains('`')) return null
        return ch to count
    }

    private fun isClosingFence(trimmedStart: String, fenceChar: Char, minLength: Int): Boolean {
        if (trimmedStart.length < minLength || trimmedStart[0] != fenceChar) return false
        var count = 0
        while (count < trimmedStart.length && trimmedStart[count] == fenceChar) {
            count++
        }
        return count >= minLength && trimmedStart.substring(count).isBlank()
    }
}
