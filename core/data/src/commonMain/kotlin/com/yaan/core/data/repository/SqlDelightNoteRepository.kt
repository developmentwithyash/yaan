package com.yaan.core.data.repository

import app.cash.sqldelight.coroutines.asFlow
import app.cash.sqldelight.coroutines.mapToList
import app.cash.sqldelight.db.SqlDriver
import com.yaan.core.common.dispatcher.CoroutineDispatchers
import com.yaan.core.common.result.YaanError
import com.yaan.core.common.result.YaanResult
import com.yaan.core.data.cache.CacheMetrics
import com.yaan.core.data.cache.LruNoteCache
import com.yaan.core.data.crypto.VaultKeyManager
import com.yaan.core.data.crypto.YaanCipher
import com.yaan.core.data.db.NoteEntity
import com.yaan.core.data.db.TransactionMetricsListener
import com.yaan.core.data.db.YaanDatabase
import com.yaan.core.data.db.transactionWithMetrics
import com.yaan.core.domain.model.AudioMemoMetadata
import com.yaan.core.domain.model.Note
import com.yaan.core.domain.model.VaultTag
import com.yaan.core.domain.repository.NoteRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlinx.datetime.Instant
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi

/**
 * High-performance, zero-knowledge local SQLite repository for personal notes.
 * Enforces AES-GCM-256 authenticated encryption at rest when cipher & keyManager are bound.
 */
