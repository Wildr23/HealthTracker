package com.gymtracker.app.domain.sleep

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.sin

class SleepStageEstimatorTest {

    private val startMs = 1_764_540_000_000L
    private val minMs = 60_000L

    @Test
    fun `detects DEEP REM and AWAKE regimes on synthetic 8h night without 2-min flickering`() {
        val totalMin = 480
        val hr = mutableListOf<TimestampedValue>()
        val rr = mutableListOf<TimestampedValue>()
        val spo2 = mutableListOf<TimestampedValue>()

        for (m in 0..totalMin step 2) {
            val ts = startMs + m * minMs
            val hrVal: Double
            val rrVal: Double
            when {
                // Initial awake settling (0..20m) & brief mid-night awakening (240..256m)
                m in 0..18 || m in 240..256 -> {
                    hrVal = 74.0 + (m % 4) * 2.5
                    rrVal = 17.5 + (m % 3) * 0.8
                }
                // Deep sleep block in first half (40..130m): low stable HR & low steady RR
                m in 40..130 -> {
                    hrVal = 49.0 + sin(m * 0.1) * 0.5
                    rrVal = 13.2 + sin(m * 0.08) * 0.15
                }
                // REM sleep block in second half (330..420m): moderate HR with high variability + high RR std
                m in 330..420 -> {
                    hrVal = 61.0 + (if ((m / 2) % 2 == 0) 4.5 else -4.0)
                    rrVal = 16.5 + (if ((m / 2) % 2 == 0) 1.8 else -1.6)
                }
                // Light sleep elsewhere
                else -> {
                    hrVal = 57.0 + sin(m * 0.2) * 1.4
                    rrVal = 15.0 + sin(m * 0.15) * 0.4
                }
            }
            hr += TimestampedValue(ts, hrVal)
            if (m % 8 == 0) rr += TimestampedValue(ts, rrVal)
            if (m % 4 == 0 && m !in 240..256) spo2 += TimestampedValue(ts, 97.5)
        }

        val raw = OvernightSleepRawData(
            wakeDateIso = "2026-12-01",
            sleepStartEpochMs = startMs,
            sleepEndEpochMs = startMs + totalMin * minMs,
            originPackage = "com.heytap.health.international",
            fragmentCount = 0,
            interSessionAwakeGaps = emptyList(),
            nativeStages = emptyList(),
            hrSamples = hr,
            rrSamples = rr,
            spo2Samples = spo2
        )
        val sanitized = SleepBiometricsSanitizer.sanitize(raw)
        val result = SleepStageEstimator.estimate(sanitized)

        assertEquals(SleepStagesSource.ESTIMATED_HR_RR, result.source)
        assertTrue(result.segments.isNotEmpty())
        val deepMin = result.segments.filter { it.stage == SleepStage.DEEP }.sumOf { it.durationMinutes }
        val remMin = result.segments.filter { it.stage == SleepStage.REM }.sumOf { it.durationMinutes }
        val awakeMin = result.segments.filter { it.stage == SleepStage.AWAKE }.sumOf { it.durationMinutes }
        assertTrue("Expected substantial DEEP minutes, got $deepMin", deepMin >= 40)
        assertTrue("Expected substantial REM minutes, got $remMin", remMin >= 30)
        assertTrue("Expected AWAKE minutes, got $awakeMin", awakeMin >= 10)

        // Verify no isolated 2-minute DEEP or REM glitches survived pruning
        val twoMinDeepOrRem = result.segments.any {
            (it.stage == SleepStage.DEEP || it.stage == SleepStage.REM) && it.durationMinutes <= 2
        }
        assertFalse("Unexpected 2-min DEEP/REM glitch", twoMinDeepOrRem)

        // Determinism check
        val secondRun = SleepStageEstimator.estimate(sanitized)
        assertEquals(result.segments, secondRun.segments)
    }

    @Test
    fun `handles missing RR SpO2 20-min HR gap and inter-session awake gaps without NaN or crashes`() {
        val totalMin = 240
        val hr = (0..totalMin step 2).mapNotNull { m ->
            if (m in 80..100) null // 20-min missing HR block
            else TimestampedValue(startMs + m * minMs, if (m < 60) 50.0 else 58.0)
        }
        val forcedGap = (startMs + 140 * minMs) to (startMs + 152 * minMs)
        val raw = OvernightSleepRawData(
            wakeDateIso = "2026-12-01",
            sleepStartEpochMs = startMs,
            sleepEndEpochMs = startMs + totalMin * minMs,
            originPackage = "com.heytap.health.international",
            fragmentCount = 1,
            interSessionAwakeGaps = listOf(forcedGap),
            nativeStages = emptyList(),
            hrSamples = hr,
            rrSamples = emptyList(),
            spo2Samples = emptyList()
        )
        val sanitized = SleepBiometricsSanitizer.sanitize(raw)
        val result = SleepStageEstimator.estimate(sanitized)

        assertEquals(SleepStagesSource.ESTIMATED_HR_ONLY, result.source)
        assertTrue(result.segments.isNotEmpty())
        assertEquals(totalMin, result.segments.sumOf { it.durationMinutes })
        val gapAwakeOverlap = result.segments.any {
            it.stage == SleepStage.AWAKE && it.startEpochMs <= forcedGap.second && it.endEpochMs >= forcedGap.first
        }
        assertTrue("Inter-session gap should map to AWAKE", gapAwakeOverlap)
    }

