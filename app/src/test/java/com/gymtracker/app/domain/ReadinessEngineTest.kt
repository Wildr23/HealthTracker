package com.gymtracker.app.domain

import com.gymtracker.app.data.db.DailyVitalsEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate

class ReadinessEngineTest {

    @Test
    fun `empty vitals returns UNAVAILABLE with null score`() {
        val snap = ReadinessEngine.computeReadiness(emptyList(), hasActiveIllness = false)
        assertNull(snap.score0To100)
        assertEquals(ReadinessStatus.UNAVAILABLE, snap.status)
        assertNull(snap.gymDecision)
        assertTrue(snap.signals.any { it.id == "no_vitals_yet" })
    }

    @Test
    fun `stale vitals older than 48h return UNAVAILABLE`() {
        val today = LocalDate.of(2026, 12, 1)
        val staleRow = DailyVitalsEntity(
            date = today.minusDays(4),
            sleepMinutes = 450,
            restingHr = 54
        )
        val snap = ReadinessEngine.computeReadiness(listOf(staleRow), hasActiveIllness = false, today = today)
        assertNull(snap.score0To100)
        assertEquals(ReadinessStatus.UNAVAILABLE, snap.status)
        assertTrue(snap.signals.any { it.id == "stale_vitals" })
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
        val snap = ReadinessEngine.computeReadiness(rows, hasActiveIllness = false, today = baseDate.plusDays(6))
        assertEquals(ReadinessStatus.PEAK, snap.status)
        assertTrue(snap.score0To100!! >= 85)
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
        val snap = ReadinessEngine.computeReadiness(baseline + today, hasActiveIllness = false, today = baseDate.plusDays(5))
        assertEquals(ReadinessStatus.LOW, snap.status)
        assertTrue(snap.score0To100!! < 48)
        val ids = snap.signals.map { it.id }.toSet()
        assertTrue("sleep_low" in ids)
        assertTrue("rhr_elevated" in ids)
        assertTrue("temp_spike" in ids)
        assertTrue("spo2_low" in ids)
    }

    @Test
    fun `active illness in journal lowers readiness even with normal vitals`() {
        val day = LocalDate.of(2026, 11, 20)
        val row = DailyVitalsEntity(
            date = day,
            sleepMinutes = 430,
            restingHr = 56
        )
        val snap = ReadinessEngine.computeReadiness(listOf(row), hasActiveIllness = true, today = day)
        assertTrue(snap.signals.any { it.id == "active_illness" && it.isWarning })
        assertTrue(snap.score0To100!! <= 60)
    }

