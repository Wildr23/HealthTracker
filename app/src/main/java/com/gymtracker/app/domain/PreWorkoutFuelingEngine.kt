package com.gymtracker.app.domain

import com.gymtracker.app.data.repo.DailyNutritionSummary
import java.time.Duration
import java.time.Instant
import kotlin.math.roundToInt

enum class PreWorkoutFuelingStatus {
    NO_DATA,
    FASTED,
    LOW_CARBS_RECENT,
    UNDERFUELED_YESTERDAY,
    WELL_FUELED
}

data class PreWorkoutFuelingContext(
    val todayFoodLogsCount: Int = 0,
    val todayTotalKcal: Double = 0.0,
    val todayTotalCarbsG: Double = 0.0,
    val todayTotalProteinG: Double = 0.0,
    val recent4hKcal: Double = 0.0,
    val recent4hCarbsG: Double = 0.0,
    val minutesSinceLastMeal: Long? = null,
    val yesterdayTotalKcal: Double? = null,
    val yesterdayTotalCarbsG: Double? = null,
    val targetKcal: Int = 2400,
    val targetCarbsG: Int = 250,
    val activeCaffeineMgNow: Double = 0.0,
    val caffeineSleepStatus: CaffeineSleepStatus = CaffeineSleepStatus.SAFE,
    val hasNutritionTrackingHistory: Boolean = false
)

data class PreWorkoutFuelingAssessment(
    val status: PreWorkoutFuelingStatus,
    val isWarning: Boolean,
    val headlineUk: String,
    val headlineEn: String,
    val calloutUk: String,
    val calloutEn: String
)

/**
 * Pure-Kotlin pre-workout fueling evaluator combining today's food logs, time since last meal,
 * carbs/kcal consumed in the last 3–4 hours, yesterday's total calories/carbs, and active caffeine level.
 */
object PreWorkoutFuelingEngine {

    private const val RECENT_WINDOW_SECONDS: Long = 4L * 3600L
    private const val FASTED_MINUTES_THRESHOLD: Long = 240L
    private const val MIN_RECENT_CARBS_G: Double = 30.0
    private const val SOLID_RECENT_CARBS_G: Double = 35.0
    private const val MIN_RECENT_KCAL: Double = 220.0
    private const val SOLID_RECENT_KCAL: Double = 250.0

    fun buildContext(
        todaySummary: DailyNutritionSummary,
        yesterdaySummary: DailyNutritionSummary? = null,
        activeCaffeineMgNow: Double = 0.0,
        caffeineSleepStatus: CaffeineSleepStatus = CaffeineSleepStatus.SAFE,
        targetKcal: Int = 2400,
        targetCarbsG: Int = 250,
        hasNutritionTrackingHistory: Boolean = false,
        now: Instant = Instant.now()
    ): PreWorkoutFuelingContext {
        val recentCutoff = now.minusSeconds(RECENT_WINDOW_SECONDS)
        val activeTodayFood = todaySummary.foodLogs.filter { it.deletedAt == null && !it.loggedAt.isAfter(now) }
        val activeYesterdayFood = yesterdaySummary?.foodLogs
            ?.filter { it.deletedAt == null && !it.loggedAt.isAfter(now) }
            .orEmpty()

        val recentFood = (activeTodayFood + activeYesterdayFood)
            .filter { !it.loggedAt.isBefore(recentCutoff) }
        val recentStack = (
            todaySummary.stackProteinContribution.entries +
                yesterdaySummary?.stackProteinContribution?.entries.orEmpty()
            ).filter {
            !it.takenAt.isBefore(recentCutoff) && !it.takenAt.isAfter(now)
        }

        val recent4hKcal = round1(recentFood.sumOf { it.kcal } + recentStack.sumOf { it.estimatedKcal })
        val recent4hCarbsG = round1(recentFood.sumOf { it.carbsG })

        val lastMealInstant = (activeTodayFood + activeYesterdayFood)
            .maxOfOrNull { it.loggedAt }
        val minutesSinceLastMeal = lastMealInstant?.let {
            Duration.between(it, now).toMinutes().coerceAtLeast(0L)
        }

        val hasYesterdayData = yesterdaySummary != null &&
            (activeYesterdayFood.isNotEmpty() || yesterdaySummary.stackProteinContribution.entries.isNotEmpty())
        val yesterdayKcal = if (hasYesterdayData) yesterdaySummary!!.totalKcal else null
        val yesterdayCarbs = if (activeYesterdayFood.isNotEmpty()) yesterdaySummary!!.totalCarbsG else null

        val trackedHistory = hasNutritionTrackingHistory ||
            activeTodayFood.isNotEmpty() ||
            hasYesterdayData ||
            todaySummary.stackProteinContribution.entries.isNotEmpty()

        return PreWorkoutFuelingContext(
            todayFoodLogsCount = activeTodayFood.size,
            todayTotalKcal = todaySummary.totalKcal,
            todayTotalCarbsG = todaySummary.totalCarbsG,
            todayTotalProteinG = todaySummary.totalProteinG,
            recent4hKcal = recent4hKcal,
            recent4hCarbsG = recent4hCarbsG,
            minutesSinceLastMeal = minutesSinceLastMeal,
            yesterdayTotalKcal = yesterdayKcal,
            yesterdayTotalCarbsG = yesterdayCarbs,
            targetKcal = targetKcal.coerceAtLeast(1000),
            targetCarbsG = targetCarbsG.coerceAtLeast(50),
            activeCaffeineMgNow = round1(activeCaffeineMgNow.coerceAtLeast(0.0)),
            caffeineSleepStatus = caffeineSleepStatus,
            hasNutritionTrackingHistory = trackedHistory
        )
    }

