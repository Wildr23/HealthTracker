package com.gymtracker.app.domain.sleep

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SleepBiometricsSanitizerTest {

    private val baseStart = 1_764_540_000_000L // arbitrary fixed UTC epoch ms
    private val minuteMs = 60_000L

    @Test
    fun `normalizes OHealth x10 respiratory rate and leaves normal rates untouched`() {
        val scaled = SleepBiometricsSanitizer.normalizeRrSample(175.0)
        assertNotNull(scaled)
        assertEquals(17.5, scaled!!.first, 0.001)
        assertTrue(scaled.second)

        val normal = SleepBiometricsSanitizer.normalizeRrSample(16.4)
        assertNotNull(normal)
        assertEquals(16.4, normal!!.first, 0.001)
        assertFalse(normal.second)

        assertNull(SleepBiometricsSanitizer.normalizeRrSample(4.5))
        assertNull(SleepBiometricsSanitizer.normalizeRrSample(42.0))
        assertNull(SleepBiometricsSanitizer.normalizeRrSample(Double.NaN))
    }

    @Test
    fun `isRrTimeSeriesUsable requires at least 6 in-sleep samples with median interval at most 15 min`() {
        val sparseRaw = OvernightSleepRawData(
            wakeDateIso = "2026-12-01",
            sleepStartEpochMs = baseStart,
            sleepEndEpochMs = baseStart + 120 * minuteMs,
            originPackage = "com.heytap.health.international",
            fragmentCount = 0,
            interSessionAwakeGaps = emptyList(),
            nativeStages = emptyList(),
            hrSamples = (0..60).map { TimestampedValue(baseStart + it * 2 * minuteMs, 58.0) },
            rrSamples = listOf(TimestampedValue(baseStart + 30 * minuteMs, 15.0)),
            spo2Samples = emptyList()
        )
        val sparseSanitized = SleepBiometricsSanitizer.sanitize(sparseRaw)
        assertFalse(sparseSanitized.isRrTimeSeriesUsable)

        val denseRr = (0..12).map { TimestampedValue(baseStart + it * 10 * minuteMs, 150.0 + it) } // x10 scaled across 0..120m
        val denseRaw = sparseRaw.copy(rrSamples = denseRr)
        val denseSanitized = SleepBiometricsSanitizer.sanitize(denseRaw)
        assertTrue(denseSanitized.wasRrScaledDown)
        assertTrue(denseSanitized.isRrTimeSeriesUsable)
        assertEquals(13, denseSanitized.rrInSleepCount)
        assertTrue(denseSanitized.epochs.all { it.rrRpm != null && it.rrRpm!! in 14.5..16.5 })
    }

    @Test
    fun `detects SpO2 measurement gaps only when series is dense enough and filters outliers`() {
        // Dense 5-min SpO2 samples with a 20-min wrist-movement gap in the middle
        val spo2 = (0..20).mapNotNull { idx ->
            if (idx in 9..12) null // 25-min gap (> 1.8 * 5 min = 9 min)
            else TimestampedValue(baseStart + idx * 5 * minuteMs, 97.0)
        } + listOf(
            TimestampedValue(baseStart + 2 * minuteMs, 40.0),  // outlier < 70 filtered
            TimestampedValue(baseStart + 3 * minuteMs, 103.0)  // outlier > 100 filtered
        )
        val hr = (0..50).map { TimestampedValue(baseStart + it * 2 * minuteMs, 60.0) } +
            listOf(
                TimestampedValue(baseStart + 5 * minuteMs, 25.0),  // outlier < 30 filtered
                TimestampedValue(baseStart + 7 * minuteMs, 240.0)  // outlier > 220 filtered
            )

        val raw = OvernightSleepRawData(
            wakeDateIso = "2026-12-01",
            sleepStartEpochMs = baseStart,
            sleepEndEpochMs = baseStart + 100 * minuteMs,
            originPackage = "com.heytap.health.international",
            fragmentCount = 0,
            interSessionAwakeGaps = emptyList(),
            nativeStages = emptyList(),
            hrSamples = hr,
            rrSamples = emptyList(),
            spo2Samples = spo2
        )
        val sanitized = SleepBiometricsSanitizer.sanitize(raw)
        assertTrue(sanitized.isSpo2GapProxyUsable)
        assertTrue(sanitized.validHrSamples.all { it.value in 30.0..220.0 })
        assertTrue(sanitized.validSpo2Samples.all { it.value in 70.0..100.0 })
        // Middle epochs around minute 50..58 should have hasSpo2Gap == true
        assertTrue(sanitized.epochs.any { it.hasSpo2Gap })
        assertFalse(sanitized.epochs.first().hasSpo2Gap)
    }

    @Test
    fun `interpolates short HR gaps up to 6 min and marks longer gaps missing`() {
        // Gap 1: 4 min (epoch 2 missing between epoch 1 and 3) -> interpolated
        // Gap 2: 16 min (epochs 10..17 missing) -> hrMissing = true
        val hr = (0..25).mapNotNull { ep ->
            if (ep == 2 || ep in 10..17) null
            else TimestampedValue(baseStart + ep * 2 * minuteMs + 30_000L, 60.0 + ep * 0.5)
        }
        val raw = OvernightSleepRawData(
            wakeDateIso = "2026-12-01",
            sleepStartEpochMs = baseStart,
            sleepEndEpochMs = baseStart + 52 * minuteMs,
            originPackage = "com.heytap.health.international",
            fragmentCount = 0,
            interSessionAwakeGaps = emptyList(),
            nativeStages = emptyList(),
            hrSamples = hr,
            rrSamples = emptyList(),
            spo2Samples = emptyList()
        )
        val sanitized = SleepBiometricsSanitizer.sanitize(raw)
        assertFalse(sanitized.epochs[2].hrMissing)
        assertNotNull(sanitized.epochs[2].hrBpm)
        assertTrue(sanitized.epochs[13].hrMissing)
        assertNull(sanitized.epochs[13].hrBpm)
    }
}