    @Test
    fun `elevated daytime non-workout HR drops readiness while workout HR spikes are excluded`() {
        val day = LocalDate.of(2026, 11, 27)
        val now = Instant.parse("2026-11-27T16:00:00Z")
        val row = DailyVitalsEntity(
            date = day,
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
        val highSnap = ReadinessEngine.computeReadiness(listOf(row), liveHr = highCtx, today = day)
        assertTrue(highSnap.signals.any { it.id == "live_hr_high" && it.isWarning })
        assertTrue(highSnap.score0To100!! < 80)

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
        val calmSnap = ReadinessEngine.computeReadiness(listOf(row), liveHr = workoutFilteredCtx, today = day)
        assertTrue(calmSnap.score0To100!! > highSnap.score0To100!!)
        assertTrue(calmSnap.describeActiveInputs(isUk = false).contains("Daytime HR"))
    }

    @Test
    fun `sleep architecture ODI-3 and elevated respiratory rate adjust readiness and surface signals`() {
        val base = LocalDate.of(2026, 11, 15)
        val prior = (0..3).map { i ->
            DailyVitalsEntity(
                date = base.plusDays(i.toLong()),
                sleepMinutes = 440,
                restingHr = 54,
                respiratoryRateAvg = 15.0
            )
        }
        val poorArchDay = DailyVitalsEntity(
            date = base.plusDays(4),
            sleepMinutes = 430,
            restingHr = 55,
            respiratoryRateAvg = 17.5, // +2.5 >= 1.8
            spo2MinNight = 88.0,
            sleepDeepMinutes = 40,
            sleepLightMinutes = 340,
            sleepRemMinutes = 50, // restorative = 90/430 = 20.9% (<30%)
            sleepEfficiencyPct = 78.0, // <82%
            spo2Odi3 = 6.2 // >=5.0
        )
        val poorSnap = ReadinessEngine.computeReadiness(prior + poorArchDay, today = base.plusDays(4))
        val poorIds = poorSnap.signals.map { it.id }.toSet()
        assertTrue("sleep_efficiency_low" in poorIds)
        assertTrue("sleep_restorative_low" in poorIds)
        assertTrue("spo2_odi3_elevated" in poorIds)
        assertTrue("spo2_night_dip" in poorIds)
        assertTrue("resp_rate_elevated" in poorIds)
        assertTrue(poorSnap.score0To100!! < 50)

        val strongArchDay = DailyVitalsEntity(
            date = base.plusDays(4),
            sleepMinutes = 460,
            restingHr = 53,
            respiratoryRateAvg = 15.1,
            spo2MinNight = 95.0,
            sleepDeepMinutes = 100,
            sleepLightMinutes = 250,
            sleepRemMinutes = 110, // restorative = 210/460 = 45.7% (>=40%)
            sleepEfficiencyPct = 93.0,
            spo2Odi3 = 0.5
        )
        val strongSnap = ReadinessEngine.computeReadiness(prior + strongArchDay, today = base.plusDays(4))
        assertTrue(strongSnap.signals.any { it.id == "sleep_restorative_good" && !it.isWarning })
        assertTrue(strongSnap.score0To100!! >= 90)
        assertEquals(GymReadinessDecision.GREEN_PUSH, strongSnap.gymDecision)
    }

    @Test
    fun `3-day sleep debt and late HR nadir trigger AMBER or RED gym decision with rationale`() {
        val base = LocalDate.of(2026, 11, 28)
        // 3 consecutive short nights: 380 + 370 + 380 = 1130 vs 1350 target -> 220m cumulative 3d debt
        val rows = listOf(
            DailyVitalsEntity(date = base, sleepMinutes = 380, restingHr = 54),
            DailyVitalsEntity(date = base.plusDays(1), sleepMinutes = 370, restingHr = 55),
            DailyVitalsEntity(
                date = base.plusDays(2),
                sleepMinutes = 380,
                restingHr = 56,
                sleepHrNadirPct = 0.85,
                sleepHrMinNight = 53.0
            )
        )
        val snap = ReadinessEngine.computeReadiness(rows, today = base.plusDays(2))
        assertEquals(220, snap.latestSleepDebt3dMinutes)
        assertEquals(0.85, snap.latestSleepHrNadirPct!!, 0.001)
        val ids = snap.signals.map { it.id }.toSet()
        assertTrue("sleep_debt_3d" in ids)
        assertTrue("hr_nadir_late" in ids)
        assertEquals(GymReadinessDecision.RED_RECOVERY, snap.gymDecision)
        assertTrue(snap.gymDecisionRationaleEn!!.contains("nadir", ignoreCase = true))
        assertTrue(snap.gymDecisionRationaleUk!!.contains("ЧСС"))
    }

    @Test
    fun `low estimated Deep and REM stages never sabotage GREEN_PUSH when direct signals are strong`() {
        val base = LocalDate.of(2026, 11, 20)
        val prior = (0..3).map { i ->
            DailyVitalsEntity(
                date = base.plusDays(i.toLong()),
                sleepMinutes = 460,
                restingHr = 54,
                respiratoryRateAvg = 15.0
            )
        }
        val today = DailyVitalsEntity(
            date = base.plusDays(4),
            sleepMinutes = 465,
            restingHr = 53,
            respiratoryRateAvg = 15.0,
            spo2Avg = 98.0,
            spo2MinNight = 95.0,
            spo2Odi3 = 0.2,
            sleepHrNadirPct = 0.34, // early hammock recovery curve
            sleepHrMinNight = 49.0,
            sleepDebt3dMinutes = 0,
            // Noisy low estimated stage shares (20% Deep+REM) must NOT flip a recovered day!
            sleepDeepMinutes = 40,
            sleepRemMinutes = 50,
            sleepLightMinutes = 375,
            sleepEfficiencyPct = 94.0
        )
        val snap = ReadinessEngine.computeReadiness(prior + today, today = base.plusDays(4))
        assertEquals(GymReadinessDecision.GREEN_PUSH, snap.gymDecision)
        assertTrue("Expected score >= 85 despite low estimated stages, got ${snap.score0To100}", snap.score0To100!! >= 85)
        assertTrue(snap.signals.any { it.id == "hr_nadir_early" && !it.isWarning })
    }

    @Test
    fun `computeUnifiedReadiness matches computeReadiness and distinguishes calm median from latest HR sample`() {
        val day = LocalDate.of(2026, 12, 1)
        val now = Instant.parse("2026-12-01T15:00:00Z")
        val vitals = listOf(
            DailyVitalsEntity(date = day.minusDays(2), sleepMinutes = 420, restingHr = 56),
            DailyVitalsEntity(date = day.minusDays(1), sleepMinutes = 410, restingHr = 57),
            DailyVitalsEntity(date = day, sleepMinutes = 400, restingHr = 58, sleepHrNadirPct = 0.62)
        )
        val samples = listOf(
            LiveDaytimeHrSample(now.minusSeconds(3600), 82),
            LiveDaytimeHrSample(now.minusSeconds(1800), 79),
            LiveDaytimeHrSample(now.minusSeconds(300), 74)
        )
        val dailyAvg = mapOf(
            day.minusDays(3) to 75,
            day.minusDays(2) to 76,
            day.minusDays(1) to 77
        )

        val unified = ReadinessEngine.computeUnifiedReadiness(
            vitalsAsc = vitals,
            healthEvents = emptyList(),
            completedWorkouts = emptyList(),
            todayHrSamples = samples,
            dailyHrAvgByDate = dailyAvg,
            hcWorkoutWindowsToday = emptyList(),
            today = day,
            now = now
        )
        val direct = ReadinessEngine.computeReadiness(
            vitalsAsc = vitals,
            hasActiveIllness = false,
            liveHr = LiveDaytimeHrContext(
                todaySamples = samples,
                historicalDailyAvgBpms = listOf(75, 76, 77),
                workoutWindowsToday = emptyList(),
                now = now
            ),
            today = day
        )

        assertEquals(direct.score0To100, unified.score0To100)
        val hrSig = unified.signals.first { it.id == "live_hr_normal" }
        assertTrue(hrSig.titleUk.contains("фон"))
        assertTrue(hrSig.titleUk.contains("79"))
        assertTrue(hrSig.detailUk.contains("74"))
        assertTrue(hrSig.titleEn.contains("background"))
    }
}
