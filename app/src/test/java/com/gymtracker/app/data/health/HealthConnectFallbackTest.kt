package com.gymtracker.app.data.health

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class HealthConnectFallbackTest {

    @Test
    fun deriveRestingHrFromDailyAgg_prioritizesSleepAndFiltersOutliers() {
        // Sleep average has highest priority
        assertEquals(
            54,
            HealthConnectDataSource.deriveRestingHrFromDailyAgg(
                sleepAvgBpm = 54L,
                sleepMinBpm = 48L,
                dailyMinBpm = 49L,
                dailyAvgBpm = 72L
            )
        )
        // Sleep min used if sleep avg is missing or out of bounds
        assertEquals(
            49,
            HealthConnectDataSource.deriveRestingHrFromDailyAgg(
                sleepAvgBpm = null,
                sleepMinBpm = 49L,
                dailyMinBpm = 52L,
                dailyAvgBpm = 70L
            )
        )
        // Daily min fallback when no sleep window is available
        assertEquals(
            56,
            HealthConnectDataSource.deriveRestingHrFromDailyAgg(
                sleepAvgBpm = 20L,
                sleepMinBpm = null,
                dailyMinBpm = 56L,
                dailyAvgBpm = 74L
            )
        )
        // Daily avg fallback only inside resting range 40..120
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

        // Weight-only reading (no impedance) writes only weight record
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
