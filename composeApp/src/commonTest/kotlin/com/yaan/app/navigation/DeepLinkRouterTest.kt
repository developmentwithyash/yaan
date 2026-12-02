package com.yaan.app.navigation

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

class DeepLinkRouterTest {

    @Test
    fun `parses valid yaan notes tasks ask and voice deep links`() {
        val noteResult = DeepLinkRouter.parse("yaan://notes/note_abc-123")
        val noteTarget = assertIs<DeepLinkParseResult.Valid>(noteResult).target
        assertIs<DeepLinkTarget.NoteDetail>(noteTarget)
        assertEquals("note_abc-123", noteTarget.noteId)
        assertEquals(YaanDestination.Notes, noteTarget.destination)

        val taskResult = DeepLinkRouter.parse("yaan://tasks/tsk.9001")
        val taskTarget = assertIs<DeepLinkParseResult.Valid>(taskResult).target
        assertIs<DeepLinkTarget.TaskDetail>(taskTarget)
        assertEquals("tsk.9001", taskTarget.taskId)
        assertEquals(YaanDestination.Plan, taskTarget.destination)

        val askResult = DeepLinkRouter.parse("yaan://ask?q=Q4%20budget+review&mode=semantic")
        val askTarget = assertIs<DeepLinkParseResult.Valid>(askResult).target
        assertIs<DeepLinkTarget.AskQuery>(askTarget)
        assertEquals("Q4 budget review", askTarget.query)
        assertEquals(YaanDestination.AskYaan, askTarget.destination)

        val voiceResult = DeepLinkRouter.parse("yaan://voice")
        val voiceTarget = assertIs<DeepLinkParseResult.Valid>(voiceResult).target
        assertIs<DeepLinkTarget.VoiceCapture>(voiceTarget)
        assertEquals(YaanDestination.Home, voiceTarget.destination)
    }

    @Test
    fun `rejects invalid schemes path traversal and oversized query payloads`() {
        assertIs<DeepLinkParseResult.Invalid>(DeepLinkRouter.parse(""))
        assertIs<DeepLinkParseResult.Invalid>(DeepLinkRouter.parse("https://yaan.dev/notes/123"))
        assertIs<DeepLinkParseResult.Invalid>(DeepLinkRouter.parse("javascript://notes/alert(1)"))
        assertIs<DeepLinkParseResult.Invalid>(DeepLinkRouter.parse("yaan://notes/../etc/passwd"))
        assertIs<DeepLinkParseResult.Invalid>(DeepLinkRouter.parse("yaan://tasks/%2e%2e/secret"))
        assertIs<DeepLinkParseResult.Invalid>(DeepLinkRouter.parse("yaan://notes/a/b/c"))
        assertIs<DeepLinkParseResult.Invalid>(DeepLinkRouter.parse("yaan://notes/"))

        val oversizedQuery = "a".repeat(DeepLinkRouter.MAX_QUERY_LENGTH + 1)
        assertIs<DeepLinkParseResult.Invalid>(DeepLinkRouter.parse("yaan://ask?q=$oversizedQuery"))
        assertIs<DeepLinkParseResult.Invalid>(DeepLinkRouter.parse("yaan://unknown/123"))
    }
}
