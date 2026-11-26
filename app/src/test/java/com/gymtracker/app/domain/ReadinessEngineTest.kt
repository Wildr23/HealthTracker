package com.gymtracker.app.domain

import com.gymtracker.app.data.db.DailyVitalsEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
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
    fun `peak sleep and strong HRV produce PEAK readiness`() {
        val baseDate = LocalDate.of(2026, 11, 1)
        val rows = (0..6).map { offset ->
            DailyVitalsEntity(
                date = baseDate.plusDays(offset.toLong()),
                sleepMinutes = 470,
                restingHr = if (offset == 6) 50 else 54,
                hrvMs = if (offset == 6) 68.0 else 55.0,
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
    fun `elevated resting HR, HRV drop, temp spike and low sleep flag early illness and LOW readiness`() {
        val baseDate = LocalDate.of(2026, 11, 1)
        val baseline = (0..4).map { offset ->
            DailyVitalsEntity(
                date = baseDate.plusDays(offset.toLong()),
                sleepMinutes = 460,
                restingHr = 54,
                hrvMs = 60.0,
                spo2Avg = 98.0,
                wristTempDeltaC = 0.0
            )
        }
        val today = DailyVitalsEntity(
            date = baseDate.plusDays(5),
            sleepMinutes = 310,
            restingHr = 64,
            hrvMs = 38.0,
            spo2Avg = 94.0,
            wristTempDeltaC = 0.7
        )
        val snap = ReadinessEngine.computeReadiness(baseline + today, hasActiveIllness = false)
        assertEquals(ReadinessStatus.LOW, snap.status)
        assertTrue(snap.score0To100 < 48)
        val ids = snap.signals.map { it.id }.toSet()
        assertTrue("sleep_low" in ids)
        assertTrue("rhr_elevated" in ids)
        assertTrue("hrv_drop" in ids)
        assertTrue("temp_spike" in ids)
        assertTrue("spo2_low" in ids)
    }

    @Test
    fun `active illness in journal lowers readiness even with normal vitals`() {
        val row = DailyVitalsEntity(
            date = LocalDate.of(2026, 11, 20),
            sleepMinutes = 430,
            restingHr = 56,
            hrvMs = 52.0
        )
        val snap = ReadinessEngine.computeReadiness(listOf(row), hasActiveIllness = true)
        assertTrue(snap.signals.any { it.id == "active_illness" && it.isWarning })
        assertTrue(snap.score0To100 <= 60)
    }
}
