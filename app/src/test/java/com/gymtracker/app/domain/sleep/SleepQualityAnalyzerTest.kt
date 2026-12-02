package com.gymtracker.app.domain.sleep

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SleepQualityAnalyzerTest {

    private val startMs = 1_764_540_000_000L
    private val minMs = 60_000L

    @Test
    fun `computes ODI-3 ODI-4 with 3-min clustering REM stage mapping and efficiency`() {
        val segments = listOf(
            SleepStageSegment(SleepStage.AWAKE, startMs, startMs + 20 * minMs),
            SleepStageSegment(SleepStage.LIGHT, startMs + 20 * minMs, startMs + 140 * minMs),
            SleepStageSegment(SleepStage.DEEP, startMs + 140 * minMs, startMs + 220 * minMs),
            SleepStageSegment(SleepStage.REM, startMs + 220 * minMs, startMs + 300 * minMs)
        )
        // Baseline ~98%, Event 1 in LIGHT (2 adjacent drops 2 min apart -> 1 clustered event, 94.0% drop=4.0% -> ODI-3 & ODI-4? Wait: use 97.5 baseline or 94.0 with 97.2 baseline -> let's use 97.5 baseline so 94.0 is drop=3.5% ODI-3 only, and 93.0 is drop=4.5% ODI-3 + ODI-4)
        val spo2 = (0..300 step 5).map { m ->
            val pct = when (m) {
                60 -> 94.0
                250 -> 93.0
                else -> 97.5
            }
            TimestampedValue(startMs + m * minMs, pct)
        } + listOf(
            TimestampedValue(startMs + 62 * minMs, 94.0), // <= 3 min from 60 -> same event!
            TimestampedValue(startMs + 252 * minMs, 92.5) // <= 3 min from 250 -> same REM event!
        )

        val raw = OvernightSleepRawData(
            wakeDateIso = "2026-12-01",
            sleepStartEpochMs = startMs,
            sleepEndEpochMs = startMs + 300 * minMs,
            originPackage = "com.heytap.health.international",
            fragmentCount = 0,
            interSessionAwakeGaps = emptyList(),
            nativeStages = emptyList(),
            hrSamples = listOf(
                TimestampedValue(startMs + 30 * minMs, 56.0),
                TimestampedValue(startMs + 160 * minMs, 48.0)
            ),
            rrSamples = listOf(
                TimestampedValue(startMs + 30 * minMs, 15.0),
                TimestampedValue(startMs + 160 * minMs, 14.0)
            ),
            spo2Samples = spo2
        )
        val sanitized = SleepBiometricsSanitizer.sanitize(raw)
        val report = SleepQualityAnalyzer.analyze(
            raw = raw,
            sanitized = sanitized,
            segments = segments,
            source = SleepStagesSource.ESTIMATED_HR_RR,
            historicalBedtimesMinOfDay = listOf(23 * 60 + 30, 23 * 60 + 40, 0 * 60 + 10),
            historicalWakeTimesMinOfDay = listOf(7 * 60 + 0, 7 * 60 + 10, 7 * 60 + 20),
            currentBedtimeMinOfDay = 0 * 60 + 10, // 30 min later than 23:40 median across midnight
            currentWakeTimeMinOfDay = 7 * 60 + 30
        )

        assertEquals(300, report.timeInBedMin)
        assertEquals(280, report.actualSleepMin)
        assertEquals(280.0 * 100.0 / 300.0, report.sleepEfficiencyPct, 0.01)
        assertEquals(2, report.desatEvents.size)
        assertEquals(1, report.desatRemCount)
        assertTrue(report.odi3!! > 0.4)
        assertTrue(report.odi4!! < report.odi3!!) // 1 ODI-4 event vs 2 ODI-3 events
        assertEquals(92.5, report.spo2Min!!, 0.01)
        assertEquals(48, report.minNightHr)
        assertEquals(30, report.bedtimeDeviationMin)
        assertEquals(20, report.wakeTimeDeviationMin)
    }

    @Test
    fun `empty SpO2 falls back cleanly without crashes`() {
        val segments = listOf(SleepStageSegment(SleepStage.LIGHT, startMs, startMs + 120 * minMs))
        val raw = OvernightSleepRawData(
            wakeDateIso = "2026-12-01",
            sleepStartEpochMs = startMs,
            sleepEndEpochMs = startMs + 120 * minMs,
            originPackage = "com.heytap.health.international",
            fragmentCount = 0,
            interSessionAwakeGaps = emptyList(),
            nativeStages = emptyList(),
            hrSamples = emptyList(),
            rrSamples = emptyList(),
            spo2Samples = emptyList()
        )
        val sanitized = SleepBiometricsSanitizer.sanitize(raw)
        val report = SleepQualityAnalyzer.analyze(raw, sanitized, segments, SleepStagesSource.ESTIMATED_HR_ONLY)

        assertNull(report.spo2Median)
        assertNull(report.spo2Min)
        assertNull(report.odi3)
        assertNull(report.odi4)
        assertEquals(0, report.desatRemCount)
        assertTrue(report.desatEvents.isEmpty())
    }

    @Test
    fun `ignores healthy 98 to 95 wrist-PPG jitter while counting real drops at or below 94 percent`() {
        val segments = listOf(SleepStageSegment(SleepStage.LIGHT, startMs, startMs + 360 * minMs))
        val spo2JitterOnly = (0..360 step 5).map { m ->
            val pct = when (m) {
                60, 140, 220 -> 95.0 // 3% drop from 98% but still > 94% -> PPG jitter, MUST ignore
                280 -> 94.5 // 3.5% drop from 98% but still > 94% -> MUST ignore
                else -> 98.0
            }
            TimestampedValue(startMs + m * minMs, pct)
        }
        val rawJitter = OvernightSleepRawData(
            wakeDateIso = "2026-12-01",
            sleepStartEpochMs = startMs,
            sleepEndEpochMs = startMs + 360 * minMs,
            originPackage = "com.heytap.health.international",
            fragmentCount = 0,
            interSessionAwakeGaps = emptyList(),
            nativeStages = emptyList(),
            hrSamples = emptyList(),
            rrSamples = emptyList(),
            spo2Samples = spo2JitterOnly
        )
        val jitterReport = SleepQualityAnalyzer.analyze(
            raw = rawJitter,
            sanitized = SleepBiometricsSanitizer.sanitize(rawJitter),
            segments = segments,
            source = SleepStagesSource.NONE
        )
        assertEquals(0, jitterReport.desatEvents.size)
        assertEquals(0.0, jitterReport.odi3!!, 0.001)

        // Add one real desaturation to 93.5% at m=312 (distinct timestamp from step-5 baseline samples, drop 4.5% AND <= 94%)
        val rawWithRealDrop = rawJitter.copy(
            spo2Samples = spo2JitterOnly + TimestampedValue(startMs + 312 * minMs, 93.5)
        )
        val realReport = SleepQualityAnalyzer.analyze(
            raw = rawWithRealDrop,
            sanitized = SleepBiometricsSanitizer.sanitize(rawWithRealDrop),
            segments = segments,
            source = SleepStagesSource.NONE
        )
        assertEquals(1, realReport.desatEvents.size)
        assertTrue(realReport.odi3!! > 0.1)
    }

    @Test
    fun `computes smoothed nocturnal HR nadir curve for early hammock vs late slope and rolling 3d sleep debt`() {
        val totalMin = 480
        val segments = listOf(SleepStageSegment(SleepStage.LIGHT, startMs, startMs + totalMin * minMs))

        // Early "hammock curve" nadir around m=150 (~31% of night) with a single-point outlier dip at m=450
        val hammockHr = (0..totalMin step 4).map { m ->
            val bpm = when {
                m == 450 -> 42.0 // single-point PPG dip outlier that 24-min smoothing must ignore
                m in 120..180 -> 48.0
                else -> 58.0
            }
            TimestampedValue(startMs + m * minMs, bpm)
        }
        val rawHammock = OvernightSleepRawData(
            wakeDateIso = "2026-12-01",
            sleepStartEpochMs = startMs,
            sleepEndEpochMs = startMs + totalMin * minMs,
            originPackage = "com.heytap.health.international",
            fragmentCount = 0,
            interSessionAwakeGaps = emptyList(),
            nativeStages = emptyList(),
            hrSamples = hammockHr,
            rrSamples = emptyList(),
            spo2Samples = emptyList()
        )
        val hammockReport = SleepQualityAnalyzer.analyze(
            raw = rawHammock,
            sanitized = SleepBiometricsSanitizer.sanitize(rawHammock),
            segments = segments,
            source = SleepStagesSource.ESTIMATED_HR_ONLY
        )
        assertTrue("Expected early hammock nadir <= 0.45, got ${hammockReport.sleepHrNadirPct}", hammockReport.sleepHrNadirPct!! <= 0.45)
        assertEquals(48.0, hammockReport.sleepHrMinNight!!, 1.0)

        // Late downward-sloping night: minimum HR occurs near wake (~90% of night)
        val lateHr = (0..totalMin step 4).map { m ->
            TimestampedValue(startMs + m * minMs, 72.0 - 20.0 * (m.toDouble() / totalMin.toDouble()))
        }
        val rawLate = rawHammock.copy(hrSamples = lateHr)
        val lateReport = SleepQualityAnalyzer.analyze(
            raw = rawLate,
            sanitized = SleepBiometricsSanitizer.sanitize(rawLate),
            segments = segments,
            source = SleepStagesSource.ESTIMATED_HR_ONLY
        )
        assertTrue("Expected late nadir >= 0.80, got ${lateReport.sleepHrNadirPct}", lateReport.sleepHrNadirPct!! >= 0.80)

        // Rolling 3-day sleep debt math vs 450m default target
        assertEquals(210, SleepQualityAnalyzer.computeRollingSleepDebt3dMinutes(listOf(360, 390, 390)))
        assertEquals(0, SleepQualityAnalyzer.computeRollingSleepDebt3dMinutes(listOf(480, 460, 450)))
        assertEquals(120, SleepQualityAnalyzer.computeRollingSleepDebt3dMinutes(listOf(330, 390, 510)))
        assertNull(SleepQualityAnalyzer.computeRollingSleepDebt3dMinutes(emptyList()))
    }
}