    fun assess(
        context: PreWorkoutFuelingContext,
        isHeavySession: Boolean = true
    ): PreWorkoutFuelingAssessment {
        val hasAnyLogs = context.todayFoodLogsCount > 0 ||
            context.todayTotalKcal > 0.0 ||
            context.yesterdayTotalKcal != null ||
            context.minutesSinceLastMeal != null ||
            context.hasNutritionTrackingHistory

        if (!hasAnyLogs) {
            return PreWorkoutFuelingAssessment(
                status = PreWorkoutFuelingStatus.NO_DATA,
                isWarning = false,
                headlineUk = "Паливо: немає записів їжі",
                headlineEn = "Fueling: no meals logged yet",
                calloutUk = "Додай прийом їжі у вкладці «Їжа», щоб бачити оцінку вуглеводів перед тренуванням.",
                calloutEn = "Log your meals in the Food tab to get pre-workout carb & fueling guidance."
            )
        }

        val minSince = context.minutesSinceLastMeal
        val recentKcal = context.recent4hKcal.roundToInt()
        val recentCarbs = context.recent4hCarbsG.roundToInt()
        val activeCaf = context.activeCaffeineMgNow.roundToInt()

        val isFasted = context.recent4hKcal < 120.0 &&
            context.recent4hCarbsG < 15.0 &&
            (minSince == null || minSince >= FASTED_MINUTES_THRESHOLD)

        val isLowRecentCarbs = context.recent4hCarbsG < MIN_RECENT_CARBS_G ||
            context.recent4hKcal < MIN_RECENT_KCAL

        val lowYesterdayKcal = context.yesterdayTotalKcal != null &&
            context.yesterdayTotalKcal < context.targetKcal * 0.78
        val lowYesterdayCarbs = context.yesterdayTotalCarbsG != null &&
            context.yesterdayTotalCarbsG < context.targetCarbsG * 0.60
        val isUnderfueledYesterday = (lowYesterdayKcal || lowYesterdayCarbs) &&
            context.recent4hCarbsG < 50.0

        val sessionLabelUk = if (isHeavySession) "важку сесію" else "тренування"
        val sessionLabelEn = if (isHeavySession) "a heavy session" else "your workout"

        if (isFasted) {
            val hoursPartUk = minSince?.let { " (${formatHoursUk(it)} без їжі)" } ?: " (натщесерце)"
            val hoursPartEn = minSince?.let { " (${formatHoursEn(it)} since last meal)" } ?: " (fasted)"
            val cafNoteUk = if (activeCaf >= 100) " Активний кофеїн (~$activeCaf мг) натщесерце може прискорити пульс — додай воду." else ""
            val cafNoteEn = if (activeCaf >= 100) " Active caffeine (~$activeCaf mg) while fasted can elevate HR — hydrate well." else ""
            return PreWorkoutFuelingAssessment(
                status = PreWorkoutFuelingStatus.FASTED,
                isWarning = true,
                headlineUk = "Тренування натщесерце",
                headlineEn = "Heading in fasted",
                calloutUk = "Паливо: виходиш на $sessionLabelUk натщесерце$hoursPartUk — з'їж швидкий вуглеводний перекус (банан, 2–3 рисові хлібці з медом або 35–50 г вуглеводів) + 400 мл води за 30–45 хв.$cafNoteUk",
                calloutEn = "Fueling: heading into $sessionLabelEn fasted$hoursPartEn — grab a quick carb snack (banana, rice cakes, or 35–50 g fast carbs) + 400 ml water 30–45 min pre-lift.$cafNoteEn"
            )
        }

        if (isLowRecentCarbs) {
            val yestKcalVal = context.yesterdayTotalKcal
            val yestUk = if (lowYesterdayKcal && yestKcalVal != null) {
                " Вчора також був недобір (${yestKcalVal.roundToInt()} ккал)."
            } else ""
            val yestEn = if (lowYesterdayKcal && yestKcalVal != null) {
                " Yesterday was also low (${yestKcalVal.roundToInt()} kcal)."
            } else ""
            return PreWorkoutFuelingAssessment(
                status = PreWorkoutFuelingStatus.LOW_CARBS_RECENT,
                isWarning = true,
                headlineUk = "Мало вуглеводів перед тренуванням",
                headlineEn = "Low pre-workout carbs",
                calloutUk = "Паливо: за останні 4 год лише $recentCarbs г вуглеводів ($recentKcal ккал).$yestUk Додай 25–45 г швидких вуглеводів (банан, фініки або вівсянка) перед важкими підходами.",
                calloutEn = "Fueling: only $recentCarbs g carbs ($recentKcal kcal) in the last 4h.$yestEn Add 25–45 g quick carbs (banana, dates, or oats) before heavy work sets."
            )
        }

        if (isUnderfueledYesterday) {
            val yKcal = context.yesterdayTotalKcal?.roundToInt()
            val yCarbs = context.yesterdayTotalCarbsG?.roundToInt()
            val detailUk = buildString {
                if (yKcal != null) append("$yKcal ккал")
                if (yCarbs != null) {
                    if (isNotEmpty()) append(", ")
                    append("$yCarbs г вуглеводів")
                }
            }
            val detailEn = buildString {
                if (yKcal != null) append("$yKcal kcal")
                if (yCarbs != null) {
                    if (isNotEmpty()) append(", ")
                    append("$yCarbs g carbs")
                }
            }
            return PreWorkoutFuelingAssessment(
                status = PreWorkoutFuelingStatus.UNDERFUELED_YESTERDAY,
                isWarning = true,
                headlineUk = "Знижений запас глікогену після вчора",
                headlineEn = "Low glycogen carry-over from yesterday",
                calloutUk = "Паливо: вчора був низький прийом ($detailUk), а за останні 4 год — $recentCarbs г вуглеводів. Додай легкий вуглеводний перекус (25–35 г) та воду з електролітами.",
                calloutEn = "Fueling: yesterday ran low ($detailEn) with $recentCarbs g carbs in the last 4h. Top up with 25–35 g quick carbs and electrolytes before heavy sets."
            )
        }

        // WELL_FUELED
        val cafAlignedUk = when {
            activeCaf in 60..300 -> " + активний кофеїн (~$activeCaf мг) у робочій зоні"
            activeCaf > 300 -> " (обережно: активний кофеїн ~$activeCaf мг — пий більше води та стеж за пульсом)"
            else -> ""
        }
        val cafAlignedEn = when {
            activeCaf in 60..300 -> " + active caffeine (~$activeCaf mg) well aligned"
            activeCaf > 300 -> " (note: high active caffeine ~$activeCaf mg — hydrate well and watch HR)"
            else -> ""
        }
        val solidConfirmed = context.recent4hCarbsG >= SOLID_RECENT_CARBS_G && context.recent4hKcal >= SOLID_RECENT_KCAL
        return PreWorkoutFuelingAssessment(
            status = PreWorkoutFuelingStatus.WELL_FUELED,
            isWarning = false,
            headlineUk = if (solidConfirmed) "Паливо в нормі" else "Базове паливо є",
            headlineEn = if (solidConfirmed) "Well fueled" else "Adequate fueling",
            calloutUk = "Паливо в нормі: $recentCarbs г вуглеводів ($recentKcal ккал) за останні 4 год$cafAlignedUk — підтримуй гідратацію під час сесії.",
            calloutEn = "Well fueled: $recentCarbs g carbs ($recentKcal kcal) in the last 4h$cafAlignedEn — keep hydration steady through the session."
        )
    }

    private fun formatHoursUk(minutes: Long): String {
        val h = minutes / 60
        val m = minutes % 60
        return if (h > 0 && m >= 15) "$h год $m хв" else if (h > 0) "$h год" else "$m хв"
    }

    private fun formatHoursEn(minutes: Long): String {
        val h = minutes / 60
        val m = minutes % 60
        return if (h > 0 && m >= 15) "${h}h ${m}m" else if (h > 0) "${h}h" else "${m}m"
    }

    private fun round1(v: Double): Double = (v * 10.0).roundToInt() / 10.0
}
