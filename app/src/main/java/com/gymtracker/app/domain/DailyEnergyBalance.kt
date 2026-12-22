package com.gymtracker.app.domain

import com.gymtracker.app.data.db.WorkoutFull
import com.gymtracker.app.data.db.WorkoutMetricsEntity
import com.gymtracker.app.data.prefs.UserPreferences
import com.gymtracker.app.data.scale.ScaleReadingSnapshot
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Daily energy balance snapshot combining full daily BMR, OHealth active calories,
 * anaerobic/EPOC gym delta (without double-counting watch workout calories), and food intake.
 */
data class DailyEnergyBalance(
    val date: LocalDate,
    val bmrKcal: Int,
    val watchActiveKcal: Int,
    val smartGymDeltaKcal: Int,
    val totalActiveKcal: Int,
    val estimatedTotalBurnKcal: Int,
    val intakeKcal: Int,
    val netBalanceKcal: Int,
    val hasWatchActiveData: Boolean
) {
    /** True when the day has enough logged intake to count in multi-day average balance stats. */
    val hasValidFoodLog: Boolean
        get() = intakeKcal >= AdaptiveEnergyEngine.MIN_VALID_DAILY_KCAL.toInt()
}

data class EnergyBalancePeriodSummary(
    val avgTotalBurnKcal: Int,
    val avgActiveKcal: Int,
    val avgNetBalanceKcal: Int?,
    val validFoodDaysCount: Int
)

object DailyEnergyBalanceCalculator {

    /**
     * Computes the non-watch anaerobic + EPOC gym calorie bonus for a single workout.
     *
     * Because [WorkoutMetricsEntity.kcalWatch] is already included inside OHealth's daily
     * active calorie sum, we add ONLY `max(0, kcalSmartTotal - kcalWatch)` so watch calories
     * are never double-counted. When no watch calories are linked (`kcalWatch == 0`), the full
     * `kcalSmartTotal` is returned.
     */
    fun smartGymDeltaForWorkout(metrics: WorkoutMetricsEntity?): Double {
        if (metrics == null) return 0.0
        val smart = metrics.kcalSmartTotal.takeIf { it.isFinite() && it > 0.0 } ?: return 0.0
        val watch = metrics.kcalWatch.takeIf { it.isFinite() && it > 0.0 } ?: 0.0
        return max(0.0, smart - watch)
    }

    /**
     * Aggregates [smartGymDeltaForWorkout] per logical date across completed, non-excluded workouts.
     */
    fun smartGymDeltaByDate(
        workouts: List<WorkoutFull>,
        zoneId: ZoneId = ZoneId.systemDefault()
    ): Map<LocalDate, Double> {
        val result = mutableMapOf<LocalDate, Double>()
        for (wf in workouts) {
            val w = wf.workout
            if (w.isInProgress || w.excludedFromStats || w.deletedAt != null) continue
            val delta = smartGymDeltaForWorkout(wf.metrics)
            if (delta <= 0.0) continue
            val logicalDate = StackDayClock.logicalDateFor(w.startedAt, zoneId)
            result[logicalDate] = (result[logicalDate] ?: 0.0) + delta
        }
        return result
    }

    /**
     * Standard Mifflin-St Jeor resting metabolic rate equation:
     * - Male:   `10 * weightKg + 6.25 * heightCm - 5 * ageYears + 5`
     * - Female: `10 * weightKg + 6.25 * heightCm - 5 * ageYears - 161`
     */
    fun estimateMifflinStJeorBmrKcal(
        weightKg: Double,
        heightCm: Int,
        ageYears: Int,
        isMale: Boolean
    ): Int {
        val safeW = weightKg.coerceIn(25.0, 250.0)
        val safeH = heightCm.coerceIn(100, 240)
        val safeAge = ageYears.coerceIn(10, 100)
        val sexOffset = if (isMale) 5.0 else -161.0
        return (10.0 * safeW + 6.25 * safeH - 5.0 * safeAge + sexOffset)
            .roundToInt()
            .coerceIn(800, 5000)
    }

    /**
     * Resolves full daily BMR from the latest scale snapshot, falling back to
     * sex-aware Mifflin-St Jeor using user profile preferences.
     */
    fun resolveDailyBmrKcal(
        latestScaleReading: ScaleReadingSnapshot?,
        prefs: UserPreferences,
        referenceDate: LocalDate = LocalDate.now()
    ): Int {
        latestScaleReading?.bmrKcal?.takeIf { it in 800..5000 }?.let { return it }
        val age = (referenceDate.year - prefs.birthYear).coerceIn(10, 100)
        return estimateMifflinStJeorBmrKcal(
            weightKg = latestScaleReading?.weightKg ?: prefs.defaultBodyWeightKg,
            heightCm = prefs.heightCm,
            ageYears = age,
            isMale = prefs.isMale
        )
    }

