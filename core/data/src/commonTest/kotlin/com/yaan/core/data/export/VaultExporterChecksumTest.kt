package com.yaan.core.data.export

import com.yaan.core.common.result.YaanError
import com.yaan.core.common.result.YaanResult
import com.yaan.core.domain.model.Note
import com.yaan.core.domain.model.Task
import com.yaan.core.domain.model.TaskPriority
import com.yaan.core.domain.model.TaskStatus
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class VaultExporterChecksumTest {

    private val notes = listOf(
        Note(id = "n1", title = "Encrypted Strategy", contentCiphertext = "Top Secret Roadmap"),
        Note(id = "n2", title = "Key Mappings", contentCiphertext = "Local Hardware Tokens")
    )
    private val tasks = listOf(
        Task(id = "t1", title = "Submit seed deck", priority = TaskPriority.HIGH, status = TaskStatus.PENDING)
    )
    private val timestamp = 1778000000000L

    @Test
    fun testExportGeneratesValidSha256Checksum() {
        val jsonString = VaultExporter.exportToJson(notes, tasks, timestamp)
        val archive = VaultExporter.parseArchive(jsonString)

        assertNotNull(archive.checksumSha256, "Exported archive must contain checksumSha256")
        assertEquals(64, archive.checksumSha256?.length, "SHA-256 must be 64 hexadecimal characters")
        assertTrue(archive.checksumSha256!!.matches(Regex("^[a-f0-9]{64}$")), "Checksum must be lowercase hex")

        val expectedChecksum = VaultExporter.computeChecksum(archive)
        assertEquals(expectedChecksum, archive.checksumSha256)
    }

    @Test
    fun testParseAndVerifyArchiveSucceedsForValidArchive() {
        val jsonString = VaultExporter.exportToJson(notes, tasks, timestamp)
        val result = VaultExporter.parseAndVerifyArchive(jsonString)

        assertTrue(result.isSuccess, "Valid archive should pass parseAndVerifyArchive")
        val archive = (result as YaanResult.Success<VaultExportArchive>).data
        assertEquals(2, archive.notesCount)
        assertEquals(1, archive.tasksCount)
    }

    @Test
    fun testParseAndVerifyArchiveFailsWhenTampered() {
        val jsonString = VaultExporter.exportToJson(notes, tasks, timestamp)
        // Tamper with note content
        val tamperedJson = jsonString.replace("Top Secret Roadmap", "Tampered Malicious Content")

        val result = VaultExporter.parseAndVerifyArchive(tamperedJson)
        assertTrue(result.isFailure, "Tampered archive must be rejected by parseAndVerifyArchive")
        val error = (result as YaanResult.Failure).error
        assertTrue(error is YaanError.ValidationError)
        assertEquals("checksumSha256", (error as YaanError.ValidationError).field)
        assertTrue(error.message.contains("Checksum mismatch"))
    }

    @Test
    fun testDirectChecksumVerificationRejectsMismatch() {
        val jsonString = VaultExporter.exportToJson(notes, tasks, timestamp)
        val archive = VaultExporter.parseArchive(jsonString)

        // Direct verification succeeds
        val validResult = VaultExporter.verifyArchiveChecksum(archive)
        assertTrue(validResult.isSuccess)

        // Create tampered copy with forged task title but keeping original checksum
        val tamperedArchive = archive.copy(
            tasks = listOf(Task(id = "t1", title = "Forged Task", priority = TaskPriority.LOW))
        )
        val invalidResult = VaultExporter.verifyArchiveChecksum(tamperedArchive)
        assertTrue(invalidResult.isFailure)
        val error = (invalidResult as YaanResult.Failure).error
        assertTrue(error is YaanError.ValidationError)
    }

    @Test
    fun testLegacyArchiveWithoutChecksumPassesGracefully() {
        val legacyJson = """
            {
              "exportVersion": "1.0",
              "exportedAtEpochMs": 1776000000000,
              "notesCount": 1,
              "tasksCount": 0,
              "notes": [
                {
                  "id": "legacy_n1",
                  "title": "Legacy Note",
                  "contentCiphertext": "Content",
                  "tags": [],
                  "createdAt": "2026-11-10T00:00:00Z",
                  "updatedAt": "2026-11-10T00:00:00Z"
                }
              ],
              "tasks": []
            }
        """.trimIndent()

        val result = VaultExporter.parseAndVerifyArchive(legacyJson)
        assertTrue(result.isSuccess, "Legacy archive without checksum should parse successfully")
        val archive = (result as YaanResult.Success<VaultExportArchive>).data
        assertEquals("legacy_n1", archive.notes[0].id)
        assertEquals(null, archive.checksumSha256)
    }
}
