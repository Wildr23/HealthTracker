package com.gymtracker.app.domain

import kotlinx.serialization.Serializable
import kotlin.math.roundToInt

@Serializable
enum class ActiveReminderStatus {
    NAGGING,
    SNOOZED
}

enum class StackReminderSoundPreset(val channelKey: String) {
    WARM_MARIMBA("warm"),
    BRIGHT_CHIME("bright"),
    URGENT_MELODY("urgent"),
    SYSTEM_ALARM("system_alarm");

    companion object {
        fun fromNameOrDefault(raw: String?): StackReminderSoundPreset =
            raw?.let { runCatching { valueOf(it) }.getOrNull() } ?: WARM_MARIMBA
    }
}

@Serializable
data class ActiveStackReminderSession(
    val minuteOfDay: Int,
    val logicalDateIso: String,
    val itemIds: List<Long>,
    val scheduleIds: List<Long>,
    val status: ActiveReminderStatus,
    val nagCount: Int,
    val firstFiredEpochMs: Long,
    val nextTriggerEpochMs: Long
)

object StackReminderPolicy {
    const val DEFAULT_NAG_ENABLED = true
    const val DEFAULT_NAG_INTERVAL_MIN = 5
    const val DEFAULT_NAG_MAX_MIN = 60
    const val DEFAULT_SNOOZE_MIN = 30
    val DEFAULT_SOUND_PRESET = StackReminderSoundPreset.WARM_MARIMBA
    const val DEFAULT_USE_ALARM_VOLUME = true
    const val DEFAULT_INSISTENT_RING = false

    val ALLOWED_NAG_INTERVALS = listOf(3, 5, 10, 15)
    val ALLOWED_NAG_MAX_MINUTES = listOf(30, 60, 120)
    val ALLOWED_SNOOZE_MINUTES = listOf(15, 30, 60)

    fun maxPings(intervalMinutes: Int, maxMinutes: Int): Int {
        val safeInterval = intervalMinutes.coerceIn(1, 60)
        val safeMax = maxMinutes.coerceAtLeast(safeInterval)
        return 1 + (safeMax / safeInterval)
    }

    fun isFinalPing(nagCount: Int, intervalMinutes: Int, maxMinutes: Int): Boolean {
        return nagCount >= maxPings(intervalMinutes, maxMinutes)
    }

    fun elapsedMinutes(
        firstFiredEpochMs: Long,
        nowEpochMs: Long,
        nagCount: Int,
        intervalMinutes: Int
    ): Int {
        val safeInterval = intervalMinutes.coerceAtLeast(1)
        val minByCount = ((nagCount - 1).coerceAtLeast(0)) * safeInterval
        if (firstFiredEpochMs <= 0L || nowEpochMs <= firstFiredEpochMs) {
            return minByCount
        }
        val actualMin = ((nowEpochMs - firstFiredEpochMs) / 60_000.0).roundToInt().coerceAtLeast(0)
        return maxOf(actualMin, minByCount)
    }

    fun nextNagTriggerEpochMs(nowEpochMs: Long, intervalMinutes: Int): Long {
        return nowEpochMs + intervalMinutes.coerceIn(1, 60) * 60_000L
    }

    fun nextSnoozeTriggerEpochMs(nowEpochMs: Long, snoozeMinutes: Int): Long {
        return nowEpochMs + snoozeMinutes.coerceIn(5, 180) * 60_000L
    }

    fun pruneStaleSessions(
        sessions: Map<Int, ActiveStackReminderSession>,
        logicalTodayIso: String
    ): Map<Int, ActiveStackReminderSession> {
        if (sessions.isEmpty()) return emptyMap()
        return sessions.filterValues { session ->
            session.logicalDateIso == logicalTodayIso && session.itemIds.isNotEmpty()
        }
    }
}
