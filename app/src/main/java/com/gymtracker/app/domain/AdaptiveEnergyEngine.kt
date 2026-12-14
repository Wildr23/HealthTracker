package com.gymtracker.app.domain

import com.gymtracker.app.data.prefs.NutritionGoalMode
import java.time.LocalDate
import kotlin.math.abs
import kotlin.math.roundToInt

data class DailyWeightPoint(
    val date: LocalDate,
    val weightKg: Double
)

data class DailyCaloriePoint(
    val date: LocalDate,
    val totalKcal: Double
)

enum class AdaptiveConfidence {
    INSUFFICIENT_DATA,
    MEDIUM,
    HIGH
}

enum class AdaptiveEnergyStatus {
    INSUFFICIENT_DATA,
    ON_TRACK,
    PLATEAU,
    RAPID_LOSS_LBM_RISK,
    LOSING_TOO_SLOW,
    GAINING_TOO_FAST,
    GAINING_TOO_SLOW
}

data class AdaptiveEnergyRecommendation(
    val status: AdaptiveEnergyStatus,
    val confidence: AdaptiveConfidence,
    val validCalorieDays: Int,
    val recentWeightSamples: Int,
    val priorWeightSamples: Int,
    val avgDailyKcal: Double?,
    val recent7dAvgWeightKg: Double?,
    val prior7dAvgWeightKg: Double?,
    val actualWeeklyWeightDeltaKg: Double?,
    val targetWeeklyWeightDeltaKg: Double,
    val estimatedTdeeKcal: Int?,
    val currentTargetKcal: Int,
    val recommendedKcal: Int,
    val calorieDeltaKcal: Int,
    val lbmRiskFlag: Boolean,
    val plateauFlag: Boolean
)

/**
 * Pure-Kotlin adaptive TDEE & calorie recommendation engine.
 *
 * Combines a 14-day smoothed body-weight trend (rolling recent 7d mean vs prior 7d mean)
 * with 14-day average daily energy intake (filtering incomplete logging days below [MIN_VALID_DAILY_KCAL])
 * to compute empirical TDEE:
 *
 *   estimatedTdeeKcal = avgDailyKcal - (weeklyWeightDeltaKg * 7700.0 / 7.0)
 */
object AdaptiveEnergyEngine {

    const val KCAL_PER_KG_BODY_MASS: Double = 7700.0
    const val MIN_VALID_DAILY_KCAL: Double = 800.0
    const val MAX_VALID_DAILY_KCAL: Double = 10_000.0
    const val MIN_VALID_CALORIE_DAYS: Int = 7
    const val HIGH_CONFIDENCE_CALORIE_DAYS: Int = 11
    const val MIN_WEIGHT_SAMPLES_PER_WEEK: Int = 2
    const val HIGH_CONFIDENCE_WEIGHT_SAMPLES_PER_WEEK: Int = 4
    const val RATE_TOLERANCE_KG_PER_WEEK: Double = 0.15
    const val CUT_PLATEAU_THRESHOLD_KG_PER_WEEK: Double = -0.10
    const val MAX_SINGLE_ADJUSTMENT_KCAL: Int = 300
    const val MIN_SAFE_RECOMMENDED_KCAL: Int = 1200
    const val MAX_SAFE_RECOMMENDED_KCAL: Int = 6000

