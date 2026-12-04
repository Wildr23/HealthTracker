package com.gymtracker.app.domain

import com.gymtracker.app.data.db.BodyPainLogEntity
import com.gymtracker.app.data.db.BodyWeightEntity
import com.gymtracker.app.data.db.DailyVitalsEntity
import com.gymtracker.app.data.db.ExerciseType
import com.gymtracker.app.data.db.FoodLogEntity
import com.gymtracker.app.data.db.LabReportWithMarkers
import com.gymtracker.app.data.db.Muscle
import com.gymtracker.app.data.db.OneRmFormula
import com.gymtracker.app.data.db.SetType
import com.gymtracker.app.data.db.SupplementLogEntity
import com.gymtracker.app.data.db.SupplementWithSchedules
import com.gymtracker.app.data.db.WorkoutFull
import com.gymtracker.app.data.scale.ScaleReadingSnapshot
import com.gymtracker.app.domain.holistic.HolisticHealthSnapshot
import com.gymtracker.app.domain.holistic.HolisticHealthSnapshotBuilder
import com.gymtracker.app.domain.holistic.StackOptimizationItem
import com.gymtracker.app.domain.holistic.SupplementLabGapEngine
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

enum class VolumeZoneStatus {
    BELOW_MEV,
    OPTIMAL_MAV,
    APPROACHING_MRV,
    ABOVE_MRV
}

data class MuscleVolumeInsight(
    val group: RecoveryMuscleGroup,
    val effectiveSets: Double,
    val mev: Int,
    val mavLow: Int,
    val mavHigh: Int,
    val mrv: Int,
    val status: VolumeZoneStatus,
    val tonnageKg: Double
)

enum class ProgressionStatus {
    PROGRESSING,
    PLATEAU,
    REGRESSING
}

data class ExerciseTrendInsight(
    val exerciseId: Long,
    val nameEn: String,
    val nameUk: String,
    val latestE1rmKg: Double,
    val previousAvgE1rmKg: Double,
    val deltaPercent: Double,
    val sessionsCount: Int,
    val status: ProgressionStatus
)

enum class CorrelationKind {
    SLEEP_VS_PERFORMANCE,
    RHR_VS_WORKOUT_HR,
    PREWORKOUT_VS_PERFORMANCE,
    CAFFEINE_VS_SLEEP,
    BODY_COMP_VS_STRENGTH,
    LATE_MEAL_VS_SLEEP_HR,
    CALORIES_VS_WEIGHT_TREND,
    PROTEIN_VS_RECOVERY
}

enum class CorrelationDirection {
    POSITIVE,
    NEGATIVE,
    NEUTRAL
}

data class CorrelationInsight(
    val kind: CorrelationKind,
    val direction: CorrelationDirection,
    val primaryDeltaPercent: Double?,
    val secondaryDeltaValue: Double?,
    val sampleCountA: Int,
    val sampleCountB: Int,
    val detailMetricA: Double? = null,
    val detailMetricB: Double? = null
)

enum class HabitConnectionKind {
    SLEEP_NADIR_VS_STRENGTH,
    CAFFEINE_VS_HR_NADIR,
    RHR_VS_WORKOUT_HR,
    BODY_COMP_VS_STRENGTH,
    LATE_MEAL_VS_HR_NADIR,
    CALORIES_VS_WEIGHT_TREND,
    PROTEIN_VS_RECOVERY
}

/**
 * Human-readable cross-module comparison with honest small-sample guard (< 5 paired days).
 */
data class HabitConnectionComparison(
    val kind: HabitConnectionKind,
    val isUnlocked: Boolean,
    val pairedSamplesCount: Int,
    val requiredSamples: Int = 5,
    val direction: CorrelationDirection = CorrelationDirection.NEUTRAL,
    val primaryDeltaPercent: Double? = null,
    val titleEn: String,
    val titleUk: String,
    val summaryEn: String,
    val summaryUk: String
)

data class TrainingInsightsSnapshot(
    val periodDays: Int,
    val startDate: LocalDate,
    val endDate: LocalDate,
    val workoutCount: Int,
    val totalTonnageKg: Double,
    val totalWorkSets: Int,
    val avgDurationMin: Int,
    val muscleVolumes: List<MuscleVolumeInsight>,
    val progressing: List<ExerciseTrendInsight>,
    val plateaus: List<ExerciseTrendInsight>,
    val regressing: List<ExerciseTrendInsight>,
    val correlations: List<CorrelationInsight>,
    val activePainZones: List<BodyPainLogEntity>,
    val holisticSnapshot: HolisticHealthSnapshot? = null,
    val stackOptimizations: List<StackOptimizationItem> = emptyList(),
    val habitConnections: List<HabitConnectionComparison> = emptyList(),
    val avgSleepHrNadirPct: Double? = null,
    val latestSleepDebt3dMinutes: Int? = null,
    val overallStackAdherencePct: Int? = null,
    val outOfOptimumLabsCount: Int = 0
)

/**
 * Pure offline training & cross-module analytics engine backed by [HolisticHealthSnapshot]
 * and [SupplementLabGapEngine].
 *
 * Notice: strictly excludes HRV in compliance with app sensor policy.
 */
object TrainingInsightsEngine {

    const val MIN_PAIRED_SAMPLES_FOR_HABIT_LINK = 5

    private data class VolumeLandmark(
        val mev: Int,
        val mavLow: Int,
        val mavHigh: Int,
        val mrv: Int
    )

    private val weeklyLandmarks: Map<RecoveryMuscleGroup, VolumeLandmark> = mapOf(
        RecoveryMuscleGroup.CHEST to VolumeLandmark(6, 10, 18, 22),
        RecoveryMuscleGroup.BACK to VolumeLandmark(8, 12, 20, 25),
        RecoveryMuscleGroup.SHOULDERS to VolumeLandmark(6, 12, 20, 26),
        RecoveryMuscleGroup.THIGHS to VolumeLandmark(6, 10, 18, 22),
        RecoveryMuscleGroup.GLUTES to VolumeLandmark(4, 8, 14, 18),
        RecoveryMuscleGroup.BICEPS to VolumeLandmark(4, 8, 14, 20),
        RecoveryMuscleGroup.TRICEPS to VolumeLandmark(4, 8, 14, 18),
        RecoveryMuscleGroup.ABS to VolumeLandmark(0, 6, 14, 20),
        RecoveryMuscleGroup.CALVES to VolumeLandmark(4, 8, 14, 18),
        RecoveryMuscleGroup.FOREARMS to VolumeLandmark(0, 4, 10, 16)
    )

