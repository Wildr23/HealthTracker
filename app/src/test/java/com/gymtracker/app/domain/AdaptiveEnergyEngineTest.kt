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
}
