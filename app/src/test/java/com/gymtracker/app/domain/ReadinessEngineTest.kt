package com.gymtracker.app.domain

import com.gymtracker.app.data.db.DailyVitalsEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate

class ReadinessEngineTest {

    @Test
    fun `empty vitals prompts watch or ring sync with good baseline default`() {
        val snap = ReadinessEngine.computeReadiness(emptyList(), hasActiveIllness = false)
        assertEquals(82, snap.score0To100)
        assertEquals(ReadinessStatus.GOOD, snap.status)
        assertTrue(snap.signals.any { it.id == "no_vitals_yet" })
    }

    @Test
    fun `peak sleep and lower resting HR produce PEAK readiness`() {
        val baseDate = LocalDate.of(2026, 11, 1)
        val rows = (0..6).map { offset ->
            DailyVitalsEntity(
                date = baseDate.plusDays(offset.toLong()),
                sleepMinutes = 470,
                restingHr = if (offset == 6) 50 else 54,
                spo2Avg = 98.0,
                wristTempDeltaC = 0.0
            )
        }
        val snap = ReadinessEngine.computeReadiness(rows, hasActiveIllness = false)
        assertEquals(ReadinessStatus.PEAK, snap.status)
        assertTrue(snap.score0To100 >= 85)
        assertTrue(snap.signals.any { it.id == "sleep_good" && !it.isWarning })
    }

    @Test
    fun `elevated resting HR, temp spike and low sleep flag early illness and LOW readiness`() {
        val baseDate = LocalDate.of(2026, 11, 1)
        val baseline = (0..4).map { offset ->
            DailyVitalsEntity(
                date = baseDate.plusDays(offset.toLong()),
                sleepMinutes = 460,
                restingHr = 54,
                spo2Avg = 98.0,
                wristTempDeltaC = 0.0
            )
        }
        val today = DailyVitalsEntity(
            date = baseDate.plusDays(5),
            sleepMinutes = 310,
            restingHr = 64,
            spo2Avg = 94.0,
            wristTempDeltaC = 0.7
        )
        val snap = ReadinessEngine.computeReadiness(baseline + today, hasActiveIllness = false)
        assertEquals(ReadinessStatus.LOW, snap.status)
        assertTrue(snap.score0To100 < 48)
        val ids = snap.signals.map { it.id }.toSet()
        assertTrue("sleep_low" in ids)
        assertTrue("rhr_elevated" in ids)
        assertTrue("temp_spike" in ids)
        assertTrue("spo2_low" in ids)
    }

    @Test
    fun `active illness in journal lowers readiness even with normal vitals`() {
        val row = DailyVitalsEntity(
            date = LocalDate.of(2026, 11, 20),
            sleepMinutes = 430,
            restingHr = 56
        )
        val snap = ReadinessEngine.computeReadiness(listOf(row), hasActiveIllness = true)
        assertTrue(snap.signals.any { it.id == "active_illness" && it.isWarning })
        assertTrue(snap.score0To100 <= 60)
    }

    @Test
    fun `elevated daytime non-workout HR drops readiness while workout HR spikes are excluded`() {
        val now = Instant.parse("2026-11-27T16:00:00Z")
        val row = DailyVitalsEntity(
            date = LocalDate.of(2026, 11, 27),
            sleepMinutes = 450,
            restingHr = 56
        )

        // Elevated non-workout daytime HR (~92 vs ~70 baseline)
        val highCtx = LiveDaytimeHrContext(
            todaySamples = listOf(
                LiveDaytimeHrSample(now.minusSeconds(1800), 92),
                LiveDaytimeHrSample(now.minusSeconds(900), 94),
                LiveDaytimeHrSample(now.minusSeconds(300), 90)
            ),
            historicalDailyAvgBpms = listOf(70, 71, 69, 72),
            now = now
        )
        val highSnap = ReadinessEngine.computeReadiness(listOf(row), liveHr = highCtx)
        assertTrue(highSnap.signals.any { it.id == "live_hr_high" && it.isWarning })
        assertTrue(highSnap.score0To100 < 80)

        // High HR inside workout window is excluded, leaving calm daytime HR (~68)
        val workoutFilteredCtx = LiveDaytimeHrContext(
            todaySamples = listOf(
                LiveDaytimeHrSample(now.minusSeconds(5400), 152), // inside workout
                LiveDaytimeHrSample(now.minusSeconds(600), 66),   // calm later
                LiveDaytimeHrSample(now.minusSeconds(300), 68)
            ),
            historicalDailyAvgBpms = listOf(72, 73, 71, 74),
            workoutWindowsToday = listOf(now.minusSeconds(7200) to now.minusSeconds(3600)),
            now = now
        )
        val calmSnap = ReadinessEngine.computeReadiness(listOf(row), liveHr = workoutFilteredCtx)
        assertTrue(calmSnap.score0To100 > highSnap.score0To100)
        assertTrue(calmSnap.describeActiveInputs(isUk = false).contains("Daytime HR"))
    }
}