    fun analyzeFromHolistic(
        holistic: HolisticHealthSnapshot,
        completedWorkouts: List<WorkoutFull> = emptyList(),
        vitals: List<DailyVitalsEntity> = emptyList(),
        scaleReadings: Map<LocalDate, ScaleReadingSnapshot> = emptyMap(),
        bodyWeights: List<BodyWeightEntity> = emptyList(),
        supplementLogs: List<SupplementLogEntity> = emptyList(),
        supplementStack: List<SupplementWithSchedules> = holistic.rawStackForSafety,
        activePainLogs: List<BodyPainLogEntity> = emptyList(),
        now: Instant = Instant.now(),
        zoneId: ZoneId = ZoneId.systemDefault()
    ): TrainingInsightsSnapshot {
        val gapItems = SupplementLabGapEngine.evaluate(holistic)
        val validWorkouts = completedWorkouts
            .filter { !it.workout.isInProgress && !it.workout.excludedFromStats && it.workout.deletedAt == null }
            .sortedBy { it.workout.startedAt }
        val trendWindowStart = now.minus(90L, ChronoUnit.DAYS)
        val trendWorkouts = validWorkouts.filter { !it.workout.startedAt.isBefore(trendWindowStart) }
        val cleanVitals = vitals.filter { it.deletedAt == null }

        val correlations = computeCorrelations(
            holistic = holistic,
            workouts = trendWorkouts,
            vitals = cleanVitals,
            scaleReadings = scaleReadings,
            bodyWeights = bodyWeights.filter { it.deletedAt == null && !it.flaggedOutlier },
            supplementLogs = supplementLogs.filter { it.deletedAt == null },
            supplementStack = supplementStack,
            zoneId = zoneId
        )

        val habitConnections = computeHabitConnections(
            holistic = holistic,
            workouts = trendWorkouts,
            vitals = cleanVitals,
            correlations = correlations,
            zoneId = zoneId
        )

        val muscleVolumes = holistic.training.muscleVolumes.map { mv ->
            MuscleVolumeInsight(
                group = mv.group,
                effectiveSets = mv.effectiveSets,
                mev = mv.mev,
                mavLow = mv.mavLow,
                mavHigh = mv.mavHigh,
                mrv = mv.mrv,
                status = mv.rawStatus,
                tonnageKg = mv.tonnageKg
            )
        }

        return TrainingInsightsSnapshot(
            periodDays = holistic.periodDays,
            startDate = holistic.startDate,
            endDate = holistic.endDate,
            workoutCount = holistic.training.workoutCount,
            totalTonnageKg = holistic.training.totalTonnageKg,
            totalWorkSets = holistic.training.totalWorkSets,
            avgDurationMin = holistic.training.avgDurationMin,
            muscleVolumes = muscleVolumes,
            progressing = holistic.training.progressing,
            plateaus = holistic.training.plateaus,
            regressing = holistic.training.regressing,
            correlations = correlations,
            activePainZones = activePainLogs.filter { it.deletedAt == null }.sortedByDescending { it.painLevel1To10 },
            holisticSnapshot = holistic,
            stackOptimizations = gapItems,
            habitConnections = habitConnections,
            avgSleepHrNadirPct = holistic.sleepVitals.avgSleepHrNadirPct,
            latestSleepDebt3dMinutes = holistic.sleepVitals.sleepDebt3dMinutes,
            overallStackAdherencePct = holistic.stack.overallAdherencePercent,
            outOfOptimumLabsCount = holistic.labsMedical.outOfOptimumCount
        )
    }

    fun analyze(
        completedWorkouts: List<WorkoutFull>,
        vitals: List<DailyVitalsEntity> = emptyList(),
        scaleReadings: Map<LocalDate, ScaleReadingSnapshot> = emptyMap(),
        bodyWeights: List<BodyWeightEntity> = emptyList(),
        supplementLogs: List<SupplementLogEntity> = emptyList(),
        supplementStack: List<SupplementWithSchedules> = emptyList(),
        activePainLogs: List<BodyPainLogEntity> = emptyList(),
        labReports: List<LabReportWithMarkers> = emptyList(),
        foodLogs: List<FoodLogEntity> = emptyList(),
        holisticSnapshot: HolisticHealthSnapshot? = null,
        periodDays: Int = 7,
        now: Instant = Instant.now(),
        zoneId: ZoneId = ZoneId.systemDefault()
    ): TrainingInsightsSnapshot {
        val holistic = holisticSnapshot ?: HolisticHealthSnapshotBuilder.build(
            completedWorkouts = completedWorkouts,
            vitals = vitals,
            scaleReadings = scaleReadings,
            bodyWeights = bodyWeights,
            supplementStack = supplementStack,
            supplementLogs = supplementLogs,
            labReports = labReports,
            painLogs = activePainLogs,
            foodLogs = foodLogs,
            periodDays = periodDays,
            now = now,
            zoneId = zoneId
        )
        return analyzeFromHolistic(
            holistic = holistic,
            completedWorkouts = completedWorkouts,
            vitals = vitals,
            scaleReadings = scaleReadings,
            bodyWeights = bodyWeights,
            supplementLogs = supplementLogs,
            supplementStack = supplementStack,
            activePainLogs = activePainLogs,
            now = now,
            zoneId = zoneId
        )
    }

