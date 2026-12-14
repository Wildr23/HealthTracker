package com.gymtracker.app.domain

import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId

/**
 * Pure-Kotlin logical waking-day clock for supplement Stack logging and adherence.
 *
 * Times between 00:00 and (cutoffHour - 1):59 (default 04:00 AM) belong to the previous
 * calendar date so late-night bedtime supplements (e.g. Magnesium/Protein at 00:30)
 * are credited to the waking day that is ending.
 *
 * IMPORTANT: Never use this for CaffeineHalfLifeEngine decay calculations — caffeine
 * pharmacokinetics must remain strictly on real wall-clock Instant/epoch timestamps.
 */
object StackDayClock {
    const val DEFAULT_CUTOFF_HOUR: Int = 4

    fun logicalDateFor(
        now: LocalDateTime,
        cutoffHour: Int = DEFAULT_CUTOFF_HOUR
    ): LocalDate {
        val safeCutoff = cutoffHour.coerceIn(0, 23)
        return if (now.hour < safeCutoff) {
            now.toLocalDate().minusDays(1)
        } else {
            now.toLocalDate()
        }
    }

    fun logicalDateFor(
        instant: Instant,
        zoneId: ZoneId = ZoneId.systemDefault(),
        cutoffHour: Int = DEFAULT_CUTOFF_HOUR
    ): LocalDate = logicalDateFor(instant.atZone(zoneId).toLocalDateTime(), cutoffHour)

    fun logicalToday(
        zoneId: ZoneId = ZoneId.systemDefault(),
        now: Instant = Instant.now(),
        cutoffHour: Int = DEFAULT_CUTOFF_HOUR
    ): LocalDate = logicalDateFor(now, zoneId, cutoffHour)

    /**
     * Half-open real-world Instant window `[start, end)` for a logical waking day:
     * `[logicalDate cutoffHour:00, (logicalDate + 1) cutoffHour:00)` in [zoneId].
     */
    fun windowForLogicalDate(
        logicalDate: LocalDate,
        zoneId: ZoneId = ZoneId.systemDefault(),
        cutoffHour: Int = DEFAULT_CUTOFF_HOUR
    ): Pair<Instant, Instant> {
        val safeCutoff = cutoffHour.coerceIn(0, 23)
        val start = logicalDate.atTime(LocalTime.of(safeCutoff, 0)).atZone(zoneId).toInstant()
        val end = logicalDate.plusDays(1).atTime(LocalTime.of(safeCutoff, 0)).atZone(zoneId).toInstant()
        return start to end
    }

    /**
     * Resolves a realistic `takenAt` timestamp when logging a supplement for [selectedLogicalDate]:
     * - When [selectedLogicalDate] equals the current logical waking day, returns real wall-clock [now]
     *   so an intake at 00:30 preserves its real timestamp while mapping to yesterday's logical day.
     * - When backfilling a past day via the date switcher, uses [scheduledTime] (or 12:00 noon),
     *   placing pre-cutoff times (00:00..cutoffHour-1) on `selectedLogicalDate.plusDays(1)` so the
     *   resulting instant maps back to [selectedLogicalDate].
     */
    fun defaultTakenAtForLogicalDate(
        selectedLogicalDate: LocalDate,
        scheduledTime: LocalTime? = null,
        now: Instant = Instant.now(),
        zoneId: ZoneId = ZoneId.systemDefault(),
        cutoffHour: Int = DEFAULT_CUTOFF_HOUR
    ): Instant {
        val currentLogical = logicalDateFor(now, zoneId, cutoffHour)
        if (selectedLogicalDate == currentLogical) {
            return now
        }
        val safeCutoff = cutoffHour.coerceIn(0, 23)
        val time = scheduledTime ?: LocalTime.NOON
        val calendarDate = if (time.hour < safeCutoff) {
            selectedLogicalDate.plusDays(1)
        } else {
            selectedLogicalDate
        }
        return calendarDate.atTime(time).atZone(zoneId).toInstant()
    }

    /**
     * Resolves a user-picked intake timestamp from a time picker dialog:
     * - If [relativeOffsetMinutes] is non-null (e.g. `0` for "Now", `30` for "-30m", `60` for "-1h"),
     *   subtracts directly from [now] so midnight offsets never wrap 23 hours into the future.
     * - Otherwise maps [selectedTime] onto [selectedLogicalDate], placing pre-cutoff hours
     *   (`00:00..cutoffHour-1`) on `selectedLogicalDate.plusDays(1)` so late-night entries
     *   stay inside [selectedLogicalDate].
     */
    fun resolvePickerInstant(
        selectedLogicalDate: LocalDate,
        selectedTime: LocalTime,
        relativeOffsetMinutes: Long? = null,
        now: Instant = Instant.now(),
        zoneId: ZoneId = ZoneId.systemDefault(),
        cutoffHour: Int = DEFAULT_CUTOFF_HOUR
    ): Instant {
        if (relativeOffsetMinutes != null) {
            return now.minusSeconds(relativeOffsetMinutes.coerceAtLeast(0L) * 60L)
        }
        val safeCutoff = cutoffHour.coerceIn(0, 23)
        val calendarDate = if (selectedTime.hour < safeCutoff) {
            selectedLogicalDate.plusDays(1)
        } else {
            selectedLogicalDate
        }
        return calendarDate.atTime(selectedTime).atZone(zoneId).toInstant()
    }
}
