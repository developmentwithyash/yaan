package com.yaan.feature.reminders.retry

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class NotificationDispatchRetryPolicyTest {

    @Test
    fun computeBackoffDelayMsFollowsExponentialSchedule1s2s4s() {
        val policy = NotificationDispatchRetryPolicy(
            maxAttempts = 3,
            baseDelayMs = 1_000L,
            backoffMultiplier = 2.0,
            maxDelayMs = 10_000L,
        )

        assertEquals(1_000L, policy.computeBackoffDelayMs(0))
        assertEquals(2_000L, policy.computeBackoffDelayMs(1))
        assertEquals(4_000L, policy.computeBackoffDelayMs(2))
        assertEquals(8_000L, policy.computeBackoffDelayMs(3))
        assertEquals(10_000L, policy.computeBackoffDelayMs(4))
    }

    @Test
    fun executeWithRetrySucceedsImmediatelyWithoutDelays() = runTest {
        val recordedDelays = mutableListOf<Long>()
        val loggedFailures = mutableListOf<NotificationDispatchFailure>()
        val policy = NotificationDispatchRetryPolicy(
            delayFn = { recordedDelays.add(it) },
            onFailureLogged = { loggedFailures.add(it) },
        )

        val result = policy.executeWithRetry(reminderId = "rem_01") { attempt ->
            assertEquals(0, attempt)
            "scheduled"
        }

        assertTrue(result is NotificationDispatchResult.Success)
        assertEquals("scheduled", result.value)
        assertEquals(1, result.attemptsUsed)
        assertTrue(recordedDelays.isEmpty())
        assertTrue(loggedFailures.isEmpty())
    }

    @Test
    fun executeWithRetryRetriesTransientFailureWithExponentialDelays() = runTest {
        val recordedDelays = mutableListOf<Long>()
        val loggedFailures = mutableListOf<NotificationDispatchFailure>()
        val policy = NotificationDispatchRetryPolicy(
            maxAttempts = 3,
            baseDelayMs = 1_000L,
            delayFn = { recordedDelays.add(it) },
            onFailureLogged = { loggedFailures.add(it) },
        )

        var invocationCount = 0
        val result = policy.executeWithRetry(reminderId = "rem_02") {
            invocationCount++
            if (invocationCount < 3) {
                throw RuntimeException("AlarmManager transient binder failure #$invocationCount")
            }
            "ok"
        }

        assertTrue(result is NotificationDispatchResult.Success)
        assertEquals("ok", result.value)
        assertEquals(3, result.attemptsUsed)
        assertEquals(listOf(1_000L, 2_000L), recordedDelays)
        assertEquals(2, loggedFailures.size)
        assertTrue(loggedFailures.all { it.isRecoverable && it.reminderId == "rem_02" })
    }

    @Test
    fun executeWithRetryFailsFastOnUnrecoverableErrorAndLogsMetadata() = runTest {
        val recordedDelays = mutableListOf<Long>()
        val loggedFailures = mutableListOf<NotificationDispatchFailure>()
        val policy = NotificationDispatchRetryPolicy(
            maxAttempts = 3,
            baseDelayMs = 1_000L,
            delayFn = { recordedDelays.add(it) },
            onFailureLogged = { loggedFailures.add(it) },
        )

        val result = policy.executeWithRetry(reminderId = "rem_perm_denied") {
            throw SecurityException("POST_NOTIFICATIONS permission revoked")
        }

        assertTrue(result is NotificationDispatchResult.Failure)
        assertEquals("rem_perm_denied", result.failure.reminderId)
        assertEquals(1, result.failure.attemptsUsed)
        assertFalse(result.failure.isRecoverable)
        assertEquals("SecurityException", result.failure.errorType)
        assertTrue(result.failure.message.contains("POST_NOTIFICATIONS"))
        assertTrue(recordedDelays.isEmpty(), "Unrecoverable error must not sleep for retry backoff")
        assertEquals(1, loggedFailures.size)
    }

    @Test
    fun executeWithRetryExhaustsMaxAttemptsAndReturnsTerminalFailure() = runTest {
        val recordedDelays = mutableListOf<Long>()
        val loggedFailures = mutableListOf<NotificationDispatchFailure>()
        val policy = NotificationDispatchRetryPolicy(
            maxAttempts = 4,
            baseDelayMs = 1_000L,
            delayFn = { recordedDelays.add(it) },
            onFailureLogged = { loggedFailures.add(it) },
        )

        val result = policy.executeWithRetry(reminderId = "rem_exhausted") { attempt ->
            throw RuntimeException("Transient failure at attempt $attempt")
        }

        assertTrue(result is NotificationDispatchResult.Failure)
        assertEquals(4, result.failure.attemptsUsed)
        assertTrue(result.failure.isRecoverable)
        assertEquals(listOf(1_000L, 2_000L, 4_000L), recordedDelays)
        assertEquals(4, loggedFailures.size)
    }

    @Test
    fun executeWithRetryPropagatesCancellationException() = runTest {
        val policy = NotificationDispatchRetryPolicy()

        assertFailsWith<CancellationException> {
            policy.executeWithRetry(reminderId = "rem_cancel") {
                throw CancellationException("Scope cancelled")
            }
        }
    }
}