    private fun computeHabitConnections(
        holistic: HolisticHealthSnapshot,
        workouts: List<WorkoutFull>,
        vitals: List<DailyVitalsEntity>,
        correlations: List<CorrelationInsight>,
        zoneId: ZoneId
    ): List<HabitConnectionComparison> {
        val list = mutableListOf<HabitConnectionComparison>()
        val vitalsByDate = vitals.associateBy { it.date }

        fun workoutTonnage(wf: WorkoutFull): Double {
            val metricVol = wf.metrics?.volumeKg
            if (metricVol != null && metricVol > 0.0) return metricVol
            return wf.exercises.sumOf { we ->
                if (we.exercise.type != ExerciseType.WEIGHTED) 0.0
                else we.sets
                    .filter { it.setType != SetType.WARMUP && WorkoutSetFilter.isCompletedForStats(wf.workout, it) }
                    .sumOf { (it.weightKg ?: 0.0) * (it.reps ?: 0) }
            }
        }

        // 1. Sleep / Overnight HR Nadir <-> Gym Strength (Tonnage & Workout HR)
        val restedWorkouts = mutableListOf<WorkoutFull>()
        val strainedWorkouts = mutableListOf<WorkoutFull>()
        var pairedSleepWorkouts = 0
        for (wf in workouts) {
            if (workoutTonnage(wf) <= 0.0) continue
            val d = wf.workout.startedAt.atZone(zoneId).toLocalDate()
            val v = vitalsByDate[d] ?: continue
            val sleepMin = v.sleepMinutes
            val nadirPct = v.sleepHrNadirPct
            if (sleepMin == null && nadirPct == null) continue
            pairedSleepWorkouts++
            val isStrained = (sleepMin != null && sleepMin < 390) || (nadirPct != null && nadirPct > 0.72)
            val isRested = (sleepMin == null || sleepMin >= 420) && (nadirPct == null || nadirPct <= 0.65)
            when {
                isStrained -> strainedWorkouts += wf
                isRested -> restedWorkouts += wf
            }
        }

        if (pairedSleepWorkouts >= MIN_PAIRED_SAMPLES_FOR_HABIT_LINK && restedWorkouts.size >= 2 && strainedWorkouts.size >= 2) {
            val restedVol = restedWorkouts.map { workoutTonnage(it) }.average().coerceAtLeast(1.0)
            val strainedVol = strainedWorkouts.map { workoutTonnage(it) }.average()
            val pctChange = ((strainedVol - restedVol) / restedVol) * 100.0
            val restedHr = restedWorkouts.mapNotNull { it.metrics?.avgHr?.toDouble() }.takeIf { it.isNotEmpty() }?.average()
            val strainedHr = strainedWorkouts.mapNotNull { it.metrics?.avgHr?.toDouble() }.takeIf { it.isNotEmpty() }?.average()
            val hrDelta = if (restedHr != null && strainedHr != null) (strainedHr - restedHr).roundToInt() else null
            val hrPartEn = hrDelta?.let {
                when {
                    it > 0 -> " and avg workout HR rose by $it bpm"
                    it < 0 -> " and avg workout HR dropped by ${-it} bpm"
                    else -> ""
                }
            }.orEmpty()
            val hrPartUk = hrDelta?.let {
                when {
                    it > 0 -> ", а середній пульс зріс на $it уд/хв"
                    it < 0 -> ", а середній пульс знизився на ${-it} уд/хв"
                    else -> ""
                }
            }.orEmpty()
            val pctStr = String.format(Locale.US, "%+.0f%%", pctChange)
            list += HabitConnectionComparison(
                kind = HabitConnectionKind.SLEEP_NADIR_VS_STRENGTH,
                isUnlocked = true,
                pairedSamplesCount = pairedSleepWorkouts,
                direction = if (pctChange <= -3.0) CorrelationDirection.NEGATIVE else CorrelationDirection.NEUTRAL,
                primaryDeltaPercent = (pctChange * 10.0).roundToInt() / 10.0,
                titleEn = "Sleep & HR Nadir <-> Strength",
                titleUk = "Сон і Нічний ЧСС ↔ Сила в залі",
                summaryEn = "After <6.5h sleep or late HR nadir: session tonnage changes $pctStr$hrPartEn ($pairedSleepWorkouts paired days).",
                summaryUk = "Після сну <6.5 год або пізнього мінімуму ЧСС: тоннаж змінюється на $pctStr$hrPartUk ($pairedSleepWorkouts спільних днів)."
            )
        } else {
            val needed = (MIN_PAIRED_SAMPLES_FOR_HABIT_LINK - pairedSleepWorkouts).coerceAtLeast(1)
            list += HabitConnectionComparison(
                kind = HabitConnectionKind.SLEEP_NADIR_VS_STRENGTH,
                isUnlocked = false,
                pairedSamplesCount = pairedSleepWorkouts,
                titleEn = "Sleep & HR Nadir <-> Strength",
                titleUk = "Сон і Нічний ЧСС ↔ Сила в залі",
                summaryEn = "Need $needed more synced sleep+workout night(s) to unlock Sleep <-> Strength comparison.",
                summaryUk = "Потрібно ще $needed синхронізован. ніч(очей) зі сном і тренуванням для зв'язку Сон ↔ Сила."
            )
        }

        // 2. Late Caffeine (>50 mg at bedtime) <-> HR Nadir / Sleep Efficiency
        val lateCount = holistic.stack.lateCaffeineNightsCount
        val lateNadir = holistic.stack.avgLateCaffeineNadirPct
        val cleanNadir = holistic.stack.avgCleanCaffeineNadirPct
        val pairedCafNights = vitals.count { it.sleepHrNadirPct != null || it.sleepEfficiencyPct != null }
        if (pairedCafNights >= MIN_PAIRED_SAMPLES_FOR_HABIT_LINK && lateCount >= 2 && lateNadir != null && cleanNadir != null) {
            val shiftPctPoints = ((lateNadir - cleanNadir) * 100.0).roundToInt()
            val approxMinDelay = ((lateNadir - cleanNadir) * 450.0).roundToInt()
            val effDelta = if (holistic.stack.avgLateCaffeineEfficiencyPct != null && holistic.stack.avgCleanCaffeineEfficiencyPct != null) {
                holistic.stack.avgLateCaffeineEfficiencyPct - holistic.stack.avgCleanCaffeineEfficiencyPct
            } else null
            val effPartEn = effDelta?.let { String.format(Locale.US, " • efficiency %+.1f%%", it) }.orEmpty()
            val effPartUk = effDelta?.let { String.format(Locale.US, " • ефективність %+.1f%%", it) }.orEmpty()
            list += HabitConnectionComparison(
                kind = HabitConnectionKind.CAFFEINE_VS_HR_NADIR,
                isUnlocked = true,
                pairedSamplesCount = pairedCafNights,
                direction = if (shiftPctPoints >= 5) CorrelationDirection.NEGATIVE else CorrelationDirection.NEUTRAL,
                primaryDeltaPercent = shiftPctPoints.toDouble(),
                titleEn = "Late Caffeine <-> Overnight HR Nadir",
                titleUk = "Пізній Кофеїн ↔ Нічний Мінімум ЧСС",
                summaryEn = "Late caffeine (>50 mg at bed, $lateCount nights) -> HR nadir shifts ${if (approxMinDelay >= 0) "+" else ""}$approxMinDelay min$effPartEn.",
                summaryUk = "Пізній кофеїн (>50 мг перед сном, $lateCount ноч.) -> мінімум ЧСС зміщується на ${if (approxMinDelay >= 0) "+" else ""}$approxMinDelay хв$effPartUk."
            )
        } else if (lateCount > 0 || holistic.stack.items.any { it.tag == IngredientTag.PRE_WORKOUT_CAFFEINE || it.tag == IngredientTag.CAFFEINE }) {
            val needed = (MIN_PAIRED_SAMPLES_FOR_HABIT_LINK - pairedCafNights).coerceAtLeast(1)
            list += HabitConnectionComparison(
                kind = HabitConnectionKind.CAFFEINE_VS_HR_NADIR,
                isUnlocked = false,
                pairedSamplesCount = pairedCafNights,
                titleEn = "Late Caffeine <-> Overnight HR Nadir",
                titleUk = "Пізній Кофеїн ↔ Нічний Мінімум ЧСС",
                summaryEn = "Need $needed more synced sleep night(s) with caffeine logs to measure HR nadir impact.",
                summaryUk = "Потрібно ще $needed ноч. із даними сну та кофеїну, щоб виміряти вплив на нічний ЧСС."
            )
        }

        // 3. Body Comp (Xiaomi LBM) <-> Relative Strength
        correlations.firstOrNull { it.kind == CorrelationKind.BODY_COMP_VS_STRENGTH }?.let { bc ->
            val pctStr = bc.primaryDeltaPercent?.let { String.format(Locale.US, "%+.1f%%", it) } ?: "—"
            val massStr = bc.secondaryDeltaValue?.let { String.format(Locale.US, "%+.1f", it) } ?: "—"
            list += HabitConnectionComparison(
                kind = HabitConnectionKind.BODY_COMP_VS_STRENGTH,
                isUnlocked = true,
                pairedSamplesCount = bc.sampleCountB,
                direction = bc.direction,
                primaryDeltaPercent = bc.primaryDeltaPercent,
                titleEn = "Body Composition <-> Relative Strength",
                titleUk = "Склад Тіла (LBM) ↔ Відносна Сила",
                summaryEn = "Relative strength $pctStr alongside $massStr kg lean/body mass shift across ${bc.sampleCountA} tracked lift(s).",
                summaryUk = "Відносна сила $pctStr на фоні зміни маси/LBM $massStr кг по ${bc.sampleCountA} вправах."
            )
        }

        // 4. Late Dinner (>21:30 or <2.5h before sleep) <-> Overnight HR Nadir & Night Min HR
        val nut = holistic.nutrition
        val lateMealCorr = correlations.firstOrNull { it.kind == CorrelationKind.LATE_MEAL_VS_SLEEP_HR }
        if (lateMealCorr != null) {
            val shiftPctPoints = lateMealCorr.primaryDeltaPercent?.roundToInt() ?: 0
            val approxMinDelay = ((shiftPctPoints / 100.0) * 450.0).roundToInt()
            val hrDelta = lateMealCorr.secondaryDeltaValue
            val hrPartEn = hrDelta?.let { String.format(Locale.US, " • night min HR %+.1f bpm", it) }.orEmpty()
            val hrPartUk = hrDelta?.let { String.format(Locale.US, " • мін. нічний ЧСС %+.1f уд/хв", it) }.orEmpty()
            list += HabitConnectionComparison(
                kind = HabitConnectionKind.LATE_MEAL_VS_HR_NADIR,
                isUnlocked = true,
                pairedSamplesCount = lateMealCorr.sampleCountA + lateMealCorr.sampleCountB,
                direction = lateMealCorr.direction,
                primaryDeltaPercent = lateMealCorr.primaryDeltaPercent,
                titleEn = "Late Dinner <-> Overnight HR Nadir",
                titleUk = "Пізня Вечеря ↔ Нічний Мінімум ЧСС",
                summaryEn = "Late dinners (${nut.lateMealNightsCount} nights) -> HR nadir shifts ${if (approxMinDelay >= 0) "+" else ""}$approxMinDelay min$hrPartEn.",
                summaryUk = "Пізні вечері (${nut.lateMealNightsCount} ноч.) -> мінімум ЧСС зміщується на ${if (approxMinDelay >= 0) "+" else ""}$approxMinDelay хв$hrPartUk."
            )
        } else if (nut.loggedDaysCount > 0) {
            val pairedMealSleep = nut.dailyTotalKcalByDate.keys.count { d ->
                val sr = vitalsByDate[d.plusDays(1)] ?: vitalsByDate[d]
                sr?.sleepHrNadirPct != null || sr?.sleepHrMinNight != null
            }
            val needed = (MIN_PAIRED_SAMPLES_FOR_HABIT_LINK - pairedMealSleep).coerceAtLeast(1)
            list += HabitConnectionComparison(
                kind = HabitConnectionKind.LATE_MEAL_VS_HR_NADIR,
                isUnlocked = false,
                pairedSamplesCount = pairedMealSleep,
                titleEn = "Late Dinner <-> Overnight HR Nadir",
                titleUk = "Пізня Вечеря ↔ Нічний Мінімум ЧСС",
                summaryEn = "Need $needed more synced sleep night(s) with meal timing to measure late-dinner impact.",
                summaryUk = "Потрібно ще $needed ноч. із даними сну та часу вечері для оцінки впливу на нічний ЧСС."
            )
        }

        // 5. Daily Calories <-> 7d Weight Trend (Adaptive TDEE)
        val calWeightCorr = correlations.firstOrNull { it.kind == CorrelationKind.CALORIES_VS_WEIGHT_TREND }
        val adaptive = nut.adaptiveEnergy
        if (calWeightCorr != null && adaptive != null && adaptive.estimatedTdeeKcal != null && adaptive.actualWeeklyWeightDeltaKg != null) {
            val avgKcal = adaptive.avgDailyKcal?.roundToInt() ?: nut.avgDailyKcal?.roundToInt() ?: 0
            val wDeltaStr = String.format(Locale.US, "%+.2f", adaptive.actualWeeklyWeightDeltaKg)
            list += HabitConnectionComparison(
                kind = HabitConnectionKind.CALORIES_VS_WEIGHT_TREND,
                isUnlocked = true,
                pairedSamplesCount = adaptive.validCalorieDays,
                direction = calWeightCorr.direction,
                primaryDeltaPercent = calWeightCorr.primaryDeltaPercent,
                titleEn = "Daily Calories <-> 7d Weight Trend",
                titleUk = "Калорії ↔ 7-дн. Тренд Ваги",
                summaryEn = "Avg $avgKcal kcal/d -> $wDeltaStr kg/wk trend (est. TDEE ${adaptive.estimatedTdeeKcal} kcal/d).",
                summaryUk = "Середнє $avgKcal ккал/д -> тренд $wDeltaStr кг/тиж (оцінка TDEE ${adaptive.estimatedTdeeKcal} ккал/д)."
            )
        } else if (nut.loggedDaysCount > 0) {
            val needed = (AdaptiveEnergyEngine.MIN_VALID_CALORIE_DAYS - (adaptive?.validCalorieDays ?: 0)).coerceAtLeast(1)
            list += HabitConnectionComparison(
                kind = HabitConnectionKind.CALORIES_VS_WEIGHT_TREND,
                isUnlocked = false,
                pairedSamplesCount = adaptive?.validCalorieDays ?: nut.validCalorieDaysCount,
                requiredSamples = AdaptiveEnergyEngine.MIN_VALID_CALORIE_DAYS,
                titleEn = "Daily Calories <-> 7d Weight Trend",
                titleUk = "Калорії ↔ 7-дн. Тренд Ваги",
                summaryEn = "Need $needed more full food-log day(s) & weigh-ins to calibrate empirical TDEE.",
                summaryUk = "Потрібно ще $needed повних днів харчування та зважувань для калібрування TDEE."
            )
        }

        // 6. Daily Protein (Food + Stack) <-> Next-Day Recovery / Readiness
        correlations.firstOrNull { it.kind == CorrelationKind.PROTEIN_VS_RECOVERY }?.let { pr ->
            val rhrDelta = pr.secondaryDeltaValue
            val sleepDeltaPct = pr.primaryDeltaPercent
            val detailEn = buildList {
                sleepDeltaPct?.let { add(String.format(Locale.US, "recovery score %+.1f%%", it)) }
                rhrDelta?.let { add(String.format(Locale.US, "next-day RHR %+.1f bpm", it)) }
            }.joinToString(" • ")
            val detailUk = buildList {
                sleepDeltaPct?.let { add(String.format(Locale.US, "відновлення %+.1f%%", it)) }
                rhrDelta?.let { add(String.format(Locale.US, "ЧСС спокою %+.1f уд/хв", it)) }
            }.joinToString(" • ")
            list += HabitConnectionComparison(
                kind = HabitConnectionKind.PROTEIN_VS_RECOVERY,
                isUnlocked = true,
                pairedSamplesCount = pr.sampleCountA + pr.sampleCountB,
                direction = pr.direction,
                primaryDeltaPercent = pr.primaryDeltaPercent,
                titleEn = "Daily Protein <-> Next-Day Recovery",
                titleUk = "Загальний Білок ↔ Відновлення",
                summaryEn = "High-protein days (food + stack): $detailEn (${pr.sampleCountA + pr.sampleCountB} paired days).",
                summaryUk = "Дні з високим білком (їжа + стек): $detailUk (${pr.sampleCountA + pr.sampleCountB} спільних днів)."
            )
        }

        return list
    }

