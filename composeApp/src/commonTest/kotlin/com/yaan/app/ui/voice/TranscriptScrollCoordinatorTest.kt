package com.yaan.app.ui.voice

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TranscriptScrollCoordinatorTest {

    @Test
    fun `constructor rejects negative bottom threshold`() {
        assertFailsWith<IllegalArgumentException> {
            TranscriptScrollCoordinator(bottomThresholdPx = -1)
        }
    }

    @Test
    fun `distanceFromBottom and isNearBottom clamp bounds and respect threshold`() {
        val coordinator = TranscriptScrollCoordinator(bottomThresholdPx = 24)

        assertEquals(0, coordinator.distanceFromBottom(scrollOffset = -10, maxScrollOffset = -5))
        assertEquals(0, coordinator.distanceFromBottom(scrollOffset = 500, maxScrollOffset = 400))
        assertEquals(24, coordinator.distanceFromBottom(scrollOffset = 376, maxScrollOffset = 400))

        assertTrue(coordinator.isNearBottom(scrollOffset = 376, maxScrollOffset = 400))
        assertTrue(coordinator.isNearBottom(scrollOffset = 400, maxScrollOffset = 400))
        assertFalse(coordinator.isNearBottom(scrollOffset = 375, maxScrollOffset = 400))
    }

    @Test
    fun `manual upward scroll pauses auto-scroll and marks new tokens as unread`() {
        val coordinator = TranscriptScrollCoordinator(bottomThresholdPx = 20)

        // Initially auto-scroll is active and scrolls to tail on new tokens
        assertTrue(coordinator.state.value.isAutoScrollEnabled)
        assertEquals(500, coordinator.onContentAppended(maxScrollOffset = 500))
        assertFalse(coordinator.state.value.hasUnreadContent)

        // User scrolls up manually away from bottom
        val pausedState = coordinator.onScrollChanged(
            scrollOffset = 320,
            maxScrollOffset = 500,
            isUserDragging = true,
        )
        assertFalse(pausedState.isAutoScrollEnabled)
        assertTrue(pausedState.isUserPaused)
        assertEquals(180, pausedState.distanceFromBottomPx)

        // Incoming transcription tokens must NOT force-scroll while paused
        val scrollTarget = coordinator.onContentAppended(maxScrollOffset = 640)
        assertNull(scrollTarget)
        assertTrue(coordinator.state.value.hasUnreadContent)
        assertEquals(320, coordinator.state.value.distanceFromBottomPx)
    }

    @Test
    fun `scrolling back into bottom anchor threshold resumes auto-scroll and clears unread`() {
        val coordinator = TranscriptScrollCoordinator(bottomThresholdPx = 24)

        coordinator.onContentAppended(maxScrollOffset = 500)
        coordinator.onScrollChanged(scrollOffset = 200, maxScrollOffset = 500, isUserDragging = true)
        coordinator.onContentAppended(maxScrollOffset = 650)
        assertTrue(coordinator.state.value.hasUnreadContent)
        assertFalse(coordinator.state.value.isAutoScrollEnabled)

        // User scrolls back down within 24px of maxScrollOffset
        val resumedState = coordinator.onScrollChanged(
            scrollOffset = 630,
            maxScrollOffset = 650,
            isUserDragging = true,
        )
        assertTrue(resumedState.isAutoScrollEnabled)
        assertFalse(resumedState.isUserPaused)
        assertFalse(resumedState.hasUnreadContent)
        assertEquals(20, resumedState.distanceFromBottomPx)

        // Subsequent content resumes auto-scrolling
        assertEquals(720, coordinator.onContentAppended(maxScrollOffset = 720))
    }

    @Test
    fun `explicit resumeAutoScroll re-anchors to bottom and returns target offset`() {
        val coordinator = TranscriptScrollCoordinator(bottomThresholdPx = 16)

        coordinator.onContentAppended(maxScrollOffset = 400)
        coordinator.onScrollChanged(scrollOffset = 100, maxScrollOffset = 400, isUserDragging = false)
        assertFalse(coordinator.state.value.isAutoScrollEnabled)

        coordinator.onContentAppended(maxScrollOffset = 520)
        assertTrue(coordinator.state.value.hasUnreadContent)

        val target = coordinator.resumeAutoScroll(maxScrollOffset = 520)
        assertEquals(520, target)
        assertTrue(coordinator.state.value.isAutoScrollEnabled)
        assertFalse(coordinator.state.value.isUserPaused)
        assertFalse(coordinator.state.value.hasUnreadContent)
        assertEquals(0, coordinator.state.value.distanceFromBottomPx)
    }
}