    fun evaluate(
        weights: List<DailyWeightPoint>,
        dailyCalories: List<DailyCaloriePoint>,
        goalMode: NutritionGoalMode,
        currentTargetKcal: Int,
        targetWeeklyWeightDeltaKg: Double,
        referenceDate: LocalDate = LocalDate.now(),
        minValidDailyKcal: Double = MIN_VALID_DAILY_KCAL,
        excludeDate: LocalDate? = null
    ): AdaptiveEnergyRecommendation {
        val windowStart = referenceDate.minusDays(13)
        val recentStart = referenceDate.minusDays(6)
        val priorEnd = referenceDate.minusDays(7)

        // Deduplicate weights per day (average if multiple readings exist for the same date)
        val weightsByDate = weights
            .filter { pt ->
                !pt.date.isBefore(windowStart) &&
                    !pt.date.isAfter(referenceDate) &&
                    pt.weightKg.isFinite() &&
                    pt.weightKg in 25.0..300.0
            }
            .groupBy { it.date }
            .mapValues { (_, pts) -> pts.map { it.weightKg }.average() }

        val recentWeights = weightsByDate
            .filterKeys { d -> !d.isBefore(recentStart) && !d.isAfter(referenceDate) }
            .values
            .toList()
        val priorWeights = weightsByDate
            .filterKeys { d -> !d.isBefore(windowStart) && !d.isAfter(priorEnd) }
            .values
            .toList()

        // Filter valid calorie days within the 14-day window (excluding incomplete current day when specified)
        val validCalories = dailyCalories
            .filter { pt ->
                !pt.date.isBefore(windowStart) &&
                    !pt.date.isAfter(referenceDate) &&
                    (excludeDate == null || pt.date != excludeDate) &&
                    pt.totalKcal.isFinite()
            }
            .groupBy { it.date }
            .mapValues { (_, pts) -> pts.sumOf { it.totalKcal } }
            .values
            .filter { kcal -> kcal >= minValidDailyKcal && kcal <= MAX_VALID_DAILY_KCAL }

        val recentAvgW = recentWeights.takeIf { it.isNotEmpty() }?.average()
        val priorAvgW = priorWeights.takeIf { it.isNotEmpty() }?.average()
        val avgKcal = validCalories.takeIf { it.isNotEmpty() }?.average()

        val hasEnoughData = validCalories.size >= MIN_VALID_CALORIE_DAYS &&
            recentWeights.size >= MIN_WEIGHT_SAMPLES_PER_WEEK &&
            priorWeights.size >= MIN_WEIGHT_SAMPLES_PER_WEEK &&
            recentAvgW != null &&
            priorAvgW != null &&
            avgKcal != null

        if (!hasEnoughData) {
            return AdaptiveEnergyRecommendation(
                status = AdaptiveEnergyStatus.INSUFFICIENT_DATA,
                confidence = AdaptiveConfidence.INSUFFICIENT_DATA,
                validCalorieDays = validCalories.size,
                recentWeightSamples = recentWeights.size,
                priorWeightSamples = priorWeights.size,
                avgDailyKcal = avgKcal?.let(::round1),
                recent7dAvgWeightKg = recentAvgW?.let(::round2),
                prior7dAvgWeightKg = priorAvgW?.let(::round2),
                actualWeeklyWeightDeltaKg = if (recentAvgW != null && priorAvgW != null) {
                    round2(recentAvgW - priorAvgW)
                } else null,
                targetWeeklyWeightDeltaKg = targetWeeklyWeightDeltaKg,
                estimatedTdeeKcal = null,
                currentTargetKcal = currentTargetKcal,
                recommendedKcal = currentTargetKcal,
                calorieDeltaKcal = 0,
                lbmRiskFlag = false,
                plateauFlag = false
            )
        }

        val confidence = if (
            validCalories.size >= HIGH_CONFIDENCE_CALORIE_DAYS &&
            recentWeights.size >= HIGH_CONFIDENCE_WEIGHT_SAMPLES_PER_WEEK &&
            priorWeights.size >= HIGH_CONFIDENCE_WEIGHT_SAMPLES_PER_WEEK
        ) {
            AdaptiveConfidence.HIGH
        } else {
            AdaptiveConfidence.MEDIUM
        }

        val actualWeeklyDelta = recentAvgW!! - priorAvgW!!
        val estimatedTdeeRaw = avgKcal!! - (actualWeeklyDelta * KCAL_PER_KG_BODY_MASS / 7.0)
        val estimatedTdeeKcal = estimatedTdeeRaw.roundToInt().coerceIn(1000, 6500)

        // Effective target weekly rate (falls back to sensible defaults if targetWeeklyWeightDeltaKg is 0 on CUT/BULK)
        val effectiveTargetWeeklyDelta = when {
            abs(targetWeeklyWeightDeltaKg) > 0.01 -> targetWeeklyWeightDeltaKg
            goalMode == NutritionGoalMode.CUT -> -0.5
            goalMode == NutritionGoalMode.BULK -> 0.25
            else -> 0.0
        }

        // LBM loss risk threshold: > 1.0% body weight per week (clamped to [0.6, 1.25] kg/wk)
        val maxSafeWeeklyLossKg = (recentAvgW * 0.01).coerceIn(0.6, 1.25)
        val lbmRisk = actualWeeklyDelta < -maxSafeWeeklyLossKg

        val isCutGoal = goalMode == NutritionGoalMode.CUT || effectiveTargetWeeklyDelta <= -0.15
        val isBulkGoal = goalMode == NutritionGoalMode.BULK || effectiveTargetWeeklyDelta >= 0.15
        val plateau = (isCutGoal && actualWeeklyDelta > CUT_PLATEAU_THRESHOLD_KG_PER_WEEK) ||
            (isBulkGoal && actualWeeklyDelta < 0.05)

        val rateError = actualWeeklyDelta - effectiveTargetWeeklyDelta

        val status = when {
            lbmRisk -> AdaptiveEnergyStatus.RAPID_LOSS_LBM_RISK
            isCutGoal && plateau -> AdaptiveEnergyStatus.PLATEAU
            abs(rateError) <= RATE_TOLERANCE_KG_PER_WEEK -> AdaptiveEnergyStatus.ON_TRACK
            isCutGoal && rateError > RATE_TOLERANCE_KG_PER_WEEK -> AdaptiveEnergyStatus.LOSING_TOO_SLOW
            isCutGoal && rateError < -RATE_TOLERANCE_KG_PER_WEEK -> AdaptiveEnergyStatus.RAPID_LOSS_LBM_RISK
            rateError > RATE_TOLERANCE_KG_PER_WEEK -> AdaptiveEnergyStatus.GAINING_TOO_FAST
            else -> AdaptiveEnergyStatus.GAINING_TOO_SLOW
        }

        val idealKcal = estimatedTdeeRaw + (effectiveTargetWeeklyDelta * KCAL_PER_KG_BODY_MASS / 7.0)
        val recommendedKcal = if (status == AdaptiveEnergyStatus.ON_TRACK) {
            currentTargetKcal
        } else {
            val rawDelta = (idealKcal - currentTargetKcal).roundToInt()
            val clampedDelta = rawDelta.coerceIn(-MAX_SINGLE_ADJUSTMENT_KCAL, MAX_SINGLE_ADJUSTMENT_KCAL)
            val stepped = roundToNearest10(currentTargetKcal + clampedDelta)
            stepped.coerceIn(MIN_SAFE_RECOMMENDED_KCAL, MAX_SAFE_RECOMMENDED_KCAL)
        }

        return AdaptiveEnergyRecommendation(
            status = status,
            confidence = confidence,
            validCalorieDays = validCalories.size,
            recentWeightSamples = recentWeights.size,
            priorWeightSamples = priorWeights.size,
            avgDailyKcal = round1(avgKcal),
            recent7dAvgWeightKg = round2(recentAvgW),
            prior7dAvgWeightKg = round2(priorAvgW),
            actualWeeklyWeightDeltaKg = round2(actualWeeklyDelta),
            targetWeeklyWeightDeltaKg = round2(effectiveTargetWeeklyDelta),
            estimatedTdeeKcal = estimatedTdeeKcal,
            currentTargetKcal = currentTargetKcal,
            recommendedKcal = recommendedKcal,
            calorieDeltaKcal = recommendedKcal - currentTargetKcal,
            lbmRiskFlag = lbmRisk,
            plateauFlag = plateau
        )
    }

    private fun round1(v: Double): Double = (v * 10.0).roundToInt() / 10.0
    private fun round2(v: Double): Double = (v * 100.0).roundToInt() / 100.0
    private fun roundToNearest10(v: Int): Int = ((v + 5) / 10) * 10
}
