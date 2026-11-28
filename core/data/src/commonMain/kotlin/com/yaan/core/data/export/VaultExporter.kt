package com.yaan.core.data.export

import com.yaan.core.common.result.YaanError
import com.yaan.core.common.result.YaanResult
import com.yaan.core.data.crypto.VaultKeyDeriver
import com.yaan.core.domain.model.MemoryItem
import com.yaan.core.domain.model.Note
import com.yaan.core.domain.model.Reminder
import com.yaan.core.domain.model.Task
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * Data model for a portable, user-controlled Vault Export Archive.
 * Satisfies Critical User Journey 8 (Account / Data Export) and Finding F-005.
 * Includes optional cryptographic SHA-256 integrity checksum.
 */
@Serializable
data class VaultExportArchive(
    val exportVersion: String = "1.0",
    val exportedAtEpochMs: Long,
    val notesCount: Int,
    val tasksCount: Int,
    val notes: List<Note>,
    val tasks: List<Task>,
    val remindersCount: Int = 0,
    val memoriesCount: Int = 0,
    val reminders: List<Reminder> = emptyList(),
    val memories: List<MemoryItem> = emptyList(),
    val checksumSha256: String? = null
)

/**
 * High-performance JSON and encrypted archive serializer for exporting user notes and tasks into
 * portable, self-contained archives (.json and .yaanvault formats).
 */
object VaultExporter {
    private val json = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private val bundleManager = VaultBundleManager()

    /**
     * Computes canonical SHA-256 checksum over the serialized archive content (excluding the checksum field itself).
     */
    fun computeChecksum(archive: VaultExportArchive): String {
        val canonicalJson = json.encodeToString(archive.copy(checksumSha256 = null))
        return VaultKeyDeriver.sha256Hex(canonicalJson.encodeToByteArray())
    }

    /**
     * Verifies cryptographic SHA-256 checksum of an archive.
     * Returns Success if checksum matches or if archive lacks a checksum (legacy archives).
     * Returns Failure with ValidationError if checksum does not match.
     */
    fun verifyArchiveChecksum(archive: VaultExportArchive): YaanResult<Unit> {
        val declared = archive.checksumSha256 ?: return YaanResult.Success(Unit)
        val computed = computeChecksum(archive)
        return if (computed.equals(declared, ignoreCase = true)) {
            YaanResult.Success(Unit)
        } else {
            YaanResult.Failure(
                YaanError.ValidationError(
                    field = "checksumSha256",
                    message = "Vault archive integrity verification failed: Checksum mismatch. Expected $declared, computed $computed"
                )
            )
        }
    }

    /**
     * Exports user notes, tasks, reminders, and memories to a JSON archive string.
     * By default computes and embeds a canonical SHA-256 integrity checksum.
     */
    fun exportToJson(
        notes: List<Note>,
        tasks: List<Task>,
        timestampMs: Long,
        reminders: List<Reminder> = emptyList(),
        memories: List<MemoryItem> = emptyList(),
        includeChecksum: Boolean = true
    ): String {
        val baseArchive = VaultExportArchive(
            exportVersion = "1.0",
            exportedAtEpochMs = timestampMs,
            notesCount = notes.size,
            tasksCount = tasks.size,
            notes = notes,
            tasks = tasks,
            remindersCount = reminders.size,
            memoriesCount = memories.size,
            reminders = reminders,
            memories = memories,
            checksumSha256 = null
        )
        val finalArchive = if (includeChecksum) {
            val checksum = computeChecksum(baseArchive)
            baseArchive.copy(checksumSha256 = checksum)
        } else {
            baseArchive
        }
        return json.encodeToString(finalArchive)
    }

    fun parseArchive(jsonString: String): VaultExportArchive {
        return json.decodeFromString(jsonString)
    }

    /**
     * Parses and cryptographically verifies the SHA-256 integrity of an export archive.
     * Rejects tampered, truncated, or corrupted archive strings before ingestion.
     */
    fun parseAndVerifyArchive(jsonString: String): YaanResult<VaultExportArchive> {
        return try {
            val archive = parseArchive(jsonString)
            val verificationResult = verifyArchiveChecksum(archive)
            when (verificationResult) {
                is YaanResult.Success -> YaanResult.Success(archive)
                is YaanResult.Failure -> YaanResult.Failure(verificationResult.error)
            }
        } catch (e: Exception) {
            YaanResult.Failure(
                YaanError.ValidationError(
                    field = "archive",
                    message = "Failed to parse vault archive JSON: ${e.message}"
                )
            )
        }
    }

    /**
     * Exports user notes and tasks into an encrypted offline archive (.yaanvault JSON format).
     * Secures plaintext with PBKDF2-HMAC-SHA256 key derivation and AES-GCM-256 authenticated encryption.
     */
    suspend fun exportToEncryptedArchive(
        notes: List<Note>,
        tasks: List<Task>,
        password: String,
        timestampMs: Long,
        iterations: Int = EncryptedVaultBundle.DEFAULT_PBKDF2_ITERATIONS,
        reminders: List<Reminder> = emptyList(),
        memories: List<MemoryItem> = emptyList()
    ): YaanResult<String> {
        val bundleResult = bundleManager.createEncryptedBundle(
            notes = notes,
            tasks = tasks,
            password = password,
            timestampMs = timestampMs,
            iterations = iterations,
            reminders = reminders,
            memories = memories
        )
        return when (bundleResult) {
            is YaanResult.Success -> YaanResult.Success(bundleManager.serializeBundle(bundleResult.data))
            is YaanResult.Failure -> YaanResult.Failure(bundleResult.error)
        }
    }

    /**
     * Decrypts and parses a password-protected .yaanvault bundle string back into a VaultExportArchive.
     */
    suspend fun parseEncryptedArchive(
        encryptedJson: String,
        password: String
    ): YaanResult<VaultExportArchive> {
        val bundleResult = bundleManager.deserializeBundle(encryptedJson)
        val bundle = when (bundleResult) {
            is YaanResult.Success -> bundleResult.data
            is YaanResult.Failure -> return YaanResult.Failure(bundleResult.error)
        }
        return bundleManager.restoreBundle(bundle, password)
    }
}
