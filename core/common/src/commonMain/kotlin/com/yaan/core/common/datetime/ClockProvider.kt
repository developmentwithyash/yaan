package com.yaan.core.common.datetime

import kotlinx.datetime.Clock
import kotlinx.datetime.Instant
import kotlin.concurrent.Volatile
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

/**
 * Deterministic epoch clock provider abstraction for core and feature modules (Issue #173).
 * Extends [YaanClock] so any [ClockProvider] implementation can also satisfy [YaanClock] dependencies.
 */
interface ClockProvider : YaanClock {
    override fun now(): Instant

    override fun nowEpochMs(): Long = now().toEpochMilliseconds()
}

/**
 * Production [ClockProvider] backed by KotlinX [Clock.System].
 */
object SystemClockProvider : ClockProvider {
    override fun now(): Instant = Clock.System.now()
}

/**
 * Controllable [ClockProvider] for deterministic unit and integration testing.
 */
class TestClockProvider(
    initialInstant: Instant = Instant.fromEpochMilliseconds(0L),
) : ClockProvider {

    constructor(initialEpochMs: Long) : this(Instant.fromEpochMilliseconds(initialEpochMs))

    @Volatile
    private var currentInstant: Instant = initialInstant

    override fun now(): Instant = currentInstant

    fun advanceBy(duration: Duration) {
        require(!duration.isNegative()) { "advanceBy duration must be non-negative, was $duration" }
        currentInstant = currentInstant + duration
    }

    fun advanceByMillis(millis: Long) {
        require(millis >= 0L) { "advanceByMillis must be non-negative, was $millis" }
        advanceBy(millis.milliseconds)
    }

    fun advanceBySeconds(seconds: Long) {
        require(seconds >= 0L) { "advanceBySeconds must be non-negative, was $seconds" }
        advanceBy(seconds.seconds)
    }

    fun setInstant(instant: Instant) {
        currentInstant = instant
    }

    fun setEpochMs(epochMs: Long) {
        currentInstant = Instant.fromEpochMilliseconds(epochMs)
    }
}
