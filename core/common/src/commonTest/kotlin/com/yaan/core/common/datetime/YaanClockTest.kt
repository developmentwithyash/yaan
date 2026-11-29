package com.yaan.core.common.datetime

import kotlinx.datetime.Instant
import kotlinx.datetime.TimeZone
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

class YaanClockTest {

    @Test
    fun testFakeYaanClockInitialTimeAndEpochConsistency() {
        val fixedInstant = Instant.fromEpochMilliseconds(1_792_022_400_000L)
        val clock: YaanClock = FakeYaanClock(fixedInstant)

        assertEquals(fixedInstant, clock.now())
        assertEquals(1_792_022_400_000L, clock.nowEpochMs())
        assertEquals(fixedInstant, nowInstant(clock))
        assertEquals(1_792_022_400_000L, nowEpochMs(clock))
    }

    @Test
    fun testFakeYaanClockAdvanceByDurationAndMillisAndSetTime() {
        val start = Instant.fromEpochMilliseconds(1_700_000_000_000L)
        val fakeClock = FakeYaanClock(start)

        fakeClock.advanceBy(5.minutes)
        assertEquals(start + 5.minutes, fakeClock.now())
        assertEquals(1_700_000_300_000L, fakeClock.nowEpochMs())

        fakeClock.advanceByMillis(15_500L)
        assertEquals(1_700_000_315_500L, fakeClock.nowEpochMs())

        fakeClock.advanceBy(30.seconds)
        assertEquals(1_700_000_345_500L, fakeClock.nowEpochMs())

        val overrideInstant = Instant.fromEpochMilliseconds(1_800_000_000_000L)
        fakeClock.setTime(overrideInstant)
        assertEquals(overrideInstant, fakeClock.now())
        assertEquals(1_800_000_000_000L, fakeClock.nowEpochMs())

        fakeClock.setEpochMs(1_800_000_123_456L)
        assertEquals(1_800_000_123_456L, fakeClock.nowEpochMs())
        assertEquals(Instant.fromEpochMilliseconds(1_800_000_123_456L), fakeClock.now())
    }

    @Test
    fun testSystemYaanClockTracksRealEpochTime() {
        val systemClock: YaanClock = SystemYaanClock
        val epochMs = systemClock.nowEpochMs()
        val instant = systemClock.now()

        assertTrue(epochMs > 1_700_000_000_000L)
        assertTrue(kotlin.math.abs(instant.toEpochMilliseconds() - epochMs) <= 1_000L)
    }

    @Test
    fun testDateTimeExtensionsFormatDeterministicallyWithInjectedClock() {
        // 2026-11-29T09:05:00Z
        val utcInstant = Instant.parse("2026-11-29T09:05:00Z")
        val fakeClock = FakeYaanClock(utcInstant)

        val formattedTime = formatCurrentTime(fakeClock, TimeZone.UTC)
        assertEquals("9:05 AM", formattedTime)

        val localDateTime = currentLocalDateTime(fakeClock, TimeZone.UTC)
        assertEquals(2026, localDateTime.year)
        assertEquals(11, localDateTime.monthNumber)
        assertEquals(29, localDateTime.dayOfMonth)
        assertEquals("Sunday, November 29", localDateTime.date.formatEditorialDate())
        assertEquals("9:05 AM", utcInstant.formatTimeOnly(TimeZone.UTC))
    }

    @Test
    fun testCommonModuleProvidesYaanClockBinding() {
        stopKoin()
        val koinApp = startKoin {
            modules(com.yaan.core.common.di.commonModule)
        }
        try {
            val resolvedClock = koinApp.koin.get<YaanClock>()
            assertEquals(SystemYaanClock, resolvedClock)
        } finally {
            stopKoin()
        }
    }
}
