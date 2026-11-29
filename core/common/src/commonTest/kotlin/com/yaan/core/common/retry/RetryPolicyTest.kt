package com.yaan.core.common.retry

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class RetryPolicyTest {

    @Test
    fun testRetryWithBackoffRespectsMaxDelayJitterAndPredicate() = runTest {
        val policy = RetryPolicy(
            maxAttempts = 4,
            initialDelayMs = 100L,
            maxDelayMs = 250L,
            backoffMultiplier = 2.0,
            jitterRatio = 0.0
        )

        val recordedDelays = mutableListOf<Long>()
        var attempts = 0
        val result = retryWithBackoff(
            policy = policy,
            shouldRetry = { it is IllegalStateException },
            delayFn = { recordedDelays.add(it) }
        ) { attempt ->
            attempts = attempt
            if (attempt < 4) throw IllegalStateException("transient #$attempt")
            "ok"
        }

        assertEquals("ok", result)
        assertEquals(4, attempts)
        // Expected exponential backoff capped at 250: [100, 200, 250]
        assertEquals(listOf(100L, 200L, 250L), recordedDelays)

        // Jitter bounded within [0, maxDelayMs]
        val jittered = RetryPolicy(maxAttempts = 3, initialDelayMs = 100L, maxDelayMs = 250L, jitterRatio = 0.25)
        val dLow = jittered.computeDelayMs(attemptIndex = 1, randomFraction = 0.0)
        val dHigh = jittered.computeDelayMs(attemptIndex = 1, randomFraction = 1.0)
        assertTrue(dLow in 150L..250L)
        assertTrue(dHigh in 150L..250L)
    }

    @Test
    fun testCancellationExceptionRethrownImmediatelyWithoutRetry() = runTest {
        val policy = RetryPolicy(maxAttempts = 5)
        var calls = 0

        assertFailsWith<CancellationException> {
            retryWithBackoff(policy = policy, delayFn = {}) {
                calls++
                throw CancellationException("cancelled")
            }
        }
        assertEquals(1, calls)

        assertFailsWith<IllegalArgumentException> { RetryPolicy(maxAttempts = 0) }
        assertFailsWith<IllegalArgumentException> { RetryPolicy(backoffMultiplier = 0.5) }
    }
}
