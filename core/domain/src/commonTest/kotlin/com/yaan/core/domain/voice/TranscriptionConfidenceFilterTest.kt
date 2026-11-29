package com.yaan.core.domain.voice

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

class TranscriptionConfidenceFilterTest {

    @Test
    fun `rejects transcriptions below 0_65 confidence or blank text and accepts at threshold`() {
        val low = TranscriptionResult(text = "muffled noise", confidence = 0.649f)
        val exact = TranscriptionResult(text = "Schedule standup at ten", confidence = 0.65f)
        val high = TranscriptionResult(text = "Capture quarterly budget review", confidence = 0.94f)
        val blankHigh = TranscriptionResult(text = "   ", confidence = 0.99f)

        assertFalse(TranscriptionConfidenceFilter.isAccepted(low))
        assertIs<TranscriptionValidation.Rejected>(TranscriptionConfidenceFilter.filter(low))

        assertTrue(TranscriptionConfidenceFilter.isAccepted(exact))
        assertIs<TranscriptionValidation.Accepted>(TranscriptionConfidenceFilter.filter(exact))

        assertTrue(TranscriptionConfidenceFilter.isAccepted(high))
        assertFalse(TranscriptionConfidenceFilter.isAccepted(blankHigh))
        assertFalse(TranscriptionConfidenceFilter.isAccepted(TranscriptionResult("NaN", Float.NaN)))
    }
}