    private fun computeCorrelations(
        holistic: HolisticHealthSnapshot,
        workouts: List<WorkoutFull>,
        vitals: List<DailyVitalsEntity>,
        scaleReadings: Map<LocalDate, ScaleReadingSnapshot>,
        bodyWeights: List<BodyWeightEntity>,
        supplementLogs: List<SupplementLogEntity>,
        supplementStack: List<SupplementWithSchedules>,
        zoneId: ZoneId
    ): List<CorrelationInsight> {
        val insights = mutableListOf<CorrelationInsight>()
        val vitalsByDate = vitals.associateBy { it.date }

        fun workoutTonnage(wf: WorkoutFull): Double {
            val metricVol = wf.metrics?.volumeKg
            if (metricVol != null && metricVol > 0.0) return metricVol
            return wf.exercises.sumOf { we ->
                if (we.exercise.type != ExerciseType.WEIGHTED) 0.0
                else we.sets
                    .filter { it.setType != SetType.WARMUP && WorkoutSetFilter.isCompletedForStats(wf.workout, it) }
                    .sumOf { (it.weightKg ?: 0.0) * (it.reps ?: 0) }
            }
        }

        // 1. Sleep >= 7h vs < 6.5h <-> Tonnage & Avg Workout HR
        val goodSleepWorkouts = mutableListOf<WorkoutFull>()
        val shortSleepWorkouts = mutableListOf<WorkoutFull>()
        for (wf in workouts) {
            val d = wf.workout.startedAt.atZone(zoneId).toLocalDate()
            val sleepMin = vitalsByDate[d]?.sleepMinutes ?: continue
            if (workoutTonnage(wf) <= 0.0) continue
            if (sleepMin >= 420) goodSleepWorkouts += wf
            else if (sleepMin < 390) shortSleepWorkouts += wf
        }
        if (goodSleepWorkouts.size >= 2 && shortSleepWorkouts.size >= 2) {
            val goodVol = goodSleepWorkouts.map { workoutTonnage(it) }.average()
            val shortVol = shortSleepWorkouts.map { workoutTonnage(it) }.average().coerceAtLeast(1.0)
            val pctDiff = ((goodVol - shortVol) / shortVol) * 100.0
            val goodHr = goodSleepWorkouts.mapNotNull { it.metrics?.avgHr?.toDouble() }.takeIf { it.isNotEmpty() }?.average()
            val shortHr = shortSleepWorkouts.mapNotNull { it.metrics?.avgHr?.toDouble() }.takeIf { it.isNotEmpty() }?.average()
            val hrDelta = if (goodHr != null && shortHr != null) goodHr - shortHr else null
            insights += CorrelationInsight(
                kind = CorrelationKind.SLEEP_VS_PERFORMANCE,
                direction = when {
                    pctDiff >= 3.0 -> CorrelationDirection.POSITIVE
                    pctDiff <= -3.0 -> CorrelationDirection.NEGATIVE
                    else -> CorrelationDirection.NEUTRAL
                },
                primaryDeltaPercent = (pctDiff * 10.0).roundToInt() / 10.0,
                secondaryDeltaValue = hrDelta?.let { (it * 10.0).roundToInt() / 10.0 },
                sampleCountA = goodSleepWorkouts.size,
                sampleCountB = shortSleepWorkouts.size,
                detailMetricA = goodVol,
                detailMetricB = shortVol
            )
        }

        // 2. Resting HR baseline vs Workout HR
        val rhrValues = vitals.mapNotNull { it.restingHr?.toDouble() }
        if (rhrValues.size >= 5) {
            val rhrBaseline = rhrValues.average()
            val normalRhrHrs = mutableListOf<Double>()
            val highRhrHrs = mutableListOf<Double>()
            for (wf in workouts) {
                val avgHr = wf.metrics?.avgHr?.toDouble() ?: continue
                val d = wf.workout.startedAt.atZone(zoneId).toLocalDate()
                val rhr = vitalsByDate[d]?.restingHr ?: continue
                if (rhr <= rhrBaseline + 2.0) normalRhrHrs += avgHr
                else highRhrHrs += avgHr
            }
            if (normalRhrHrs.size >= 2 && highRhrHrs.size >= 2) {
                val normAvg = normalRhrHrs.average()
                val highAvg = highRhrHrs.average()
                val diff = highAvg - normAvg
                insights += CorrelationInsight(
                    kind = CorrelationKind.RHR_VS_WORKOUT_HR,
                    direction = if (diff >= 3.0) CorrelationDirection.NEGATIVE else CorrelationDirection.NEUTRAL,
                    primaryDeltaPercent = (((highAvg - normAvg) / normAvg.coerceAtLeast(1.0)) * 1000.0).roundToInt() / 10.0,
                    secondaryDeltaValue = (diff * 10.0).roundToInt() / 10.0,
                    sampleCountA = normalRhrHrs.size,
                    sampleCountB = highRhrHrs.size,
                    detailMetricA = normAvg,
                    detailMetricB = highAvg
                )
            }
        }

        // 3. Pre-workout toggle <-> Workout Tonnage & HR
        val withPre = workouts.filter { it.workout.tookPreWorkout && workoutTonnage(it) > 0.0 }
        val withoutPre = workouts.filter { !it.workout.tookPreWorkout && workoutTonnage(it) > 0.0 }
        if (withPre.size >= 2 && withoutPre.size >= 2) {
            val preVol = withPre.map { workoutTonnage(it) }.average()
            val noPreVol = withoutPre.map { workoutTonnage(it) }.average().coerceAtLeast(1.0)
            val pctDiff = ((preVol - noPreVol) / noPreVol) * 100.0
            val preHr = withPre.mapNotNull { it.metrics?.avgHr?.toDouble() }.takeIf { it.isNotEmpty() }?.average()
            val noPreHr = withoutPre.mapNotNull { it.metrics?.avgHr?.toDouble() }.takeIf { it.isNotEmpty() }?.average()
            val hrDelta = if (preHr != null && noPreHr != null) preHr - noPreHr else null
            insights += CorrelationInsight(
                kind = CorrelationKind.PREWORKOUT_VS_PERFORMANCE,
                direction = if (pctDiff >= 3.0) CorrelationDirection.POSITIVE else CorrelationDirection.NEUTRAL,
                primaryDeltaPercent = (pctDiff * 10.0).roundToInt() / 10.0,
                secondaryDeltaValue = hrDelta?.let { (it * 10.0).roundToInt() / 10.0 },
                sampleCountA = withPre.size,
                sampleCountB = withoutPre.size,
                detailMetricA = preVol,
                detailMetricB = noPreVol
            )
        }

        // 4. High/Late Caffeine <-> Next-night Sleep
        val stackById = supplementStack.associateBy { it.item.id }
        val caffeineByDate = mutableMapOf<LocalDate, Int>()
        val hasLateCaffeineByDate = mutableMapOf<LocalDate, Boolean>()
        for (log in supplementLogs) {
            val mg = log.caffeineMg ?: stackById[log.supplementId]?.item?.caffeineMgPerServing ?: 0
            if (mg <= 0) continue
            val localDt = log.takenAt.atZone(zoneId)
            val d = localDt.toLocalDate()
            caffeineByDate[d] = (caffeineByDate[d] ?: 0) + mg
            if (localDt.hour >= 15) hasLateCaffeineByDate[d] = true
        }
        if (caffeineByDate.isNotEmpty()) {
            val highCafSleep = mutableListOf<Double>()
            val lowCafSleep = mutableListOf<Double>()
            for (v in vitals) {
                val sleepMin = v.sleepMinutes ?: continue
                val prevDay = v.date.minusDays(1)
                val cafMg = caffeineByDate[prevDay] ?: 0
                val isLate = hasLateCaffeineByDate[prevDay] == true
                if (isLate || cafMg >= 150) {
                    highCafSleep += sleepMin / 60.0
                } else {
                    lowCafSleep += sleepMin / 60.0
                }
            }
            if (highCafSleep.size >= 2 && lowCafSleep.size >= 2) {
                val hiAvg = highCafSleep.average()
                val loAvg = lowCafSleep.average().coerceAtLeast(0.5)
                val diffHours = hiAvg - loAvg
                insights += CorrelationInsight(
                    kind = CorrelationKind.CAFFEINE_VS_SLEEP,
                    direction = if (diffHours <= -0.3) CorrelationDirection.NEGATIVE else CorrelationDirection.NEUTRAL,
                    primaryDeltaPercent = (((hiAvg - loAvg) / loAvg) * 1000.0).roundToInt() / 10.0,
                    secondaryDeltaValue = (diffHours * 10.0).roundToInt() / 10.0,
                    sampleCountA = highCafSleep.size,
                    sampleCountB = lowCafSleep.size,
                    detailMetricA = hiAvg,
                    detailMetricB = loAvg
                )
            }
        }

        // 5. Xiaomi Body Composition (LBM / Fat % / Weight) <-> Relative Strength (e1RM / kg)
        val sortedScales = scaleReadings.entries.sortedBy { it.key }
        val sortedWeights = bodyWeights.sortedBy { it.date }
        val earliestBw = sortedScales.firstOrNull()?.value?.weightKg ?: sortedWeights.firstOrNull()?.kg
        val latestBw = sortedScales.lastOrNull()?.value?.weightKg ?: sortedWeights.lastOrNull()?.kg
        val earliestLbm = sortedScales.firstOrNull { it.value.leanBodyMassKg != null }?.value?.leanBodyMassKg
        val latestLbm = sortedScales.lastOrNull { it.value.leanBodyMassKg != null }?.value?.leanBodyMassKg

        if (earliestBw != null && latestBw != null && earliestBw > 20.0 && latestBw > 20.0 && workouts.size >= 4) {
            val half = workouts.size / 2
            val earlyWorkouts = workouts.take(half)
            val lateWorkouts = workouts.drop(half)
            val earlyRelList = relativeStrengthByExercise(earlyWorkouts, earliestBw)
            val lateRelList = relativeStrengthByExercise(lateWorkouts, latestBw)
            val commonIds = earlyRelList.keys.intersect(lateRelList.keys)
            if (commonIds.isNotEmpty()) {
                val relDeltas = commonIds.map { id ->
                    val e = earlyRelList[id]!!
                    val l = lateRelList[id]!!
                    ((l - e) / e.coerceAtLeast(0.01)) * 100.0
                }
                val avgRelDeltaPct = (relDeltas.average() * 10.0).roundToInt() / 10.0
                val lbmOrBwDelta = if (earliestLbm != null && latestLbm != null && abs(latestLbm - earliestLbm) >= 0.1) {
                    ((latestLbm - earliestLbm) * 10.0).roundToInt() / 10.0
                } else {
                    ((latestBw - earliestBw) * 10.0).roundToInt() / 10.0
                }
                insights += CorrelationInsight(
                    kind = CorrelationKind.BODY_COMP_VS_STRENGTH,
                    direction = when {
                        avgRelDeltaPct >= 1.5 -> CorrelationDirection.POSITIVE
                        avgRelDeltaPct <= -2.0 -> CorrelationDirection.NEGATIVE
                        else -> CorrelationDirection.NEUTRAL
                    },
                    primaryDeltaPercent = avgRelDeltaPct,
                    secondaryDeltaValue = lbmOrBwDelta,
                    sampleCountA = commonIds.size,
                    sampleCountB = workouts.size,
                    detailMetricA = latestLbm ?: latestBw,
                    detailMetricB = earliestLbm ?: earliestBw
                )
            }
        }

        // 6. Late Dinner (>21:30 or <2.5h before sleep) <-> Overnight HR Nadir / Night Min HR
        val nut = holistic.nutrition
        val lateMealNightsWithVitals = nut.lateMealIncidents.count {
            it.sleepHrNadirPctThatNight != null || it.sleepHrMinNightThatNight != null
        }
        val earlyMealDates = nut.dailyTotalKcalByDate.keys - nut.lateMealIncidents.map { it.date }.toSet()
        val earlyMealNightsWithVitals = earlyMealDates.count { d ->
            val sr = vitalsByDate[d.plusDays(1)] ?: vitalsByDate[d]
            sr?.sleepHrNadirPct != null || sr?.sleepHrMinNight != null
        }
        if (lateMealNightsWithVitals >= 2 && earlyMealNightsWithVitals >= 2 &&
            (lateMealNightsWithVitals + earlyMealNightsWithVitals) >= MIN_PAIRED_SAMPLES_FOR_HABIT_LINK
        ) {
            val lateNadir = nut.avgLateMealNadirPct
            val earlyNadir = nut.avgEarlyMealNadirPct
            val nadirShiftPct = if (lateNadir != null && earlyNadir != null) {
                ((lateNadir - earlyNadir) * 1000.0).roundToInt() / 10.0
            } else null
            val hrMinDelta = if (nut.avgLateMealHrMinNight != null && nut.avgEarlyMealHrMinNight != null) {
                ((nut.avgLateMealHrMinNight - nut.avgEarlyMealHrMinNight) * 10.0).roundToInt() / 10.0
            } else null
            if (nadirShiftPct != null || hrMinDelta != null) {
                val isNegative = (nadirShiftPct != null && nadirShiftPct >= 4.0) || (hrMinDelta != null && hrMinDelta >= 2.0)
                insights += CorrelationInsight(
                    kind = CorrelationKind.LATE_MEAL_VS_SLEEP_HR,
                    direction = if (isNegative) CorrelationDirection.NEGATIVE else CorrelationDirection.NEUTRAL,
                    primaryDeltaPercent = nadirShiftPct,
                    secondaryDeltaValue = hrMinDelta,
                    sampleCountA = lateMealNightsWithVitals,
                    sampleCountB = earlyMealNightsWithVitals,
                    detailMetricA = lateNadir ?: nut.avgLateMealHrMinNight,
                    detailMetricB = earlyNadir ?: nut.avgEarlyMealHrMinNight
                )
            }
        }

        // 7. Daily Calories <-> 7d Weight Trend (AdaptiveEnergyEngine)
        val adaptive = nut.adaptiveEnergy
        if (adaptive != null &&
            adaptive.status != AdaptiveEnergyStatus.INSUFFICIENT_DATA &&
            adaptive.avgDailyKcal != null &&
            adaptive.actualWeeklyWeightDeltaKg != null &&
            adaptive.estimatedTdeeKcal != null
        ) {
            val kcalVsTdeePct = (((adaptive.avgDailyKcal - adaptive.estimatedTdeeKcal) / adaptive.estimatedTdeeKcal.coerceAtLeast(1000)) * 1000.0).roundToInt() / 10.0
            val direction = when (adaptive.status) {
                AdaptiveEnergyStatus.ON_TRACK -> CorrelationDirection.POSITIVE
                AdaptiveEnergyStatus.RAPID_LOSS_LBM_RISK,
                AdaptiveEnergyStatus.PLATEAU,
                AdaptiveEnergyStatus.GAINING_TOO_FAST -> CorrelationDirection.NEGATIVE
                else -> CorrelationDirection.NEUTRAL
            }
            insights += CorrelationInsight(
                kind = CorrelationKind.CALORIES_VS_WEIGHT_TREND,
                direction = direction,
                primaryDeltaPercent = kcalVsTdeePct,
                secondaryDeltaValue = adaptive.actualWeeklyWeightDeltaKg,
                sampleCountA = adaptive.validCalorieDays,
                sampleCountB = adaptive.recentWeightSamples + adaptive.priorWeightSamples,
                detailMetricA = adaptive.avgDailyKcal,
                detailMetricB = adaptive.estimatedTdeeKcal.toDouble()
            )
        }

        // 8. Daily Total Protein (Food + Stack) <-> Next-Day Recovery / Readiness
        val bwForProt = holistic.bodyComp.latestWeightKg?.takeIf { it > 20.0 }
        val proteinThreshold = bwForProt?.let { it * 1.6 } ?: (nut.targetProteinG * 0.85)
        if (nut.dailyTotalProteinByDate.size >= MIN_PAIRED_SAMPLES_FOR_HABIT_LINK) {
            val highProtScores = mutableListOf<Double>()
            val lowProtScores = mutableListOf<Double>()
            val highProtRhr = mutableListOf<Double>()
            val lowProtRhr = mutableListOf<Double>()

            for ((date, totalProtG) in nut.dailyTotalProteinByDate) {
                val nextVital = vitalsByDate[date.plusDays(1)] ?: continue
                val sleepPart = nextVital.sleepMinutes?.let { (it / 450.0).coerceIn(0.4, 1.2) * 50.0 }
                val nadirPart = nextVital.sleepHrNadirPct?.let { (1.0 - it.coerceIn(0.2, 1.0)) * 50.0 }
                val rhrVal = nextVital.restingHr?.toDouble()
                val recProxy = when {
                    sleepPart != null && nadirPart != null -> sleepPart + nadirPart
                    sleepPart != null -> sleepPart * 2.0
                    nadirPart != null -> nadirPart * 2.0
                    else -> null
                }
                if (recProxy == null && rhrVal == null) continue
                if (totalProtG >= proteinThreshold) {
                    recProxy?.let { highProtScores += it }
                    rhrVal?.let { highProtRhr += it }
                } else {
                    recProxy?.let { lowProtScores += it }
                    rhrVal?.let { lowProtRhr += it }
                }
            }

            val totalPaired = maxOf(highProtScores.size + lowProtScores.size, highProtRhr.size + lowProtRhr.size)
            val hasScorePair = highProtScores.size >= 2 && lowProtScores.size >= 2
            val hasRhrPair = highProtRhr.size >= 2 && lowProtRhr.size >= 2
            if (totalPaired >= MIN_PAIRED_SAMPLES_FOR_HABIT_LINK && (hasScorePair || hasRhrPair)) {
                val scoreDeltaPct = if (hasScorePair) {
                    val hi = highProtScores.average()
                    val lo = lowProtScores.average().coerceAtLeast(1.0)
                    (((hi - lo) / lo) * 1000.0).roundToInt() / 10.0
                } else null
                val rhrDelta = if (hasRhrPair) {
                    ((highProtRhr.average() - lowProtRhr.average()) * 10.0).roundToInt() / 10.0
                } else null
                val dir = when {
                    (scoreDeltaPct != null && scoreDeltaPct >= 3.0) || (rhrDelta != null && rhrDelta <= -1.5) -> CorrelationDirection.POSITIVE
                    (scoreDeltaPct != null && scoreDeltaPct <= -3.0) || (rhrDelta != null && rhrDelta >= 2.0) -> CorrelationDirection.NEGATIVE
                    else -> CorrelationDirection.NEUTRAL
                }
                insights += CorrelationInsight(
                    kind = CorrelationKind.PROTEIN_VS_RECOVERY,
                    direction = dir,
                    primaryDeltaPercent = scoreDeltaPct,
                    secondaryDeltaValue = rhrDelta,
                    sampleCountA = maxOf(highProtScores.size, highProtRhr.size),
                    sampleCountB = maxOf(lowProtScores.size, lowProtRhr.size),
                    detailMetricA = highProtScores.takeIf { it.isNotEmpty() }?.average(),
                    detailMetricB = lowProtScores.takeIf { it.isNotEmpty() }?.average()
                )
            }
        }

        return insights
    }

    private fun relativeStrengthByExercise(workouts: List<WorkoutFull>, bwKg: Double): Map<Long, Double> {
        val best = mutableMapOf<Long, Double>()
        for (wf in workouts) {
            for (we in wf.exercises) {
                if (we.exercise.type == ExerciseType.CARDIO) continue
                val e1rm = we.sets
                    .filter {
                        it.setType != SetType.WARMUP &&
                            WorkoutSetFilter.isCompletedForStats(wf.workout, it) &&
                            (it.reps ?: 0) in 1..OneRmEngine.MAX_REPS
                    }
                    .mapNotNull {
                        val effW = EffectiveLoadCalculator.effectiveWeightKg(we.exercise.type, it.weightKg, bwKg)
                        if (effW <= 0.0) null else OneRmEngine.calculate(effW, it.reps!!, OneRmFormula.EPLEY, it.rpe)?.e1rmKg
                    }
                    .maxOrNull() ?: continue
                val rel = e1rm / bwKg
                if (rel > (best[we.exercise.id] ?: 0.0)) {
                    best[we.exercise.id] = rel
                }
            }
        }
        return best
    }
}
