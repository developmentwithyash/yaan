package com.yaan.core.common.datetime

import kotlinx.datetime.Clock
import kotlinx.datetime.Instant
import kotlin.concurrent.Volatile
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds

/**
 * Clock abstraction for deterministic time retrieval across core and feature modules (Issue #77).
 * Allows unit tests to inject [FakeYaanClock] and advance virtual time cleanly without wall-clock flakiness.
 */
interface YaanClock {
    fun now(): Instant

    fun nowEpochMs(): Long = now().toEpochMilliseconds()
}

/**
 * Production clock backed by KotlinX [Clock.System].
 */
object SystemYaanClock : YaanClock {
    override fun now(): Instant = Clock.System.now()
}

/**
 * Controllable clock implementation for deterministic unit and integration testing.
 */
class FakeYaanClock(
    initialInstant: Instant = Instant.fromEpochMilliseconds(0L)
) : YaanClock {

    @Volatile
    private var currentInstant: Instant = initialInstant

    override fun now(): Instant = currentInstant

    fun advanceBy(duration: Duration) {
        currentInstant = currentInstant + duration
    }

    fun advanceByMillis(millis: Long) {
        advanceBy(millis.milliseconds)
    }

    fun setTime(instant: Instant) {
        currentInstant = instant
    }

    fun setEpochMs(epochMs: Long) {
        currentInstant = Instant.fromEpochMilliseconds(epochMs)
    }
}