    @Test
    fun `downward-sloping HR night detects early DEEP without morning inversion and catches late AWAKE spike`() {
        // Reproduces Dec 1 downward-sloping night: elevated evening HR (~72 bpm) steadily cooling
        // toward ~52 bpm by early morning, with an early Deep trough, second-half REM cycle,
        // and a sharp transient late-night awakening spike.
        val totalMin = 480
        val hr = mutableListOf<TimestampedValue>()
        val rr = mutableListOf<TimestampedValue>()
        val spo2 = mutableListOf<TimestampedValue>()

        for (m in 0..totalMin step 2) {
            val ts = startMs + m * minMs
            val tNorm = m.toDouble() / totalMin.toDouble()
            val slopeHr = 72.0 - 20.0 * tNorm // 72 bpm at sleepStart -> 52 bpm at wake
            val hrVal: Double
            val rrVal: Double
            when {
                // Early DEEP block (36..114m): drops -5.5 bpm below local slope with very low std
                m in 36..114 -> {
                    hrVal = slopeHr - 5.5 + sin(m * 0.09) * 0.35
                    rrVal = 13.8 + sin(m * 0.08) * 0.15
                }
                // Second-half REM cycle (290..370m): oscillates around the lower slope with high std
                m in 290..370 -> {
                    hrVal = slopeHr + (if ((m / 2) % 2 == 0) 4.2 else -3.8)
                    rrVal = 16.2 + (if ((m / 2) % 2 == 0) 1.7 else -1.5)
                }
                // Transient sharp AWAKE spike (392..406m): +14 bpm above local 30-min baseline
                m in 392..406 -> {
                    hrVal = slopeHr + 14.5 + (m % 4) * 1.2
                    rrVal = 18.0
                }
                // Light sleep elsewhere (including final morning 410..480m where raw HR ~52 is lowest of night!)
                else -> {
                    hrVal = slopeHr + sin(m * 0.22) * 1.4
                    rrVal = 15.0 + sin(m * 0.14) * 0.4
                }
            }
            hr += TimestampedValue(ts, hrVal)
            if (m % 8 == 0) rr += TimestampedValue(ts, rrVal)
            if (m % 4 == 0 && m !in 392..406) spo2 += TimestampedValue(ts, 97.5)
        }

        val raw = OvernightSleepRawData(
            wakeDateIso = "2026-12-01",
            sleepStartEpochMs = startMs,
            sleepEndEpochMs = startMs + totalMin * minMs,
            originPackage = "com.heytap.health.international",
            fragmentCount = 0,
            interSessionAwakeGaps = emptyList(),
            nativeStages = emptyList(),
            hrSamples = hr,
            rrSamples = rr,
            spo2Samples = spo2
        )
        val sanitized = SleepBiometricsSanitizer.sanitize(raw)
        val result = SleepStageEstimator.estimate(sanitized)

        val midNightMs = startMs + 240 * minMs
        val lateMorningMs = startMs + 410 * minMs
        val spikeStartMs = startMs + 392 * minMs
        val spikeEndMs = startMs + 406 * minMs

        val earlyDeepMin = result.segments
            .filter { it.stage == SleepStage.DEEP }
            .sumOf { seg ->
                val os = maxOf(seg.startEpochMs, startMs)
                val oe = minOf(seg.endEpochMs, midNightMs)
                if (oe > os) ((oe - os) / minMs).toInt() else 0
            }
        val lateMorningDeepMin = result.segments
            .filter { it.stage == SleepStage.DEEP }
            .sumOf { seg ->
                val os = maxOf(seg.startEpochMs, lateMorningMs)
                val oe = minOf(seg.endEpochMs, startMs + totalMin * minMs)
                if (oe > os) ((oe - os) / minMs).toInt() else 0
            }
        val lateSpikeDetected = result.segments.any { seg ->
            seg.stage == SleepStage.AWAKE && seg.startEpochMs <= spikeEndMs && seg.endEpochMs >= spikeStartMs
        }
        val remMin = result.segments.filter { it.stage == SleepStage.REM }.sumOf { it.durationMinutes }

        assertTrue("Expected early DEEP sleep on downward-sloping night, got $earlyDeepMin min", earlyDeepMin >= 30)
        assertTrue("Late morning raw-low HR must not invert into DEEP, got $lateMorningDeepMin min", lateMorningDeepMin <= 10)
        assertTrue("Expected transient late AWAKE spike (392..406m) to be detected", lateSpikeDetected)
        assertTrue("Expected REM sleep in second half, got $remMin min", remMin >= 25)

        // HR-only fallback must also succeed cleanly without inverting DEEP
        val hrOnlySanitized = SleepBiometricsSanitizer.sanitize(raw.copy(rrSamples = emptyList(), spo2Samples = emptyList()))
        val hrOnlyRes = SleepStageEstimator.estimate(hrOnlySanitized)
        assertEquals(SleepStagesSource.ESTIMATED_HR_ONLY, hrOnlyRes.source)
        assertEquals(totalMin, hrOnlyRes.segments.sumOf { it.durationMinutes })
    }
}
