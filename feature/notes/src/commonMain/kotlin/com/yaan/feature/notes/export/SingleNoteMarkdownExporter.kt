package com.yaan.feature.notes.export

import com.yaan.core.domain.model.Note

data class ExportedMarkdownFile(
    val filename: String,
    val content: String,
)

/**
 * Serializes a single Note entity to YAML frontmatter + Markdown document with safe filenames (#128).
 */
class SingleNoteMarkdownExporter {

    fun sanitizeFilename(title: String, fallbackId: String = "untitled-note"): String {
        val slug = title
            .lowercase()
            .replace(UNSAFE_CHAR_REGEX, "-")
            .replace(MULTI_DASH_REGEX, "-")
            .trim('-')

        val safeBase = slug.ifEmpty {
            fallbackId.replace(UNSAFE_ID_CHAR_REGEX, "_").ifBlank { "untitled-note" }
        }.take(MAX_FILENAME_BASE_LENGTH)

        return "$safeBase.md"
    }

    fun export(note: Note): ExportedMarkdownFile {
        val filename = sanitizeFilename(note.title, fallbackId = note.id)
        val markdown = buildString {
            appendLine("---")
            appendLine("id: \"${escapeYaml(note.id)}\"")
            appendLine("title: \"${escapeYaml(note.title)}\"")
            appendLine("created_at: ${note.createdAt}")
            appendLine("updated_at: ${note.updatedAt}")
            appendLine("pinned: ${note.isPinned}")
            if (note.tags.isEmpty()) {
                appendLine("tags: []")
            } else {
                appendLine("tags:")
                note.tags.forEach { tag ->
                    appendLine("  - ${escapeYaml(tag.name)}")
                }
            }
            appendLine("---")
            appendLine()
            appendLine(note.contentCiphertext)
        }

        return ExportedMarkdownFile(
            filename = filename,
            content = markdown,
        )
    }

    private fun escapeYaml(value: String): String =
        value
            .replace("\\", "\\\\")
            .replace("\"", "\\\"")
            .replace("\r", " ")
            .replace("\n", " ")

    companion object {
        private const val MAX_FILENAME_BASE_LENGTH = 80
        private val UNSAFE_CHAR_REGEX = Regex("""[^a-z0-9_-]+""")
        private val MULTI_DASH_REGEX = Regex("""-{2,}""")
        private val UNSAFE_ID_CHAR_REGEX = Regex("""[^A-Za-z0-9_-]+""")
    }
}