    /**
     * Resolves daily BMR for a specific historical [date], preferring the most recent scale
     * snapshot on or before [date], then the latest available snapshot, then profile formula.
     */
    fun resolveBmrKcalForDate(
        date: LocalDate,
        scaleReadingsByDate: Map<LocalDate, ScaleReadingSnapshot>,
        prefs: UserPreferences
    ): Int {
        val snapshot = scaleReadingsByDate.entries
            .filter { !it.key.isAfter(date) }
            .maxByOrNull { it.key }
            ?.value
            ?: scaleReadingsByDate.entries.maxByOrNull { it.key }?.value
        return resolveDailyBmrKcal(snapshot, prefs, date)
    }

    /**
     * Computes a single day's energy balance with consistent integer rounding so that
     * `bmrKcal + watchActiveKcal + smartGymDeltaKcal == estimatedTotalBurnKcal` and
     * `intakeKcal - estimatedTotalBurnKcal == netBalanceKcal`.
     */
    fun calculate(
        date: LocalDate,
        bmrKcal: Int,
        watchActiveKcal: Double?,
        smartGymDeltaKcal: Double,
        intakeKcal: Double
    ): DailyEnergyBalance {
        val safeBmr = bmrKcal.coerceAtLeast(0)
        val hasWatch = watchActiveKcal != null && watchActiveKcal.isFinite() && watchActiveKcal > 0.0
        val watchInt = if (hasWatch) watchActiveKcal!!.roundToInt() else 0
        val gymDeltaInt = smartGymDeltaKcal.takeIf { it.isFinite() && it > 0.0 }?.roundToInt() ?: 0
        val totalActiveInt = watchInt + gymDeltaInt
        val totalBurnInt = safeBmr + totalActiveInt
        val intakeInt = intakeKcal.takeIf { it.isFinite() && it > 0.0 }?.roundToInt() ?: 0
        val netBalanceInt = intakeInt - totalBurnInt

        return DailyEnergyBalance(
            date = date,
            bmrKcal = safeBmr,
            watchActiveKcal = watchInt,
            smartGymDeltaKcal = gymDeltaInt,
            totalActiveKcal = totalActiveInt,
            estimatedTotalBurnKcal = totalBurnInt,
            intakeKcal = intakeInt,
            netBalanceKcal = netBalanceInt,
            hasWatchActiveData = hasWatch
        )
    }

    /**
     * Summarizes a multi-day window (e.g. 7 / 14 / 30 days) for the Energy & Balance dashboard.
     * Average burn & active calories prefer days with OHealth data (falling back to all days),
     * while average net balance is computed strictly over valid logged food days.
     */
    fun summarizePeriod(days: List<DailyEnergyBalance>): EnergyBalancePeriodSummary {
        if (days.isEmpty()) {
            return EnergyBalancePeriodSummary(
                avgTotalBurnKcal = 0,
                avgActiveKcal = 0,
                avgNetBalanceKcal = null,
                validFoodDaysCount = 0
            )
        }
        val activePool = days.filter { it.hasWatchActiveData || it.smartGymDeltaKcal > 0 }.ifEmpty { days }
        val avgBurn = activePool.map { it.estimatedTotalBurnKcal }.average().roundToInt()
        val avgActive = activePool.map { it.totalActiveKcal }.average().roundToInt()
        val validFoodDays = days.filter { it.hasValidFoodLog }
        val avgBalance = validFoodDays.takeIf { it.isNotEmpty() }
            ?.map { it.netBalanceKcal }
            ?.average()
            ?.roundToInt()

        return EnergyBalancePeriodSummary(
            avgTotalBurnKcal = avgBurn,
            avgActiveKcal = avgActive,
            avgNetBalanceKcal = avgBalance,
            validFoodDaysCount = validFoodDays.size
        )
    }

    /** Formats a signed calorie balance using typographic minus `−` for deficits and `+` for surpluses. */
    fun formatSignedBalance(balanceKcal: Int): String = when {
        balanceKcal < 0 -> "\u2212${abs(balanceKcal)}"
        balanceKcal > 0 -> "+$balanceKcal"
        else -> "0"
    }
}
