package com.gymtracker.app.domain

import com.gymtracker.app.data.prefs.NutritionGoalMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class AdaptiveEnergyEngineTest {

    private val refDate = LocalDate.of(2026, 12, 4)

    private fun buildWeights(
        prior7dKg: Double,
        recent7dKg: Double,
        samplesPerWeek: Int = 5
    ): List<DailyWeightPoint> {
        val list = mutableListOf<DailyWeightPoint>()
        for (i in 0 until samplesPerWeek) {
            list += DailyWeightPoint(refDate.minusDays(13L - i), prior7dKg)
            list += DailyWeightPoint(refDate.minusDays(6L - i), recent7dKg)
        }
        return list
    }

    private fun buildCalories(
        dailyKcal: Double,
        validDays: Int = 14
    ): List<DailyCaloriePoint> {
        return (0 until validDays).map { i ->
            DailyCaloriePoint(refDate.minusDays(i.toLong()), dailyKcal)
        }
    }

    @Test
    fun `cut on track returns HIGH confidence, accurate empirical TDEE, and zero delta`() {
        // Eating 2100 kcal/day and losing exactly 0.5 kg/week -> empirical TDEE = 2100 - (-0.5 * 1100) = 2650 kcal
        val result = AdaptiveEnergyEngine.evaluate(
            weights = buildWeights(prior7dKg = 95.0, recent7dKg = 94.5, samplesPerWeek = 5),
            dailyCalories = buildCalories(2100.0, validDays = 14),
            goalMode = NutritionGoalMode.CUT,
            currentTargetKcal = 2100,
            targetWeeklyWeightDeltaKg = -0.5,
            referenceDate = refDate
        )

        assertEquals(AdaptiveEnergyStatus.ON_TRACK, result.status)
        assertEquals(AdaptiveConfidence.HIGH, result.confidence)
        assertEquals(2650, result.estimatedTdeeKcal)
        assertEquals(-0.5, result.actualWeeklyWeightDeltaKg!!, 0.01)
        assertEquals(2100, result.recommendedKcal)
        assertEquals(0, result.calorieDeltaKcal)
        assertFalse(result.lbmRiskFlag)
        assertFalse(result.plateauFlag)
    }

    @Test
    fun `cut plateau flags plateau and recommends lowering calories`() {
        // Trying to cut -0.5 kg/wk at 2200 kcal, but weight is completely flat (95.0 -> 95.0)
        // Empirical TDEE = 2200 kcal; ideal cut kcal = 2200 - 550 = 1650 -> clamped step -300 -> 1900 kcal
        val result = AdaptiveEnergyEngine.evaluate(
            weights = buildWeights(prior7dKg = 95.0, recent7dKg = 95.0, samplesPerWeek = 4),
            dailyCalories = buildCalories(2200.0, validDays = 12),
            goalMode = NutritionGoalMode.CUT,
            currentTargetKcal = 2200,
            targetWeeklyWeightDeltaKg = -0.5,
            referenceDate = refDate
        )

        assertEquals(AdaptiveEnergyStatus.PLATEAU, result.status)
        assertEquals(AdaptiveConfidence.HIGH, result.confidence)
        assertTrue(result.plateauFlag)
        assertFalse(result.lbmRiskFlag)
        assertEquals(2200, result.estimatedTdeeKcal)
        assertTrue(result.recommendedKcal < result.currentTargetKcal)
        assertEquals(-300, result.calorieDeltaKcal)
        assertEquals(1900, result.recommendedKcal)
    }

    @Test
    fun `rapid weight loss triggers LBM risk warning and recommends increasing calories`() {
        // 90kg athlete losing 1.4 kg/wk (> 1.0% BW/wk = 0.9 kg/wk) on 1800 kcal/day
        // Empirical TDEE = 1800 - (-1.4 * 1100) = 3340 kcal -> recommends raising calories (+300 clamped -> 2100)
        val result = AdaptiveEnergyEngine.evaluate(
            weights = buildWeights(prior7dKg = 91.4, recent7dKg = 90.0, samplesPerWeek = 3),
            dailyCalories = buildCalories(1800.0, validDays = 9),
            goalMode = NutritionGoalMode.CUT,
            currentTargetKcal = 1800,
            targetWeeklyWeightDeltaKg = -0.5,
            referenceDate = refDate
        )

        assertEquals(AdaptiveEnergyStatus.RAPID_LOSS_LBM_RISK, result.status)
        assertEquals(AdaptiveConfidence.MEDIUM, result.confidence)
        assertTrue(result.lbmRiskFlag)
        assertFalse(result.plateauFlag)
        assertNotNull(result.estimatedTdeeKcal)
        assertEquals(3340, result.estimatedTdeeKcal)
        assertTrue(result.recommendedKcal > result.currentTargetKcal)
        assertEquals(300, result.calorieDeltaKcal)
        assertEquals(2100, result.recommendedKcal)
    }

    @Test
    fun `insufficient valid days after filtering sanity floor returns INSUFFICIENT_DATA`() {
        // 5 valid days (2000 kcal) + 5 incomplete days (350 kcal < 800 floor) -> only 5 valid days (< 7 required)
        val calories = (0 until 5).map { i ->
            DailyCaloriePoint(refDate.minusDays(i.toLong()), 2000.0)
        } + (5 until 10).map { i ->
            DailyCaloriePoint(refDate.minusDays(i.toLong()), 350.0)
        }

        val result = AdaptiveEnergyEngine.evaluate(
            weights = buildWeights(prior7dKg = 95.0, recent7dKg = 94.6, samplesPerWeek = 4),
            dailyCalories = calories,
            goalMode = NutritionGoalMode.CUT,
            currentTargetKcal = 2100,
            targetWeeklyWeightDeltaKg = -0.5,
            referenceDate = refDate
        )

        assertEquals(AdaptiveEnergyStatus.INSUFFICIENT_DATA, result.status)
        assertEquals(AdaptiveConfidence.INSUFFICIENT_DATA, result.confidence)
        assertEquals(5, result.validCalorieDays)
        assertNull(result.estimatedTdeeKcal)
        assertEquals(2100, result.recommendedKcal)
        assertEquals(0, result.calorieDeltaKcal)
    }

    @Test
    fun `6 plus 1 weigh-ins with 13 valid food days unlocks preliminary MEDIUM confidence TDEE via 14d OLS`() {
        // Week 1 (days -13..-7): only 1 weigh-in at day -13 (95.0 kg)
        // Week 2 (days -6..0): 6 weigh-ins linearly decreasing to 94.5 kg (~ -0.27 kg/wk)
        val weights = listOf(DailyWeightPoint(refDate.minusDays(13), 95.0)) +
            (0..5).map { idx ->
                val day = refDate.minusDays(5L - idx)
                DailyWeightPoint(day, 94.75 - idx * 0.05)
            }
        val result = AdaptiveEnergyEngine.evaluate(
            weights = weights,
            dailyCalories = buildCalories(2100.0, validDays = 13),
            goalMode = NutritionGoalMode.CUT,
            currentTargetKcal = 2100,
            targetWeeklyWeightDeltaKg = -0.5,
            referenceDate = refDate
        )

        assertTrue(result.status != AdaptiveEnergyStatus.INSUFFICIENT_DATA)
        assertEquals(AdaptiveConfidence.MEDIUM, result.confidence)
        assertTrue(result.usedPreliminaryTrend)
        assertEquals(14, result.weightLookbackDays)
        assertEquals(1, result.priorWeightSamples)
        assertEquals(6, result.recentWeightSamples)
        assertNotNull(result.estimatedTdeeKcal)
        assertNotNull(result.actualWeeklyWeightDeltaKg)
    }

    @Test
    fun `6 plus 0 weigh-ins spanning 6 days unlocks preliminary TDEE via 14d OLS`() {
        val offsets = listOf(13L, 12L, 11L, 10L, 9L, 7L)
        val weights = offsets.mapIndexed { idx, daysAgo ->
            DailyWeightPoint(refDate.minusDays(daysAgo), 95.0 - idx * 0.07)
        }
        val result = AdaptiveEnergyEngine.evaluate(
            weights = weights,
            dailyCalories = buildCalories(2100.0, validDays = 10),
            goalMode = NutritionGoalMode.CUT,
            currentTargetKcal = 2100,
            targetWeeklyWeightDeltaKg = -0.5,
            referenceDate = refDate
        )

        assertTrue(result.status != AdaptiveEnergyStatus.INSUFFICIENT_DATA)
        assertEquals(AdaptiveConfidence.MEDIUM, result.confidence)
        assertTrue(result.usedPreliminaryTrend)
        assertEquals(14, result.weightLookbackDays)
        assertNotNull(result.estimatedTdeeKcal)
    }

    @Test
    fun `week 1 gap extends lookback to 21 days for OLS slope`() {
        // Only 1 weigh-in in Week 1 (-13), 2 in Week 2 (-4, 0) => only 3 in 14d (<4),
        // plus 3 weigh-ins in days -20..-15 => 6 total in 21d
        val weights = listOf(
            DailyWeightPoint(refDate.minusDays(20), 96.0),
            DailyWeightPoint(refDate.minusDays(18), 95.85),
            DailyWeightPoint(refDate.minusDays(15), 95.65),
            DailyWeightPoint(refDate.minusDays(13), 95.5),
            DailyWeightPoint(refDate.minusDays(4), 94.85),
            DailyWeightPoint(refDate, 94.55)
        )
        val result = AdaptiveEnergyEngine.evaluate(
            weights = weights,
            dailyCalories = buildCalories(2100.0, validDays = 11),
            goalMode = NutritionGoalMode.CUT,
            currentTargetKcal = 2100,
            targetWeeklyWeightDeltaKg = -0.5,
            referenceDate = refDate
        )

        assertTrue(result.status != AdaptiveEnergyStatus.INSUFFICIENT_DATA)
        assertEquals(AdaptiveConfidence.MEDIUM, result.confidence)
        assertTrue(result.usedPreliminaryTrend)
        assertEquals(21, result.weightLookbackDays)
        assertNotNull(result.estimatedTdeeKcal)
        assertTrue((result.actualWeeklyWeightDeltaKg ?: 0.0) < -0.3)
    }

    @Test
    fun `fewer than 4 weigh-ins or span under 6 days still returns INSUFFICIENT_DATA`() {
        val threeWeights = listOf(
            DailyWeightPoint(refDate.minusDays(12), 95.0),
            DailyWeightPoint(refDate.minusDays(6), 94.8),
            DailyWeightPoint(refDate, 94.5)
        )
        val resThree = AdaptiveEnergyEngine.evaluate(
            weights = threeWeights,
            dailyCalories = buildCalories(2100.0, validDays = 12),
            goalMode = NutritionGoalMode.CUT,
            currentTargetKcal = 2100,
            targetWeeklyWeightDeltaKg = -0.5,
            referenceDate = refDate
        )
        assertEquals(AdaptiveEnergyStatus.INSUFFICIENT_DATA, resThree.status)
        assertNull(resThree.estimatedTdeeKcal)

        val shortSpan = (0..3).map { idx ->
            DailyWeightPoint(refDate.minusDays(idx.toLong()), 95.0 - idx * 0.1)
        }
        val resSpan = AdaptiveEnergyEngine.evaluate(
            weights = shortSpan,
            dailyCalories = buildCalories(2100.0, validDays = 12),
            goalMode = NutritionGoalMode.CUT,
            currentTargetKcal = 2100,
            targetWeeklyWeightDeltaKg = -0.5,
            referenceDate = refDate
        )
        assertEquals(AdaptiveEnergyStatus.INSUFFICIENT_DATA, resSpan.status)
        assertNull(resSpan.estimatedTdeeKcal)
    }
}