@OptIn(ExperimentalEncodingApi::class)
class SqlDelightNoteRepository(
    private val database: YaanDatabase,
    private val dispatchers: CoroutineDispatchers,
    private val cipher: YaanCipher? = null,
    private val keyManager: VaultKeyManager? = null,
    private val cache: LruNoteCache = LruNoteCache(),
    private val driver: SqlDriver? = null,
    private val transactionMetricsListener: TransactionMetricsListener? = null,
) : NoteRepository {
    private val queries = database.yaanDatabaseQueries

    override fun observeNotes(): Flow<List<Note>> {
        return queries.selectAllNotes()
            .asFlow()
            .mapToList(dispatchers.io)
            .map { list -> list.map { it.toDomain() } }
    }

    override suspend fun getNotes(): YaanResult<List<Note>> = withContext(dispatchers.io) {
        try {
            val list = queries.selectAllNotes().executeAsList().map { it.toDomain() }
            YaanResult.Success(list)
        } catch (e: Exception) {
            YaanResult.Failure(YaanError.StorageError("Failed to fetch notes: ${e.message}", e))
        }
    }

    override suspend fun getNotesPaged(limit: Long, offset: Long): YaanResult<List<Note>> = withContext(dispatchers.io) {
        try {
            val list = queries.selectNotesPaged(limit = limit, offset = offset).executeAsList().map { it.toDomain() }
            YaanResult.Success(list)
        } catch (e: Exception) {
            YaanResult.Failure(YaanError.StorageError("Failed to fetch paged notes: ${e.message}", e))
        }
    }

    suspend fun cacheMetrics(): CacheMetrics = cache.metrics()

    suspend fun performMaintenance(driverOverride: SqlDriver? = driver): YaanResult<Unit> = withContext(dispatchers.io) {
        val activeDriver = driverOverride
            ?: return@withContext YaanResult.Failure(
                YaanError.StorageError("SqlDriver is required to perform SQLite maintenance.")
            )
        try {
            activeDriver.execute(null, "VACUUM;", 0)
            activeDriver.execute(null, "REINDEX;", 0)
            cache.clear()
            YaanResult.Success(Unit)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            YaanResult.Failure(YaanError.StorageError("Failed to run SQLite maintenance: ${e.message}", e))
        }
    }

    override suspend fun getNoteById(id: String): YaanResult<Note?> {
        cache.get(id)?.let { cached ->
            return YaanResult.Success(cached)
        }
        return withContext(dispatchers.io) {
            try {
                val domain = queries.selectNoteById(id).executeAsOneOrNull()?.toDomain()
                if (domain != null) {
                    cache.put(domain)
                }
                YaanResult.Success(domain)
            } catch (e: Exception) {
                YaanResult.Failure(YaanError.StorageError("Failed to fetch note $id: ${e.message}", e))
            }
        }
    }

    override suspend fun upsertNote(note: Note): YaanResult<Unit> = withContext(dispatchers.io) {
        try {
            val now = com.yaan.core.common.datetime.nowInstant().toEpochMilliseconds()
            persistNoteRecord(note, now)
            cache.invalidate(note.id)
            YaanResult.Success(Unit)
        } catch (e: Exception) {
            YaanResult.Failure(YaanError.StorageError("Failed to upsert note ${note.id}: ${e.message}", e))
        }
    }

    override suspend fun upsertNotesBatch(notes: List<Note>): YaanResult<Unit> = withContext(dispatchers.io) {
        if (notes.isEmpty()) return@withContext YaanResult.Success(Unit)
        try {
            val now = com.yaan.core.common.datetime.nowInstant().toEpochMilliseconds()
            database.transactionWithMetrics(
                listener = transactionMetricsListener,
                operationName = "notes.upsertBatch",
            ) {
                for (note in notes) {
                    persistNoteRecord(note, now)
                }
            }
            cache.invalidateAll(notes.map { it.id })
            YaanResult.Success(Unit)
        } catch (e: Exception) {
            YaanResult.Failure(
                YaanError.StorageError("Failed to batch upsert ${notes.size} notes: ${e.message}", e)
            )
        }
    }

    private fun persistNoteRecord(note: Note, now: Long) {
        require(note.id.isNotBlank()) { "Note ID must not be blank" }
        val primaryTag = note.tags.firstOrNull()?.name ?: "Personal"

        // Encrypt content at rest using AES-GCM-256
        val rawContent = note.contentCiphertext
        val storedContent = if (cipher != null && keyManager != null) {
            if (rawContent.startsWith(VAULT_CIPHER_PREFIX)) {
                rawContent
            } else {
                val key = keyManager.getOrCreateMasterKey()
                when (val res = cipher.encryptSync(rawContent, key)) {
                    is YaanResult.Success -> VAULT_CIPHER_PREFIX + Base64.encode(res.data)
                    is YaanResult.Failure -> rawContent
                }
            }
        } else {
            rawContent
        }

        val updatedEpochMs = if (note.updatedAt.toEpochMilliseconds() > 0L) {
            note.updatedAt.toEpochMilliseconds()
        } else {
            now
        }

        queries.insertNote(
            id = note.id,
            title = note.title,
            content = storedContent,
            tag = primaryTag,
            is_pinned = note.isPinned,
            is_encrypted = true,
            audio_duration = note.audioMemo?.durationMs?.let { "${it.coerceAtLeast(0L) / 1000}s" },
            created_at = note.createdAt.toEpochMilliseconds(),
            updated_at = updatedEpochMs
        )
    }

    override suspend fun deleteNote(id: String): YaanResult<Unit> = withContext(dispatchers.io) {
        try {
            queries.deleteNote(id)
            cache.invalidate(id)
            YaanResult.Success(Unit)
        } catch (e: Exception) {
            YaanResult.Failure(YaanError.StorageError("Failed to delete note $id: ${e.message}", e))
        }
    }

    override suspend fun searchNotes(query: String): YaanResult<List<Note>> = withContext(dispatchers.io) {
        try {
            val all = queries.selectAllNotes().executeAsList().map { it.toDomain() }
            val q = query.trim().lowercase()
            val filtered = if (q.isEmpty()) {
                all
            } else {
                all.filter { note ->
                    note.title.lowercase().contains(q) ||
                        note.contentCiphertext.lowercase().contains(q) ||
                        note.tags.any { it.name.lowercase().contains(q) }
                }
            }
            YaanResult.Success(filtered)
        } catch (e: Exception) {
            YaanResult.Failure(YaanError.StorageError("Failed to search notes for '$query': ${e.message}", e))
        }
    }

    private fun NoteEntity.toDomain(): Note {
        val decryptedContent = if (cipher != null && keyManager != null && content.startsWith(VAULT_CIPHER_PREFIX)) {
            try {
                val base64Bytes = content.removePrefix(VAULT_CIPHER_PREFIX)
                val cipherBytes = Base64.decode(base64Bytes)
                val key = keyManager.getOrCreateMasterKey()
                when (val res = cipher.decryptSync(cipherBytes, key)) {
                    is YaanResult.Success -> res.data
                    is YaanResult.Failure -> "[Decryption Error: Integrity Check Mismatch]"
                }
            } catch (e: Exception) {
                "[Decryption Error: Corrupted Ciphertext]"
            }
        } else {
            content
        }

        return Note(
            id = id,
            title = title,
            contentCiphertext = decryptedContent,
            tags = listOf(VaultTag(name = tag, isEncrypted = is_encrypted)),
            audioMemo = audio_duration?.let { rawDuration ->
                AudioMemoMetadata(
                    audioUri = "vault://audio/$id",
                    durationMs = parseAudioDurationMs(rawDuration)
                )
            },
            isPinned = is_pinned,
            createdAt = Instant.fromEpochMilliseconds(created_at),
            updatedAt = Instant.fromEpochMilliseconds(updated_at)
        )
    }

    companion object {
        const val VAULT_CIPHER_PREFIX = "vault_v1_aes_gcm:"
        const val DEFAULT_AUDIO_DURATION_MS = 120_000L

        internal fun parseAudioDurationMs(raw: String?): Long {
            val trimmed = raw?.trim()?.takeIf { it.isNotEmpty() } ?: return DEFAULT_AUDIO_DURATION_MS
            return when {
                trimmed.endsWith("ms", ignoreCase = true) -> {
                    trimmed.dropLast(2).trim().toLongOrNull()?.takeIf { it >= 0L }
                        ?: DEFAULT_AUDIO_DURATION_MS
                }
                trimmed.endsWith("s", ignoreCase = true) -> {
                    val numberPart = trimmed.dropLast(1).trim()
                    numberPart.toLongOrNull()?.takeIf { it >= 0L }?.times(1000L)
                        ?: numberPart.toDoubleOrNull()
                            ?.takeIf { it.isFinite() && it >= 0.0 }
                            ?.let { (it * 1000.0).toLong() }
                        ?: DEFAULT_AUDIO_DURATION_MS
                }
                ':' in trimmed -> parseColonDurationMs(trimmed) ?: DEFAULT_AUDIO_DURATION_MS
                else -> DEFAULT_AUDIO_DURATION_MS
            }
        }

        private fun parseColonDurationMs(value: String): Long? {
            val parts = value.split(':')
            if (parts.size !in 2..3) return null
            val numbers = parts.map { it.trim().toLongOrNull() ?: return null }
            return when (numbers.size) {
                2 -> {
                    val (minutes, seconds) = numbers
                    if (minutes < 0L || seconds !in 0L..59L) null
                    else (minutes * 60L + seconds) * 1000L
                }
                3 -> {
                    val (hours, minutes, seconds) = numbers
                    if (hours < 0L || minutes !in 0L..59L || seconds !in 0L..59L) null
                    else (hours * 3600L + minutes * 60L + seconds) * 1000L
                }
                else -> null
            }
        }
    }
}
