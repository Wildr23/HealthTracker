package com.gymtracker.app.data.health

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId

class HealthConnectFallbackTest {

    @Test
    fun deriveRestingHrFromDailyAgg_prioritizesSleepAndFiltersOutliers() {
        assertEquals(
            54,
            HealthConnectDataSource.deriveRestingHrFromDailyAgg(
                sleepAvgBpm = 54L,
                sleepMinBpm = 48L,
                dailyMinBpm = 49L,
                dailyAvgBpm = 72L
            )
        )
        assertEquals(
            49,
            HealthConnectDataSource.deriveRestingHrFromDailyAgg(
                sleepAvgBpm = null,
                sleepMinBpm = 49L,
                dailyMinBpm = 52L,
                dailyAvgBpm = 70L
            )
        )
        assertEquals(
            56,
            HealthConnectDataSource.deriveRestingHrFromDailyAgg(
                sleepAvgBpm = 20L,
                sleepMinBpm = null,
                dailyMinBpm = 56L,
                dailyAvgBpm = 74L
            )
        )
        assertEquals(
            68,
            HealthConnectDataSource.deriveRestingHrFromDailyAgg(
                sleepAvgBpm = null,
                sleepMinBpm = null,
                dailyMinBpm = null,
                dailyAvgBpm = 68L
            )
        )
        assertNull(
            HealthConnectDataSource.deriveRestingHrFromDailyAgg(
                sleepAvgBpm = 10L,
                sleepMinBpm = 140L,
                dailyMinBpm = 150L,
                dailyAvgBpm = 135L
            )
        )
    }

    @Test
    fun computeRestingHrFallbackFromSamples_prefersNightAndComputes5thPercentile() {
        val zone = ZoneId.of("UTC")
        fun utc(hour: Int, minute: Int = 0): Instant =
            LocalDateTime.of(2026, 11, 27, hour, minute).atZone(zone).toInstant()

        // 20 night samples in [50..69], plus high daytime workout samples [140..165]
        val samples = (0 until 20).map { i -> utc(2, i) to (50 + i) } +
            (0 until 10).map { i -> utc(15, i) to (140 + i) } +
            listOf(utc(12, 0) to 20, utc(12, 5) to 260) // invalid outliers ignored

        // 5th percentile of 20 sorted night values [50..69]: idx = floor(19 * 0.05) = 0 -> 50
        val nightEst = HealthConnectDataSource.computeRestingHrFallbackFromSamples(
            samples = samples,
            nightWindows = emptyList(),
            zone = zone
        )
        assertEquals(50, nightEst)

        // When samples fall inside an explicit SleepSession window (even afternoon nap), prefer those
        val sleepStart = utc(13, 0)
        val sleepEnd = utc(14, 30)
        val sleepWindowSamples = (0 until 20).map { i -> utc(13, i) to (55 + i) } +
            (0 until 10).map { i -> utc(10, i) to (42 + i) }
        val sleepEst = HealthConnectDataSource.computeRestingHrFallbackFromSamples(
            samples = sleepWindowSamples,
            nightWindows = listOf(sleepStart to sleepEnd),
            zone = zone
        )
        assertEquals(55, sleepEst)

        // Falls back to daytime 5th percentile when fewer than 3 night/sleep samples exist
        val dayOnlySamples = (0 until 21).map { i -> utc(14, i) to (60 + i) }
        val dayEst = HealthConnectDataSource.computeRestingHrFallbackFromSamples(
            samples = dayOnlySamples,
            nightWindows = emptyList(),
            zone = zone
        )
        // idx = floor(20 * 0.05) = 1 -> 61
        assertEquals(61, dayEst)
    }

    @Test
    fun writeScaleReading_storesPayloadAndCountsAllPresentCompositionMetrics() = runBlocking {
        val fake = FakeHealthDataSource()
        val payload = HcScaleWritePayload(
            dateIso = "2026-11-27",
            capturedAtEpochSec = 1764250000L,
            weightKg = 104.2,
            fatPercent = 18.5,
            leanBodyMassKg = 84.9,
            boneMassKg = 3.6,
            waterPercent = 58.2,
            bmrKcal = 1980,
            deviceName = "MIBFS"
        )
        val count = fake.writeScaleReading(payload)
        assertEquals(6, count)
        assertEquals(1, fake.writtenScalePayloads.size)
        assertEquals(104.2, fake.writtenScalePayloads.single().weightKg, 0.001)

        val weightOnly = fake.writeScaleReading(
            HcScaleWritePayload(
                dateIso = "2026-11-26",
                capturedAtEpochSec = 1764160000L,
                weightKg = 104.5
            )
        )
        assertEquals(1, weightOnly)
    }
}
