package com.yaan.core.common.ratelimit

import com.yaan.core.common.datetime.FakeYaanClock
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds

class ClientTokenBucketRateLimiterTest {

    @Test
    fun testTryAcquireRefillsAndRespectsCapacity() {
        val clock = FakeYaanClock(Instant.fromEpochMilliseconds(1_000_000L))
        val limiter = TokenBucketRateLimiter(capacity = 3, refillTokensPerSecond = 2.0, clock = clock)

        assertTrue(limiter.tryAcquire())
        assertTrue(limiter.tryAcquire())
        assertTrue(limiter.tryAcquire())
        assertFalse(limiter.tryAcquire())

        // After 500ms at 2 tokens/sec -> +1 token
        clock.advanceBy(500.milliseconds)
        assertTrue(limiter.tryAcquire())
        assertFalse(limiter.tryAcquire())

        // After 5s -> caps cleanly at 3 tokens
        clock.advanceBy(5_000.milliseconds)
        assertTrue(limiter.tryAcquire(3))
        assertFalse(limiter.tryAcquire(1))
    }

    @Test
    fun testConcurrentTryAcquireNeverExceedsBucketCapacity() = runTest {
        val clock = FakeYaanClock(Instant.fromEpochMilliseconds(2_000_000L))
        val limiter = ClientTokenBucketRateLimiter(capacity = 5, refillTokensPerSecond = 1.0, clock = clock)

        val results = (1..20).map {
            async { limiter.tryAcquire(1) }
        }.awaitAll()

        assertEquals(5, results.count { it })
        assertEquals(15, results.count { !it })
    }

    @Test
    fun testSuspendAcquireWaitsForRefillAndGuardsInvalidArgs() = runTest {
        val clock = FakeYaanClock(Instant.fromEpochMilliseconds(3_000_000L))
        val limiter = TokenBucketRateLimiter(capacity = 2, refillTokensPerSecond = 10.0, clock = clock)

        assertTrue(limiter.tryAcquire(2))
        limiter.acquire(tokens = 1) { waitMs -> clock.advanceByMillis(waitMs) }
        assertTrue(clock.nowEpochMs() >= 3_000_100L)

        assertFailsWith<IllegalArgumentException> { TokenBucketRateLimiter(0, 1.0) }
        assertFailsWith<IllegalArgumentException> { TokenBucketRateLimiter(5, 0.0) }
        assertFailsWith<IllegalArgumentException> { limiter.tryAcquire(0) }
        assertFailsWith<IllegalArgumentException> { limiter.tryAcquire(3) }
    }
}
