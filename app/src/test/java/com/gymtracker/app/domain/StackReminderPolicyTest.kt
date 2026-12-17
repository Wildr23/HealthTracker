package com.gymtracker.app.domain

import com.gymtracker.app.work.StackReminderNotifier
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StackReminderPolicyTest {

    @Test
    fun maxPings_and_isFinalPing_respectIntervalAndCap() {
        assertEquals(13, StackReminderPolicy.maxPings(intervalMinutes = 5, maxMinutes = 60))
        assertFalse(StackReminderPolicy.isFinalPing(nagCount = 12, intervalMinutes = 5, maxMinutes = 60))
        assertTrue(StackReminderPolicy.isFinalPing(nagCount = 13, intervalMinutes = 5, maxMinutes = 60))

        assertEquals(4, StackReminderPolicy.maxPings(intervalMinutes = 10, maxMinutes = 30))
        assertFalse(StackReminderPolicy.isFinalPing(nagCount = 3, intervalMinutes = 10, maxMinutes = 30))
        assertTrue(StackReminderPolicy.isFinalPing(nagCount = 4, intervalMinutes = 10, maxMinutes = 30))

        assertEquals(5, StackReminderPolicy.maxPings(intervalMinutes = 15, maxMinutes = 60))
        assertFalse(StackReminderPolicy.isFinalPing(nagCount = 4, intervalMinutes = 15, maxMinutes = 60))
        assertTrue(StackReminderPolicy.isFinalPing(nagCount = 5, intervalMinutes = 15, maxMinutes = 60))
    }

    @Test
    fun elapsedMinutes_usesActualDeltaAndFloorsByNagCount() {
        val t0 = 1_700_000_000_000L
        assertEquals(0, StackReminderPolicy.elapsedMinutes(t0, t0, nagCount = 1, intervalMinutes = 5))
        assertEquals(10, StackReminderPolicy.elapsedMinutes(t0, t0 + 10 * 60_000L, nagCount = 3, intervalMinutes = 5))
        // Even if clock is behind, floor at (nagCount - 1) * intervalMinutes
        assertEquals(10, StackReminderPolicy.elapsedMinutes(t0, t0 + 2 * 60_000L, nagCount = 3, intervalMinutes = 5))
    }

    @Test
    fun pruneStaleSessions_dropsPreviousDayAndEmptyItems() {
        val today = "2026-12-16"
        val yesterday = "2026-12-15"
        val keep = ActiveStackReminderSession(
            minuteOfDay = 9 * 60,
            logicalDateIso = today,
            itemIds = listOf(1L, 2L),
            scheduleIds = listOf(10L, 20L),
            status = ActiveReminderStatus.NAGGING,
            nagCount = 2,
            firstFiredEpochMs = 1000L,
            nextTriggerEpochMs = 2000L
        )
        val staleDate = keep.copy(minuteOfDay = 14 * 60, logicalDateIso = yesterday)
        val emptyItems = keep.copy(minuteOfDay = 20 * 60, itemIds = emptyList(), scheduleIds = emptyList())

        val pruned = StackReminderPolicy.pruneStaleSessions(
            sessions = mapOf(
                9 * 60 to keep,
                14 * 60 to staleDate,
                20 * 60 to emptyItems
            ),
            logicalTodayIso = today
        )

        assertEquals(1, pruned.size)
        assertEquals(keep, pruned[9 * 60])
    }

    @Test
    fun channelIdFor_generatesUniqueImmutableChannelPerPresetAndVolumeMode() {
        val ids = StackReminderSoundPreset.entries.flatMap { preset ->
            listOf(
                StackReminderNotifier.channelIdFor(preset, useAlarmVolume = true),
                StackReminderNotifier.channelIdFor(preset, useAlarmVolume = false)
            )
        }
        assertEquals(8, ids.toSet().size)
        assertEquals("stack_reminders_v4_warm_alarm", StackReminderNotifier.channelIdFor(StackReminderSoundPreset.WARM_MARIMBA, true))
        assertEquals("stack_reminders_v4_bright_notif", StackReminderNotifier.channelIdFor(StackReminderSoundPreset.BRIGHT_CHIME, false))
        assertEquals("stack_reminders_v4_urgent_alarm", StackReminderNotifier.channelIdFor(StackReminderSoundPreset.URGENT_MELODY, true))
        assertEquals("stack_reminders_v4_system_alarm_notif", StackReminderNotifier.channelIdFor(StackReminderSoundPreset.SYSTEM_ALARM, false))
        assertEquals(StackReminderSoundPreset.WARM_MARIMBA, StackReminderSoundPreset.fromNameOrDefault("UNKNOWN"))
    }
}
