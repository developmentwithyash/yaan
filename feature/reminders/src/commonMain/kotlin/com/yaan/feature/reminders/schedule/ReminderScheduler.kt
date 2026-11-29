package com.yaan.feature.reminders.schedule

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.Instant
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.plus
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * Compact 8-bit Monday-Sunday recurring weekday schedule bitmask (#103).
 */
@Serializable
data class DaysOfWeekBitmask(val mask: Byte) {

    fun includes(day: DayOfWeek): Boolean = (mask.toInt() and flagFor(day).toInt()) != 0

    fun toDays(): Set<DayOfWeek> = DayOfWeek.entries.filterTo(linkedSetOf()) { includes(it) }

    fun nextOccurrence(
        fromEpochMs: Long,
        targetHour: Int,
        targetMinute: Int,
        timeZone: TimeZone = TimeZone.UTC,
    ): Long {
        require((mask.toInt() and VALID_DAYS_MASK) != 0) {
            "DaysOfWeekBitmask must include at least one day of the week"
        }
        require(targetHour in 0..23) { "targetHour must be in 0..23, got $targetHour" }
        require(targetMinute in 0..59) { "targetMinute must be in 0..59, got $targetMinute" }

        val baseLocalDate = Instant.fromEpochMilliseconds(fromEpochMs).toLocalDateTime(timeZone).date
        val targetTime = LocalTime(targetHour, targetMinute)

        for (dayOffset in 0..7) {
            val candidateDate = baseLocalDate.plus(dayOffset, DateTimeUnit.DAY)
            if (includes(candidateDate.dayOfWeek)) {
                val candidateEpochMs = LocalDateTime(candidateDate, targetTime)
                    .toInstant(timeZone)
                    .toEpochMilliseconds()
                if (candidateEpochMs > fromEpochMs) {
                    return candidateEpochMs
                }
            }
        }
        error("No matching weekday found within 7 days for mask=$mask")
    }

    fun toJson(): String = json.encodeToString(this)

    companion object {
        const val MONDAY: Byte = 1
        const val TUESDAY: Byte = 2
        const val WEDNESDAY: Byte = 4
        const val THURSDAY: Byte = 8
        const val FRIDAY: Byte = 16
        const val SATURDAY: Byte = 32
        const val SUNDAY: Byte = 64

        private const val VALID_DAYS_MASK: Int = 0b0111_1111
        private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

        val WEEKDAYS: DaysOfWeekBitmask = of(
            DayOfWeek.MONDAY,
            DayOfWeek.TUESDAY,
            DayOfWeek.WEDNESDAY,
            DayOfWeek.THURSDAY,
            DayOfWeek.FRIDAY
        )

        val WEEKENDS: DaysOfWeekBitmask = of(DayOfWeek.SATURDAY, DayOfWeek.SUNDAY)

        val EVERY_DAY: DaysOfWeekBitmask = of(*DayOfWeek.entries.toTypedArray())

        fun of(vararg days: DayOfWeek): DaysOfWeekBitmask {
            var bits = 0
            for (day in days) {
                bits = bits or flagFor(day).toInt()
            }
            return DaysOfWeekBitmask(bits.toByte())
        }

        fun fromJson(raw: String): DaysOfWeekBitmask = json.decodeFromString(raw)

        private fun flagFor(day: DayOfWeek): Byte = when (day) {
            DayOfWeek.MONDAY -> MONDAY
            DayOfWeek.TUESDAY -> TUESDAY
            DayOfWeek.WEDNESDAY -> WEDNESDAY
            DayOfWeek.THURSDAY -> THURSDAY
            DayOfWeek.FRIDAY -> FRIDAY
            DayOfWeek.SATURDAY -> SATURDAY
            DayOfWeek.SUNDAY -> SUNDAY
        }
    }
}

/**
 * Calculates recurring reminder timestamps in the configured timezone (#103).
 */
class ReminderScheduler(
    private val timeZone: TimeZone = TimeZone.currentSystemDefault(),
) {
    fun nextOccurrence(
        bitmask: DaysOfWeekBitmask,
        fromEpochMs: Long,
        targetHour: Int,
        targetMinute: Int,
    ): Long = bitmask.nextOccurrence(
        fromEpochMs = fromEpochMs,
        targetHour = targetHour,
        targetMinute = targetMinute,
        timeZone = timeZone
    )
}
