package com.yaan.core.common.datetime

import com.yaan.core.common.di.commonModule
import kotlinx.datetime.Instant
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

class ClockProviderTest {

    @Test
    fun `TestClockProvider holds fixed instant and advances deterministically`() {
        val initial = Instant.fromEpochMilliseconds(1_750_000_000_000L)
        val clock = TestClockProvider(initial)
        val provider: ClockProvider = clock

        assertEquals(initial, provider.now())
        assertEquals(1_750_000_000_000L, provider.nowEpochMs())

        clock.advanceBy(45.seconds)
        assertEquals(1_750_000_045_000L, provider.nowEpochMs())

        clock.advanceByMillis(500L)
        assertEquals(1_750_000_045_500L, provider.nowEpochMs())

        clock.advanceBySeconds(15L)
        assertEquals(1_750_000_060_500L, provider.nowEpochMs())

        clock.advanceBy(2.minutes)
        assertEquals(1_750_000_180_500L, provider.nowEpochMs())

        val overrideInstant = Instant.parse("2026-12-05T00:00:00Z")
        clock.setInstant(overrideInstant)
        assertEquals(overrideInstant, provider.now())
        assertEquals(overrideInstant.toEpochMilliseconds(), provider.nowEpochMs())

        clock.setEpochMs(1_800_000_000_123L)
        assertEquals(1_800_000_000_123L, provider.nowEpochMs())
    }

    @Test
    fun `TestClockProvider rejects negative step advancements`() {
        val clock = TestClockProvider(initialEpochMs = 1_000L)

        assertFailsWith<IllegalArgumentException> {
            clock.advanceBy((-10).milliseconds)
        }
        assertFailsWith<IllegalArgumentException> {
            clock.advanceByMillis(-1L)
        }
        assertFailsWith<IllegalArgumentException> {
            clock.advanceBySeconds(-1L)
        }
        assertEquals(1_000L, clock.nowEpochMs())
    }

    @Test
    fun `SystemClockProvider delegates to system epoch clock`() {
        val provider: ClockProvider = SystemClockProvider
        val now = provider.now()
        val nowMs = provider.nowEpochMs()

        assertTrue(nowMs > 1_700_000_000_000L)
        assertTrue(kotlin.math.abs(now.toEpochMilliseconds() - nowMs) <= 1_000L)
    }

    @Test
    fun `commonModule resolves ClockProvider as SystemClockProvider`() {
        stopKoin()
        val koinApp = startKoin {
            modules(commonModule)
        }
        try {
            val resolved = koinApp.koin.get<ClockProvider>()
            assertEquals(SystemClockProvider, resolved)
        } finally {
            stopKoin()
        }
    }
}
