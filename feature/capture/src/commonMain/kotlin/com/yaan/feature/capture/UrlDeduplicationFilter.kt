package com.yaan.feature.capture

import com.yaan.core.common.datetime.nowInstant
import com.yaan.core.common.result.YaanResult
import com.yaan.core.domain.model.Note
import com.yaan.core.domain.repository.NoteRepository
import kotlinx.datetime.Instant
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours

data class CaptureUrlResult(
    val note: Note,
    val canonicalUrl: String,
    val isDuplicate: Boolean,
)

/**
 * Canonicalizes captured URLs and deduplicates identical bookmarks captured within a sliding window (#86).
 */
class UrlDeduplicationFilter(
    private val noteRepository: NoteRepository,
    private val clockNow: () -> Instant = { nowInstant() },
) {
    fun canonicalizeUrl(rawUrl: String): String {
        val trimmed = rawUrl.trim()
        val schemeDelimiter = trimmed.indexOf("://")
        if (schemeDelimiter <= 0) return trimmed

        val scheme = trimmed.substring(0, schemeDelimiter).lowercase()
        val afterScheme = trimmed.substring(schemeDelimiter + 3)
        val withoutFragment = afterScheme.substringBefore('#')
        val queryIndex = withoutFragment.indexOf('?')
        val authorityAndPath = if (queryIndex >= 0) withoutFragment.substring(0, queryIndex) else withoutFragment
        val rawQuery = if (queryIndex >= 0) withoutFragment.substring(queryIndex + 1) else ""

        val slashIndex = authorityAndPath.indexOf('/')
        val authority = (if (slashIndex >= 0) authorityAndPath.substring(0, slashIndex) else authorityAndPath).lowercase()
        val rawPath = if (slashIndex >= 0) authorityAndPath.substring(slashIndex) else ""
        val normalizedPath = rawPath.trimEnd('/')

        val keptParams = rawQuery
            .split('&')
            .asSequence()
            .filter { it.isNotBlank() }
            .filterNot { param ->
                val key = param.substringBefore('=').lowercase()
                key.startsWith("utm_") || key in TRACKING_PARAMS
            }
            .sorted()
            .joinToString("&")

        return buildString {
            append(scheme).append("://").append(authority)
            if (normalizedPath.isNotEmpty()) append(normalizedPath)
            if (keptParams.isNotEmpty()) append('?').append(keptParams)
        }
    }

    suspend fun findRecentDuplicate(
        rawUrl: String,
        withinWindow: Duration = DEFAULT_DEDUP_WINDOW,
    ): Note? {
        val targetCanonical = canonicalizeUrl(rawUrl)
        val cutoff = clockNow() - withinWindow
        val notesResult = noteRepository.getNotes()
        val existingNotes = (notesResult as? YaanResult.Success)?.data ?: return null

        return existingNotes.firstOrNull { note ->
            val recordedAt = maxOf(note.createdAt, note.updatedAt)
            if (recordedAt < cutoff) return@firstOrNull false
            val extractedUrls = QuickCaptureParser.extractUrlPreviews(note.contentCiphertext)
            extractedUrls.any { canonicalizeUrl(it.url) == targetCanonical }
        }
    }

    suspend fun captureOrReturnExisting(
        rawUrl: String,
        withinWindow: Duration = DEFAULT_DEDUP_WINDOW,
        createNewNote: suspend (canonicalUrl: String) -> YaanResult<Note>,
    ): YaanResult<CaptureUrlResult> {
        val canonical = canonicalizeUrl(rawUrl)
        val duplicate = findRecentDuplicate(canonical, withinWindow)
        if (duplicate != null) {
            return YaanResult.Success(
                CaptureUrlResult(
                    note = duplicate,
                    canonicalUrl = canonical,
                    isDuplicate = true,
                )
            )
        }
        return when (val created = createNewNote(canonical)) {
            is YaanResult.Success -> YaanResult.Success(
                CaptureUrlResult(
                    note = created.data,
                    canonicalUrl = canonical,
                    isDuplicate = false,
                )
            )
            is YaanResult.Failure -> created
        }
    }

    companion object {
        val DEFAULT_DEDUP_WINDOW: Duration = 24.hours
        private val TRACKING_PARAMS = setOf("fbclid", "gclid", "mc_cid", "mc_eid", "ref", "igshid")
    }
}
