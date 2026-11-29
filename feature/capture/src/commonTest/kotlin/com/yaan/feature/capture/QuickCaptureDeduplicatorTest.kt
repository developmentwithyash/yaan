package com.yaan.feature.capture

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class QuickCaptureDeduplicatorTest {

    @Test
    fun `detects identical submissions within 5000ms window and resets after expiry`() {
        val dedup = QuickCaptureDeduplicator(windowMs = 5_000L)

        // First submission is unique
        assertFalse(dedup.isDuplicate("Buy groceries after standup", timestampMs = 10_000L))
        // Immediate double-tap / whitespace variant within 5000ms -> duplicate
        assertTrue(dedup.isDuplicate("  Buy   groceries after standup  ", timestampMs = 12_500L))
        // Boundary 4999ms -> still duplicate
        assertTrue(dedup.isDuplicate("Buy groceries after standup", timestampMs = 14_999L))
        // Different draft inside window -> allowed
        assertFalse(dedup.isDuplicate("Deploy backend release", timestampMs = 13_000L))
        // At exact 5000ms window expiry -> allowed again
        assertFalse(dedup.isDuplicate("Buy groceries after standup", timestampMs = 15_000L))
    }
}
