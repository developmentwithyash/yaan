package com.yaan.feature.capture

import kotlin.test.Test
import kotlin.test.assertEquals

class CaptureUrgencyClassifierTest {

    @Test
    fun `classifies urgent keywords case-insensitively and preserves neutral baseline`() {
        assertEquals(
            CaptureUrgencyLevel.HIGH,
            CaptureUrgencyClassifier.classify("Fix Critical Bug in auth ASAP")
        )
        assertEquals(
            CaptureUrgencyLevel.HIGH,
            CaptureUrgencyClassifier.classify("Server down - respond immediately!")
        )
        assertEquals(
            CaptureUrgencyLevel.MEDIUM,
            CaptureUrgencyClassifier.classify("Important: review Q4 deck tomorrow")
        )
        assertEquals(
            CaptureUrgencyLevel.LOW,
            CaptureUrgencyClassifier.classify("Reading notes about botanical gardens")
        )
    }
}
