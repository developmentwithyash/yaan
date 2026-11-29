package com.yaan.core.domain.model

/**
 * Priority hierarchy for reminders (#119) with comparative weights and badge tint colors.
 */
enum class ReminderPriority(
    val priorityWeight: Int,
    val badgeTintHex: Long,
    val badgeTintName: String,
) {
    LOW(priorityWeight = 1, badgeTintHex = 0xFF6B7280L, badgeTintName = "SlateGray"),
    NORMAL(priorityWeight = 2, badgeTintHex = 0xFF2563EBL, badgeTintName = "CobaltBlue"),
    HIGH(priorityWeight = 3, badgeTintHex = 0xFFD97706L, badgeTintName = "AmberOrange"),
    URGENT(priorityWeight = 4, badgeTintHex = 0xFFDC2626L, badgeTintName = "CrimsonRed");

    companion object {
        fun fromWeightOrDefault(weight: Int?, fallback: ReminderPriority = NORMAL): ReminderPriority {
            if (weight == null) return fallback
            return entries.firstOrNull { it.priorityWeight == weight } ?: fallback
        }

        fun fromNameOrDefault(raw: String?, fallback: ReminderPriority = NORMAL): ReminderPriority {
            val normalized = raw?.trim()?.uppercase() ?: return fallback
            return entries.firstOrNull { it.name == normalized } ?: fallback
        }
    }
}

typealias ReminderPriorityLevel = ReminderPriority

/**
 * Comparator ordering reminders by highest priority weight first, then earliest due timestamp.
 */
val ReminderPriorityComparator: Comparator<Reminder> =
    compareByDescending<Reminder> { it.priority.priorityWeight }
        .thenBy { it.triggerTime }
        .thenBy { it.createdAt }
        .thenBy { it.id }

fun Iterable<Reminder>.sortedByPriorityAndDueDate(): List<Reminder> =
    sortedWith(ReminderPriorityComparator)
