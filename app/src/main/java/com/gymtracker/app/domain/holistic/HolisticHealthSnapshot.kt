package com.gymtracker.app.domain.holistic

import com.gymtracker.app.data.db.AllergyRecordEntity
import com.gymtracker.app.data.db.AllergyType
import com.gymtracker.app.data.db.BodyPainLogEntity
import com.gymtracker.app.data.db.BodyWeightEntity
import com.gymtracker.app.data.db.BodyZone
import com.gymtracker.app.data.db.DailyVitalsEntity
import com.gymtracker.app.data.db.ExerciseEntity
import com.gymtracker.app.data.db.ExerciseType
import com.gymtracker.app.data.db.FoodLogEntity
import com.gymtracker.app.data.db.HealthEventEntity
import com.gymtracker.app.data.db.HealthEventType
import com.gymtracker.app.data.db.LabReportWithMarkers
import com.gymtracker.app.data.db.MedicalCaseEntity
import com.gymtracker.app.data.db.MedicalCaseStatus
import com.gymtracker.app.data.db.MedicalPrescriptionEntity
import com.gymtracker.app.data.db.Muscle
import com.gymtracker.app.data.db.OneRmFormula
import com.gymtracker.app.data.db.SetType
import com.gymtracker.app.data.db.SupplementCategory
import com.gymtracker.app.data.db.SupplementLogEntity
import com.gymtracker.app.data.db.SupplementUnit
import com.gymtracker.app.data.db.SupplementWithSchedules
import com.gymtracker.app.data.db.WorkoutFull
import com.gymtracker.app.data.prefs.NutritionGoalMode
import com.gymtracker.app.data.prefs.TrainingCycleConfig
import com.gymtracker.app.data.scale.ScaleReadingSnapshot
import com.gymtracker.app.domain.AdaptiveEnergyEngine
import com.gymtracker.app.domain.AdaptiveEnergyRecommendation
import com.gymtracker.app.domain.CaffeineDose
import com.gymtracker.app.domain.CaffeineHalfLifeEngine
import com.gymtracker.app.domain.DailyCaloriePoint
import com.gymtracker.app.domain.DailyWeightPoint
import com.gymtracker.app.domain.EffectiveLoadCalculator
import com.gymtracker.app.domain.ExerciseTrendInsight
import com.gymtracker.app.domain.GymReadinessDecision
import com.gymtracker.app.domain.IngredientTag
import com.gymtracker.app.domain.LabPanelCategory
import com.gymtracker.app.domain.LabReferenceCatalog
import com.gymtracker.app.domain.LiveDaytimeHrContext
import com.gymtracker.app.domain.MarkerZone
import com.gymtracker.app.domain.MesocycleState
import com.gymtracker.app.domain.OneRmEngine
import com.gymtracker.app.domain.ProgressionStatus
import com.gymtracker.app.domain.ReadinessEngine
import com.gymtracker.app.domain.ReadinessStatus
import com.gymtracker.app.domain.RecoveryMuscleGroup
import com.gymtracker.app.domain.StackDayClock
import com.gymtracker.app.domain.StackProteinEstimator
import com.gymtracker.app.domain.SupplementInteractionEngine
import com.gymtracker.app.domain.SupplementScheduleEngine
import com.gymtracker.app.domain.TrainingPeriodizationEngine
import com.gymtracker.app.domain.VolumeZoneStatus
import com.gymtracker.app.domain.WorkoutSetFilter
import com.gymtracker.app.domain.toRecoveryGroup
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sqrt

enum class HolisticPeriod(val days: Int) {
    DAYS_7(7),
    DAYS_30(30),
    DAYS_90(90)
}

enum class PlainVolumeStatus {
    UNDER_TARGET,
    OPTIMAL,
    OVERREACHED
}

data class HolisticMuscleVolume(
    val group: RecoveryMuscleGroup,
    val effectiveSets: Double,
    val plainStatus: PlainVolumeStatus,
    val rawStatus: VolumeZoneStatus,
    val mev: Int,
    val mavLow: Int,
    val mavHigh: Int,
    val mrv: Int,
    val tonnageKg: Double
)

data class HolisticExercisePr(
    val exerciseId: Long,
    val slug: String,
    val nameEn: String,
    val nameUk: String,
    val bestE1rmKg: Double,
    val maxWeightKg: Double,
    val achievedDate: LocalDate
)

data class ExerciseE1rmSlope(
    val exerciseId: Long,
    val slug: String,
    val nameEn: String,
    val nameUk: String,
    val latestE1rmKg: Double,
    val slopeKgPerWeek: Double,
    val sessionsCount: Int
)

data class HolisticExerciseGoal(
    val exerciseId: Long,
    val slug: String,
    val nameEn: String,
    val nameUk: String,
    val currentBestE1rmKg: Double?,
    val targetWeightKg: Double,
    val progressPercent: Int?,
    val remainingKg: Double?,
    val isPriorityLift: Boolean
)

data class TrainingPillarSnapshot(
    val workoutCount: Int,
    val totalTonnageKg: Double,
    val totalWorkSets: Int,
    val avgDurationMin: Int,
    val muscleVolumes: List<HolisticMuscleVolume>,
    val recentPrs: List<HolisticExercisePr>,
    val progressing: List<ExerciseTrendInsight>,
    val plateaus: List<ExerciseTrendInsight>,
    val regressing: List<ExerciseTrendInsight>,
    val e1rmSlopes: List<ExerciseE1rmSlope>,
    val mesocycle: MesocycleState?,
    val exerciseGoals: List<HolisticExerciseGoal>
)

data class SleepVitalsPillarSnapshot(
    val syncedDaysCount: Int,
    val avgSleepMinutes: Int?,
    val latestSleepMinutes: Int?,
    val sleepDebt3dMinutes: Int?,
    val avgSleepHrNadirPct: Double?,
    val latestSleepHrNadirPct: Double?,
    val avgSleepHrMinNight: Double?,
    val latestSleepHrMinNight: Double?,
    val avgSleepEfficiencyPct: Double?,
    val latestSleepEfficiencyPct: Double?,
    val avgDeepPct: Double?,
    val avgRemPct: Double?,
    val avgSleepFragmentCount: Double?,
    val latestSleepFragmentCount: Int?,
    val bedtimeRegularityStdMin: Int?,
    val latestRhr: Int?,
    val avgRhr: Int?,
    val baselineRhr14d: Double?,
    val rhrDeltaVsBaseline: Double?,
    val daytimeHrCalmBpm: Int?,
    val daytimeHrBaselineBpm: Double?,
    val daytimeHrDeltaBpm: Double?,
    val latestRespRate: Double?,
    val avgRespRate: Double?,
    val baselineRespRate14d: Double?,
    val respRateDeltaVsBaseline: Double?,
    val avgSpo2: Double?,
    val spo2MinNight: Double?,
    val avgOdi3: Double?,
    val latestOdi3: Double?,
    val avgDailySteps: Int?,
    val latestSleepStagesSource: String?,
    val readinessScore: Int?,
    val readinessStatus: ReadinessStatus,
    val gymDecision: GymReadinessDecision?,
    val gymDecisionDriversEn: List<String>,
    val gymDecisionDriversUk: List<String>
)

data class RelativeStrengthEntry(
    val exerciseId: Long,
    val slug: String,
    val nameEn: String,
    val nameUk: String,
    val e1rmKg: Double,
    val ratioPerBodyKg: Double,
    val ratioPerLbmKg: Double?
)

data class BodyCompPillarSnapshot(
    val latestWeightKg: Double?,
    val latestLbmKg: Double?,
    val latestFatPercent: Double?,
    val latestMeasurementDate: LocalDate?,
    val weightDelta30dKg: Double?,
    val lbmDelta30dKg: Double?,
    val fatPercentDelta30d: Double?,
    val relativeStrengthEntries: List<RelativeStrengthEntry>,
    val avgRelativeStrengthPerKg: Double?,
    val avgRelativeStrengthPerLbm: Double?
)

enum class NormalizedDoseUnit {
    G,
    MG,
    MCG,
    IU,
    ML,
    COUNT
}

data class SupplementAdherenceItem(
    val itemId: Long,
    val nameEn: String,
    val nameUk: String,
    val category: SupplementCategory,
    val tag: IngredientTag,
    val isMedication: Boolean,
    val scheduledDays: Int,
    val takenDays: Int,
    val adherencePercent: Int,
    val avgDailyDoseRaw: Double,
    val rawUnit: SupplementUnit,
    val avgDailyDoseNormalized: Double,
    val normalizedUnit: NormalizedDoseUnit,
    val missedDayStreak: Int,
    val isLowStock: Boolean,
    val servingsRemaining: Double?,
    val logsCountInPeriod: Int
)

data class LateCaffeineIncident(
    val date: LocalDate,
    val projectedBedtimeMg: Double,
    val totalDayMg: Int,
    val sleepMinutesThatNight: Int?,
    val sleepEfficiencyPctThatNight: Double?,
    val sleepHrNadirPctThatNight: Double?
)

data class StackPillarSnapshot(
    val items: List<SupplementAdherenceItem>,
    val overallAdherencePercent: Int?,
    val stapleByTag: Map<IngredientTag, SupplementAdherenceItem>,
    val lateCaffeineIncidents: List<LateCaffeineIncident>,
    val lateCaffeineNightsCount: Int,
    val avgLateCaffeineNadirPct: Double?,
    val avgCleanCaffeineNadirPct: Double?,
    val avgLateCaffeineEfficiencyPct: Double?,
    val avgCleanCaffeineEfficiencyPct: Double?
)

enum class HolisticLabStatus {
    BELOW_OPT,
    OPTIMAL,
    ABOVE_OPT
}

data class NormalizedLabMarker(
    val code: String,
    val nameEn: String,
    val nameUk: String,
    val panel: LabPanelCategory?,
    val value: Double,
    val canonicalUnit: String,
    val rawValue: Double,
    val rawUnit: String,
    val status: HolisticLabStatus,
    val exactZone: MarkerZone,
    val reportDate: LocalDate,
    val isStale6m: Boolean,
    val isStale12m: Boolean
)

data class HolisticHealthEventSummary(
    val type: HealthEventType,
    val startDate: LocalDate,
    val endDate: LocalDate?,
    val severity: Int?,
    val isActive: Boolean
)

data class HolisticPainZone(
    val bodyZone: BodyZone,
    val maxPainLevel1To10: Int,
    val isSignificant: Boolean,
    val latestLoggedAt: Instant
)

data class HolisticMedicationSummary(
    val medicationName: String,
    val activeIngredient: String?,
    val timesPerDay: Int,
    val startDate: LocalDate,
    val endDate: LocalDate?
)

data class HolisticMedicalCaseSummary(
    val status: MedicalCaseStatus,
    val diagnosisCode: String?,
    val startDate: LocalDate
)

data class HolisticAllergySummary(
    val substanceName: String,
    val type: AllergyType,
    val severity1To5: Int
)

data class LabsMedicalPillarSnapshot(
    val latestReportDate: LocalDate?,
    val reportAgeMonths: Int?,
    val isStale6m: Boolean,
    val isStale12m: Boolean,
    val markers: List<NormalizedLabMarker>,
    val outOfOptimumCount: Int,
    val injuries90d: List<HolisticHealthEventSummary>,
    val activeIllnesses: List<HolisticHealthEventSummary>,
    val activePainZones: List<HolisticPainZone>,
    val activeMedications: List<HolisticMedicationSummary>,
    val chronicCases: List<HolisticMedicalCaseSummary>,
    val allergies: List<HolisticAllergySummary>
)

data class LateMealIncident(
    val date: LocalDate,
    val lastMealTimeLocal: String,
    val lastMealKcal: Double,
    val hoursBeforeBedtime: Double?,
    val sleepHrNadirPctThatNight: Double?,
    val sleepHrMinNightThatNight: Double?
)

data class NutritionPillarSnapshot(
    val loggedDaysCount: Int = 0,
    val validCalorieDaysCount: Int = 0,
    val avgDailyKcal: Double? = null,
    val avgDailyFoodProteinG: Double? = null,
    val avgDailyStackProteinG: Double? = null,
    val avgDailyTotalProteinG: Double? = null,
    val proteinGPerKgBodyWeight: Double? = null,
    val proteinGPerKgLbm: Double? = null,
    val avgDailyFatG: Double? = null,
    val avgDailyCarbsG: Double? = null,
    val avgDailyFiberG: Double? = null,
    val targetKcal: Int = 2400,
    val targetProteinG: Int = 180,
    val calorieAdherencePercent: Int? = null,
    val calorieDeltaVsTargetKcal: Int? = null,
    val proteinAdherencePercent: Int? = null,
    val adaptiveEnergy: AdaptiveEnergyRecommendation? = null,
    val lateMealNightsCount: Int = 0,
    val lateMealIncidents: List<LateMealIncident> = emptyList(),
    val avgLastMealMinutesOfDay: Int? = null,
    val avgLastMealTimeLocal: String? = null,
    val avgLateMealNadirPct: Double? = null,
    val avgEarlyMealNadirPct: Double? = null,
    val avgLateMealHrMinNight: Double? = null,
    val avgEarlyMealHrMinNight: Double? = null,
    val dailyTotalProteinByDate: Map<LocalDate, Double> = emptyMap(),
    val dailyTotalKcalByDate: Map<LocalDate, Double> = emptyMap()
)

/**
 * Unified 6-pillar single source of truth for offline intelligence, SupplementLabGapEngine,
 * TrainingInsightsEngine, AiPayloadBuilder, and StructuredPeriodicReport generation.
 *
 * Strictly complies with Zero-HRV policy and isolates raw safety entities from AI serialization.
 */
data class HolisticHealthSnapshot(
    val periodDays: Int,
    val startDate: LocalDate,
    val endDate: LocalDate,
    val training: TrainingPillarSnapshot,
    val sleepVitals: SleepVitalsPillarSnapshot,
    val bodyComp: BodyCompPillarSnapshot,
    val stack: StackPillarSnapshot,
    val labsMedical: LabsMedicalPillarSnapshot,
    val nutrition: NutritionPillarSnapshot = NutritionPillarSnapshot(),
    val rawStackForSafety: List<SupplementWithSchedules> = emptyList(),
    val rawPrescriptionsForSafety: List<MedicalPrescriptionEntity> = emptyList(),
    val rawAllergiesForSafety: List<AllergyRecordEntity> = emptyList(),
    val bedtimeMinutesOfDay: Int = 0
)

object HolisticHealthSnapshotBuilder {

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

    fun build(
        completedWorkouts: List<WorkoutFull> = emptyList(),
        vitals: List<DailyVitalsEntity> = emptyList(),
        scaleReadings: Map<LocalDate, ScaleReadingSnapshot> = emptyMap(),
        bodyWeights: List<BodyWeightEntity> = emptyList(),
        supplementStack: List<SupplementWithSchedules> = emptyList(),
        supplementLogs: List<SupplementLogEntity> = emptyList(),
        labReports: List<LabReportWithMarkers> = emptyList(),
        healthEvents: List<HealthEventEntity> = emptyList(),
        painLogs: List<BodyPainLogEntity> = emptyList(),
        prescriptions: List<MedicalPrescriptionEntity> = emptyList(),
        medicalCases: List<MedicalCaseEntity> = emptyList(),
        allergies: List<AllergyRecordEntity> = emptyList(),
        allExercises: List<ExerciseEntity> = emptyList(),
        exerciseGoalsKg: Map<Long, Double> = emptyMap(),
        trainingCycleConfig: TrainingCycleConfig = TrainingCycleConfig(),
        preferredFormula: OneRmFormula = OneRmFormula.EPLEY,
        defaultBodyWeightKg: Double = 80.0,
        bedtimeMinutesOfDay: Int = 0,
        caffeineHalfLifeHours: Double = 5.0,
        caffeineSleepThresholdMg: Int = 50,
        liveHr: LiveDaytimeHrContext? = null,
        foodLogs: List<FoodLogEntity> = emptyList(),
        nutritionGoalMode: NutritionGoalMode = NutritionGoalMode.MAINTAIN,
        targetKcal: Int = 2400,
        targetProteinG: Int = 180,
        targetWeeklyWeightDeltaKg: Double = 0.0,
        isMale: Boolean = true,
        periodDays: Int = HolisticPeriod.DAYS_7.days,
        now: Instant = Instant.now(),
        zoneId: ZoneId = ZoneId.systemDefault()
    ): HolisticHealthSnapshot {
        val safeDays = periodDays.coerceIn(7, 90)
        val endDate = StackDayClock.logicalDateFor(now, zoneId)
        val startDate = endDate.minusDays((safeDays - 1).toLong())
        val (periodStartInstant, _) = StackDayClock.windowForLogicalDate(startDate, zoneId)

        val validWorkouts = completedWorkouts
            .filter { !it.workout.isInProgress && !it.workout.excludedFromStats && it.workout.deletedAt == null }
            .sortedBy { it.workout.startedAt }
        val cleanVitals = vitals.filter { it.deletedAt == null }.sortedBy { it.date }
        val cleanWeights = bodyWeights.filter { it.deletedAt == null && !it.flaggedOutlier }.sortedBy { it.date }
        val cleanStack = supplementStack.filter { it.item.deletedAt == null }
        val cleanLogs = supplementLogs.filter { it.deletedAt == null }
        val cleanPain = painLogs.filter { it.deletedAt == null }
        val cleanEvents = healthEvents.filter { it.deletedAt == null }
        val cleanRx = prescriptions.filter {
            it.deletedAt == null && (it.endDate == null || !it.endDate.isBefore(endDate))
        }
        val cleanCases = medicalCases.filter { it.deletedAt == null }
        val cleanAllergies = allergies.filter { it.deletedAt == null }

        val activeIllness = cleanEvents.any {
            it.type == HealthEventType.ILLNESS && (it.endDate == null || !it.endDate.isBefore(endDate))
        }
        val sleepVitals = buildSleepVitalsPillar(
            cleanVitals = cleanVitals,
            startDate = startDate,
            endDate = endDate,
            activeIllness = activeIllness,
            liveHr = liveHr,
            zoneId = zoneId
        )

        val effectiveWeightKg = scaleReadings.entries.maxByOrNull { it.key }?.value?.weightKg
            ?: cleanWeights.lastOrNull()?.kg
            ?: defaultBodyWeightKg

        val training = buildTrainingPillar(
            validWorkouts = validWorkouts,
            periodStartInstant = periodStartInstant,
            now = now,
            safeDays = safeDays,
            endDate = endDate,
            cleanWeights = cleanWeights,
            defaultBodyWeightKg = effectiveWeightKg,
            allExercises = allExercises,
            exerciseGoalsKg = exerciseGoalsKg,
            trainingCycleConfig = trainingCycleConfig,
            preferredFormula = preferredFormula,
            readinessScore = sleepVitals.readinessScore,
            avgSleep3dMinutes = cleanVitals.takeLast(3).mapNotNull { it.sleepMinutes?.toDouble() }.takeIf { it.isNotEmpty() }?.average(),
            highPainCount = cleanPain.count { !it.loggedAt.isBefore(now.minusSeconds(72L * 3600L)) && it.painLevel1To10 >= 5 },
            zoneId = zoneId
        )

        val bodyComp = buildBodyCompPillar(
            scaleReadings = scaleReadings,
            cleanWeights = cleanWeights,
            validWorkouts = validWorkouts,
            endDate = endDate,
            preferredFormula = preferredFormula,
            defaultBodyWeightKg = defaultBodyWeightKg,
            zoneId = zoneId
        )

        val workoutDates = validWorkouts.map { StackDayClock.logicalDateFor(it.workout.startedAt, zoneId) }.toSet()
        val stack = buildStackPillar(
            cleanStack = cleanStack,
            cleanLogs = cleanLogs,
            foodLogs = foodLogs,
            workoutDates = workoutDates,
            cleanVitals = cleanVitals,
            startDate = startDate,
            endDate = endDate,
            bedtimeMinutesOfDay = bedtimeMinutesOfDay,
            caffeineHalfLifeHours = caffeineHalfLifeHours,
            caffeineSleepThresholdMg = caffeineSleepThresholdMg,
            zoneId = zoneId
        )

        val labsMedical = buildLabsMedicalPillar(
            labReports = labReports,
            cleanEvents = cleanEvents,
            cleanPain = cleanPain,
            cleanRx = cleanRx,
            cleanCases = cleanCases,
            cleanAllergies = cleanAllergies,
            endDate = endDate,
            now = now,
            isMale = isMale
        )

        val nutrition = buildNutritionPillar(
            foodLogs = foodLogs,
            cleanStack = cleanStack,
            cleanLogs = cleanLogs,
            cleanVitals = cleanVitals,
            scaleReadings = scaleReadings,
            cleanWeights = cleanWeights,
            latestWeightKg = bodyComp.latestWeightKg ?: effectiveWeightKg,
            latestLbmKg = bodyComp.latestLbmKg,
            nutritionGoalMode = nutritionGoalMode,
            targetKcal = targetKcal,
            targetProteinG = targetProteinG,
            targetWeeklyWeightDeltaKg = targetWeeklyWeightDeltaKg,
            bedtimeMinutesOfDay = bedtimeMinutesOfDay,
            startDate = startDate,
            endDate = endDate,
            zoneId = zoneId
        )

        return HolisticHealthSnapshot(
            periodDays = safeDays,
            startDate = startDate,
            endDate = endDate,
            training = training,
            sleepVitals = sleepVitals,
            bodyComp = bodyComp,
            stack = stack,
            labsMedical = labsMedical,
            nutrition = nutrition,
            rawStackForSafety = cleanStack,
            rawPrescriptionsForSafety = cleanRx,
            rawAllergiesForSafety = cleanAllergies,
            bedtimeMinutesOfDay = bedtimeMinutesOfDay
        )
    }

    private fun buildTrainingPillar(
        validWorkouts: List<WorkoutFull>,
        periodStartInstant: Instant,
        now: Instant,
        safeDays: Int,
        endDate: LocalDate,
        cleanWeights: List<BodyWeightEntity>,
        defaultBodyWeightKg: Double,
        allExercises: List<ExerciseEntity>,
        exerciseGoalsKg: Map<Long, Double>,
        trainingCycleConfig: TrainingCycleConfig,
        preferredFormula: OneRmFormula,
        readinessScore: Int?,
        avgSleep3dMinutes: Double?,
        highPainCount: Int,
        zoneId: ZoneId
    ): TrainingPillarSnapshot {
        val periodWorkouts = validWorkouts.filter {
            !it.workout.startedAt.isBefore(periodStartInstant) && !it.workout.startedAt.isAfter(now)
        }
        val scaleFactor = safeDays / 7.0
        val effSetsMap = RecoveryMuscleGroup.entries.associateWith { 0.0 }.toMutableMap()
        val tonnageMap = RecoveryMuscleGroup.entries.associateWith { 0.0 }.toMutableMap()

        var totalTonnage = 0.0
        var totalWorkSets = 0
        var totalDurationMin = 0

        for (wf in periodWorkouts) {
            val durMin = wf.metrics?.durationSec?.div(60)
                ?: wf.workout.endedAt?.let { Duration.between(wf.workout.startedAt, it).toMinutes().toInt() }
                ?: 45
            totalDurationMin += durMin.coerceAtLeast(1)

            for (we in wf.exercises) {
                val ex = we.exercise
                if (ex.type == ExerciseType.CARDIO || ex.primaryMuscle == Muscle.CARDIO) continue
                val countedSets = we.sets.filter {
                    it.setType != SetType.WARMUP && WorkoutSetFilter.isCompletedForStats(wf.workout, it)
                }
                if (countedSets.isEmpty()) continue
                val setCount = countedSets.size
                totalWorkSets += setCount
                val vol = countedSets.sumOf { (it.weightKg ?: 0.0) * (it.reps ?: 0) }
                totalTonnage += vol

                ex.primaryMuscle.toRecoveryGroup()?.let { pg ->
                    effSetsMap[pg] = (effSetsMap[pg] ?: 0.0) + setCount.toDouble()
                    tonnageMap[pg] = (tonnageMap[pg] ?: 0.0) + vol
                }
                ex.secondaryMuscles
                    .asSequence()
                    .filter { it != ex.primaryMuscle && it != Muscle.CARDIO }
                    .mapNotNull { it.toRecoveryGroup() }
                    .distinct()
                    .filter { it != ex.primaryMuscle.toRecoveryGroup() }
                    .forEach { sg ->
                        effSetsMap[sg] = (effSetsMap[sg] ?: 0.0) + setCount * 0.5
                        tonnageMap[sg] = (tonnageMap[sg] ?: 0.0) + vol * 0.45
                    }
            }
        }

        val muscleVolumes = RecoveryMuscleGroup.entries.map { grp ->
            val base = weeklyLandmarks[grp] ?: VolumeLandmark(4, 8, 14, 20)
            val mev = (base.mev * scaleFactor).roundToInt()
            val mavLow = (base.mavLow * scaleFactor).roundToInt().coerceAtLeast(mev)
            val mavHigh = (base.mavHigh * scaleFactor).roundToInt().coerceAtLeast(mavLow + 1)
            val mrv = (base.mrv * scaleFactor).roundToInt().coerceAtLeast(mavHigh + 1)
            val eff = ((effSetsMap[grp] ?: 0.0) * 10.0).roundToInt() / 10.0
            val rawStatus = when {
                eff < mev -> VolumeZoneStatus.BELOW_MEV
                eff <= mavHigh -> VolumeZoneStatus.OPTIMAL_MAV
                eff <= mrv -> VolumeZoneStatus.APPROACHING_MRV
                else -> VolumeZoneStatus.ABOVE_MRV
            }
            val plainStatus = when (rawStatus) {
                VolumeZoneStatus.BELOW_MEV -> PlainVolumeStatus.UNDER_TARGET
                VolumeZoneStatus.OPTIMAL_MAV -> PlainVolumeStatus.OPTIMAL
                VolumeZoneStatus.APPROACHING_MRV, VolumeZoneStatus.ABOVE_MRV -> PlainVolumeStatus.OVERREACHED
            }
            HolisticMuscleVolume(
                group = grp,
                effectiveSets = eff,
                plainStatus = plainStatus,
                rawStatus = rawStatus,
                mev = mev,
                mavLow = mavLow,
                mavHigh = mavHigh,
                mrv = mrv,
                tonnageKg = OneRmEngine.roundToTwoDecimals(tonnageMap[grp] ?: 0.0)
            )
        }.sortedWith(
            compareByDescending<HolisticMuscleVolume> { it.effectiveSets > 0.0 }
                .thenByDescending { it.effectiveSets }
        )

        // All-time best e1RM per exercise + 90d session trajectories + period PRs
        data class SessionPoint(
            val startedAt: Instant,
            val date: LocalDate,
            val e1rm: Double,
            val maxWeight: Double,
            val exercise: ExerciseEntity
        )

        val trendWindowStart = now.minus(90L, ChronoUnit.DAYS)
        val sessions90dByEx = mutableMapOf<Long, MutableList<SessionPoint>>()
        val allTimeBestByEx = mutableMapOf<Long, Double>()
        val prePeriodBestByEx = mutableMapOf<Long, Double>()
        val periodBestByEx = mutableMapOf<Long, SessionPoint>()
        val exCatalogMap = allExercises.associateBy { it.id }.toMutableMap()

        for (wf in validWorkouts) {
            val wDate = wf.workout.startedAt.atZone(zoneId).toLocalDate()
            val sessionBw = EffectiveLoadCalculator.resolveBodyWeightForDate(wDate, cleanWeights, defaultBodyWeightKg)
            for (we in wf.exercises) {
                val ex = we.exercise
                exCatalogMap.putIfAbsent(ex.id, ex)
                if (ex.type == ExerciseType.CARDIO) continue
                val validSets = we.sets.filter {
                    it.setType != SetType.WARMUP &&
                        WorkoutSetFilter.isCompletedForStats(wf.workout, it) &&
                        (it.reps ?: 0) in 1..OneRmEngine.MAX_REPS
                }
                if (validSets.isEmpty()) continue
                val bestE1rm = validSets.mapNotNull { s ->
                    val effW = EffectiveLoadCalculator.effectiveWeightKg(ex.type, s.weightKg, sessionBw)
                    if (effW <= 0.0) null else OneRmEngine.calculate(effW, s.reps!!, preferredFormula, s.rpe)?.e1rmKg
                }.maxOrNull() ?: continue
                val maxW = validSets.maxOf { EffectiveLoadCalculator.effectiveWeightKg(ex.type, it.weightKg, sessionBw) }

                if (bestE1rm > (allTimeBestByEx[ex.id] ?: 0.0)) {
                    allTimeBestByEx[ex.id] = bestE1rm
                }
                val point = SessionPoint(wf.workout.startedAt, wDate, bestE1rm, maxW, ex)
                if (wf.workout.startedAt.isBefore(periodStartInstant)) {
                    if (bestE1rm > (prePeriodBestByEx[ex.id] ?: 0.0)) {
                        prePeriodBestByEx[ex.id] = bestE1rm
                    }
                } else if (!wf.workout.startedAt.isAfter(now)) {
                    val prevBest = periodBestByEx[ex.id]
                    if (prevBest == null || bestE1rm > prevBest.e1rm) {
                        periodBestByEx[ex.id] = point
                    }
                }
                if (!wf.workout.startedAt.isBefore(trendWindowStart)) {
                    sessions90dByEx.getOrPut(ex.id) { mutableListOf() }.add(point)
                }
            }
        }

        val recentPrs = periodBestByEx.values.mapNotNull { pt ->
            val prior = prePeriodBestByEx[pt.exercise.id]
            if (prior == null || pt.e1rm > prior + 0.25) {
                HolisticExercisePr(
                    exerciseId = pt.exercise.id,
                    slug = pt.exercise.slug,
                    nameEn = pt.exercise.nameEn,
                    nameUk = pt.exercise.nameUk,
                    bestE1rmKg = OneRmEngine.roundToTwoDecimals(pt.e1rm),
                    maxWeightKg = OneRmEngine.roundToTwoDecimals(pt.maxWeight),
                    achievedDate = pt.date
                )
            } else null
        }.sortedByDescending { it.bestE1rmKg }.take(8)

        val progressing = mutableListOf<ExerciseTrendInsight>()
        val plateaus = mutableListOf<ExerciseTrendInsight>()
        val regressing = mutableListOf<ExerciseTrendInsight>()
        val slopes = mutableListOf<ExerciseE1rmSlope>()

        for ((exId, rawSessions) in sessions90dByEx) {
            val sessions = rawSessions.sortedBy { it.startedAt }
            if (sessions.size >= 2) {
                val first = sessions.first()
                val last = sessions.last()
                val weeksSpan = (Duration.between(first.startedAt, last.startedAt).toHours() / (24.0 * 7.0)).coerceAtLeast(1.0 / 7.0)
                val slope = ((last.e1rm - first.e1rm) / weeksSpan * 100.0).roundToInt() / 100.0
                slopes += ExerciseE1rmSlope(
                    exerciseId = exId,
                    slug = last.exercise.slug,
                    nameEn = last.exercise.nameEn,
                    nameUk = last.exercise.nameUk,
                    latestE1rmKg = OneRmEngine.roundToTwoDecimals(last.e1rm),
                    slopeKgPerWeek = slope,
                    sessionsCount = sessions.size
                )
            }
            if (sessions.size < 3) continue
            val recent = sessions.takeLast(5)
            val latest = recent.last()
            val prevWindow = recent.dropLast(1)
            val prevAvg = prevWindow.map { it.e1rm }.average().coerceAtLeast(1.0)
            val prevPeak = prevWindow.maxOf { it.e1rm }
            val deltaPct = ((latest.e1rm - prevAvg) / prevAvg) * 100.0
            val roundedDelta = (deltaPct * 10.0).roundToInt() / 10.0
            val last3 = recent.takeLast(3)
            val spread3Pct = ((last3.maxOf { it.e1rm } - last3.minOf { it.e1rm }) / last3.minOf { it.e1rm }.coerceAtLeast(1.0)) * 100.0

            val status = when {
                latest.e1rm >= prevAvg * 1.02 && (latest.e1rm - prevAvg) >= 0.5 -> ProgressionStatus.PROGRESSING
                latest.e1rm <= prevPeak * 0.965 && (prevPeak - latest.e1rm) >= 1.0 -> ProgressionStatus.REGRESSING
                last3.size >= 3 && spread3Pct <= 3.0 && latest.e1rm <= last3.first().e1rm * 1.015 -> ProgressionStatus.PLATEAU
                else -> null
            } ?: continue

            val trend = ExerciseTrendInsight(
                exerciseId = exId,
                nameEn = latest.exercise.nameEn,
                nameUk = latest.exercise.nameUk,
                latestE1rmKg = OneRmEngine.roundToTwoDecimals(latest.e1rm),
                previousAvgE1rmKg = OneRmEngine.roundToTwoDecimals(prevAvg),
                deltaPercent = roundedDelta,
                sessionsCount = sessions.size,
                status = status
            )
            when (status) {
                ProgressionStatus.PROGRESSING -> progressing += trend
                ProgressionStatus.PLATEAU -> plateaus += trend
                ProgressionStatus.REGRESSING -> regressing += trend
            }
        }

        val priorityEx = trainingCycleConfig.priorityExerciseId?.let { exCatalogMap[it] }
        val mesocycle = TrainingPeriodizationEngine.resolveMesocycleState(
            config = trainingCycleConfig,
            today = endDate,
            readinessPercent = readinessScore,
            avgSleep3dMinutes = avgSleep3dMinutes,
            highPainCount = highPainCount,
            priorityExercise = priorityEx,
            priorityGoalKg = priorityEx?.let { exerciseGoalsKg[it.id] },
            priorityCurrentE1rmKg = priorityEx?.let { allTimeBestByEx[it.id] }
        )

        val goals = exerciseGoalsKg.entries
            .filter { it.value > 0.0 }
            .mapNotNull { (exId, targetKg) ->
                val ex = exCatalogMap[exId] ?: return@mapNotNull null
                val current = allTimeBestByEx[exId]?.let { OneRmEngine.roundToTwoDecimals(it) }
                val pct = current?.let { ((it / targetKg) * 100.0).roundToInt().coerceIn(0, 100) }
                val remaining = current?.let { OneRmEngine.roundToTwoDecimals((targetKg - it).coerceAtLeast(0.0)) }
                HolisticExerciseGoal(
                    exerciseId = exId,
                    slug = ex.slug,
                    nameEn = ex.nameEn,
                    nameUk = ex.nameUk,
                    currentBestE1rmKg = current,
                    targetWeightKg = OneRmEngine.roundToTwoDecimals(targetKg),
                    progressPercent = pct,
                    remainingKg = remaining,
                    isPriorityLift = trainingCycleConfig.priorityExerciseId == exId
                )
            }
            .sortedWith(compareByDescending<HolisticExerciseGoal> { it.isPriorityLift }.thenByDescending { it.progressPercent ?: -1 })

        return TrainingPillarSnapshot(
            workoutCount = periodWorkouts.size,
            totalTonnageKg = OneRmEngine.roundToTwoDecimals(totalTonnage),
            totalWorkSets = totalWorkSets,
            avgDurationMin = if (periodWorkouts.isEmpty()) 0 else (totalDurationMin.toDouble() / periodWorkouts.size).roundToInt(),
            muscleVolumes = muscleVolumes,
            recentPrs = recentPrs,
            progressing = progressing.sortedByDescending { it.deltaPercent }.take(8),
            plateaus = plateaus.sortedByDescending { it.sessionsCount }.take(8),
            regressing = regressing.sortedBy { it.deltaPercent }.take(6),
            e1rmSlopes = slopes.sortedByDescending { abs(it.slopeKgPerWeek) }.take(12),
            mesocycle = mesocycle,
            exerciseGoals = goals
        )
    }

    private fun buildSleepVitalsPillar(
        cleanVitals: List<DailyVitalsEntity>,
        startDate: LocalDate,
        endDate: LocalDate,
        activeIllness: Boolean,
        liveHr: LiveDaytimeHrContext?,
        zoneId: ZoneId
    ): SleepVitalsPillarSnapshot {
        val periodVitals = cleanVitals.filter { !it.date.isBefore(startDate) && !it.date.isAfter(endDate) }
        val readiness = ReadinessEngine.computeReadiness(
            vitalsAsc = cleanVitals,
            hasActiveIllness = activeIllness,
            liveHr = liveHr,
            today = endDate
        )

        val avgSleepMin = periodVitals.mapNotNull { it.sleepMinutes?.toDouble() }.takeIf { it.isNotEmpty() }?.average()?.roundToInt()
        val avgNadirPct = periodVitals.mapNotNull { it.sleepHrNadirPct }.takeIf { it.isNotEmpty() }?.average()?.round3()
        val avgHrMinNight = periodVitals.mapNotNull { it.sleepHrMinNight }.takeIf { it.isNotEmpty() }?.average()?.round1()
        val avgEffPct = periodVitals.mapNotNull { it.sleepEfficiencyPct }.takeIf { it.isNotEmpty() }?.average()?.round1()
        val archRows = periodVitals.filter {
            it.sleepDeepMinutes != null && it.sleepLightMinutes != null && it.sleepRemMinutes != null
        }
        val avgDeepPct = archRows.mapNotNull { r ->
            val act = (r.sleepDeepMinutes ?: 0) + (r.sleepLightMinutes ?: 0) + (r.sleepRemMinutes ?: 0)
            if (act > 0) (r.sleepDeepMinutes ?: 0) * 100.0 / act else null
        }.takeIf { it.isNotEmpty() }?.average()?.round1()
        val avgRemPct = archRows.mapNotNull { r ->
            val act = (r.sleepDeepMinutes ?: 0) + (r.sleepLightMinutes ?: 0) + (r.sleepRemMinutes ?: 0)
            if (act > 0) (r.sleepRemMinutes ?: 0) * 100.0 / act else null
        }.takeIf { it.isNotEmpty() }?.average()?.round1()
        val avgFrag = periodVitals.mapNotNull { it.sleepFragmentCount?.toDouble() }.takeIf { it.isNotEmpty() }?.average()?.round1()

        // Bedtime regularity (standard deviation in minutes around wrapped midnight)
        val bedOffsets = periodVitals.mapNotNull { row ->
            row.sleepStartEpochMs?.let { ms ->
                val lt = Instant.ofEpochMilli(ms).atZone(zoneId).toLocalTime()
                val rawMin = lt.hour * 60 + lt.minute
                if (rawMin < 720) rawMin + 1440 else rawMin // shift post-midnight bedtimes past 24:00
            }
        }
        val bedtimeStdMin = if (bedOffsets.size >= 3) {
            val mean = bedOffsets.average()
            val variance = bedOffsets.map { (it - mean) * (it - mean) }.average()
            sqrt(variance).roundToInt()
        } else null

        val avgRhr = periodVitals.mapNotNull { it.restingHr?.toDouble() }.takeIf { it.isNotEmpty() }?.average()?.roundToInt()
        val avgResp = periodVitals.mapNotNull { it.respiratoryRateAvg }.takeIf { it.isNotEmpty() }?.average()?.round1()
        val avgSpo2 = periodVitals.mapNotNull { it.spo2Avg }.takeIf { it.isNotEmpty() }?.average()?.round1()
        val spo2MinNight = periodVitals.mapNotNull { it.spo2MinNight }.minOrNull()?.round1()
            ?: readiness.latestSpo2MinNight?.round1()
        val avgOdi3 = periodVitals.mapNotNull { it.spo2Odi3 }.takeIf { it.isNotEmpty() }?.average()?.round1()
        val avgSteps = periodVitals.mapNotNull { it.steps?.toDouble() }.takeIf { it.isNotEmpty() }?.average()?.roundToInt()

        val latestRhr = readiness.latestRhr ?: periodVitals.lastOrNull { it.restingHr != null }?.restingHr
        val rhrDelta = if (latestRhr != null && readiness.baselineRhr14d != null) {
            (latestRhr - readiness.baselineRhr14d).round1()
        } else null
        val latestResp = readiness.latestRespiratoryRate ?: periodVitals.lastOrNull { it.respiratoryRateAvg != null }?.respiratoryRateAvg
        val respDelta = if (latestResp != null && readiness.baselineRespiratoryRate14d != null) {
            (latestResp - readiness.baselineRespiratoryRate14d).round1()
        } else null
        val daytimeDelta = if (readiness.liveHrRecentCalmBpm != null && readiness.liveHrBaselineBpm != null) {
            (readiness.liveHrRecentCalmBpm - readiness.liveHrBaselineBpm).round1()
        } else null

        return SleepVitalsPillarSnapshot(
            syncedDaysCount = periodVitals.size,
            avgSleepMinutes = avgSleepMin,
            latestSleepMinutes = readiness.latestSleepMinutes ?: periodVitals.lastOrNull { it.sleepMinutes != null }?.sleepMinutes,
            sleepDebt3dMinutes = readiness.latestSleepDebt3dMinutes ?: periodVitals.lastOrNull { it.sleepDebt3dMinutes != null }?.sleepDebt3dMinutes,
            avgSleepHrNadirPct = avgNadirPct,
            latestSleepHrNadirPct = readiness.latestSleepHrNadirPct ?: periodVitals.lastOrNull { it.sleepHrNadirPct != null }?.sleepHrNadirPct,
            avgSleepHrMinNight = avgHrMinNight,
            latestSleepHrMinNight = readiness.latestSleepHrMinNight ?: periodVitals.lastOrNull { it.sleepHrMinNight != null }?.sleepHrMinNight,
            avgSleepEfficiencyPct = avgEffPct,
            latestSleepEfficiencyPct = readiness.latestSleepEfficiencyPct ?: periodVitals.lastOrNull { it.sleepEfficiencyPct != null }?.sleepEfficiencyPct,
            avgDeepPct = avgDeepPct,
            avgRemPct = avgRemPct,
            avgSleepFragmentCount = avgFrag,
            latestSleepFragmentCount = periodVitals.lastOrNull { it.sleepFragmentCount != null }?.sleepFragmentCount,
            bedtimeRegularityStdMin = bedtimeStdMin,
            latestRhr = latestRhr,
            avgRhr = avgRhr,
            baselineRhr14d = readiness.baselineRhr14d?.round1(),
            rhrDeltaVsBaseline = rhrDelta,
            daytimeHrCalmBpm = readiness.liveHrRecentCalmBpm,
            daytimeHrBaselineBpm = readiness.liveHrBaselineBpm?.round1(),
            daytimeHrDeltaBpm = daytimeDelta,
            latestRespRate = latestResp?.round1(),
            avgRespRate = avgResp,
            baselineRespRate14d = readiness.baselineRespiratoryRate14d?.round1(),
            respRateDeltaVsBaseline = respDelta,
            avgSpo2 = avgSpo2,
            spo2MinNight = spo2MinNight,
            avgOdi3 = avgOdi3,
            latestOdi3 = readiness.latestSpo2Odi3 ?: periodVitals.lastOrNull { it.spo2Odi3 != null }?.spo2Odi3,
            avgDailySteps = avgSteps,
            latestSleepStagesSource = readiness.latestSleepStagesSource ?: periodVitals.lastOrNull { it.sleepStagesSource != null }?.sleepStagesSource,
            readinessScore = readiness.score0To100,
            readinessStatus = readiness.status,
            gymDecision = readiness.gymDecision,
            gymDecisionDriversEn = readiness.gymDecisionDriversEn,
            gymDecisionDriversUk = readiness.gymDecisionDriversUk
        )
    }

    private fun buildBodyCompPillar(
        scaleReadings: Map<LocalDate, ScaleReadingSnapshot>,
        cleanWeights: List<BodyWeightEntity>,
        validWorkouts: List<WorkoutFull>,
        endDate: LocalDate,
        preferredFormula: OneRmFormula,
        defaultBodyWeightKg: Double,
        zoneId: ZoneId
    ): BodyCompPillarSnapshot {
        val sortedScales = scaleReadings.entries.sortedBy { it.key }
        val latestScaleEntry = sortedScales.lastOrNull()
        val latestBwRow = cleanWeights.lastOrNull()

        val latestDate: LocalDate? = when {
            latestScaleEntry != null && latestBwRow != null ->
                if (!latestScaleEntry.key.isBefore(latestBwRow.date)) latestScaleEntry.key else latestBwRow.date
            latestScaleEntry != null -> latestScaleEntry.key
            else -> latestBwRow?.date
        }
        val latestWeight = when {
            latestScaleEntry != null && (latestBwRow == null || !latestScaleEntry.key.isBefore(latestBwRow.date)) ->
                latestScaleEntry.value.weightKg
            latestBwRow != null -> latestBwRow.kg
            else -> null
        }
        val latestFat = latestScaleEntry?.value?.fatPercent ?: latestBwRow?.fatPercent
        val latestLbm = latestScaleEntry?.value?.leanBodyMassKg
            ?: if (latestWeight != null && latestFat != null && latestFat in 4.0..55.0) {
                (latestWeight * (1.0 - latestFat / 100.0)).round1()
            } else null

        val cutoff30d = endDate.minusDays(30)
        val baselineScale30d = sortedScales.firstOrNull { !it.key.isBefore(cutoff30d) && it.key != latestScaleEntry?.key }
            ?: sortedScales.lastOrNull { it.key.isBefore(cutoff30d) }
        val baselineBw30d = cleanWeights.firstOrNull { !it.date.isBefore(cutoff30d) && it.date != latestBwRow?.date }
            ?: cleanWeights.lastOrNull { it.date.isBefore(cutoff30d) }

        val oldWeight = baselineScale30d?.value?.weightKg ?: baselineBw30d?.kg
        val oldFat = baselineScale30d?.value?.fatPercent ?: baselineBw30d?.fatPercent
        val oldLbm = baselineScale30d?.value?.leanBodyMassKg
            ?: if (oldWeight != null && oldFat != null && oldFat in 4.0..55.0) {
                oldWeight * (1.0 - oldFat / 100.0)
            } else null

        val weightDelta = if (latestWeight != null && oldWeight != null) (latestWeight - oldWeight).round2() else null
        val lbmDelta = if (latestLbm != null && oldLbm != null) (latestLbm - oldLbm).round2() else null
        val fatDelta = if (latestFat != null && oldFat != null) (latestFat - oldFat).round2() else null

        // Relative strength over recent 90d workouts
        val denomKg = latestWeight?.takeIf { it > 20.0 }
        val denomLbm = latestLbm?.takeIf { it > 20.0 }
        val relEntries = if (denomKg != null) {
            val cutoff90 = endDate.minusDays(90).atStartOfDay(zoneId).toInstant()
            val bestByEx = mutableMapOf<Long, Pair<ExerciseEntity, Double>>()
            for (wf in validWorkouts.filter { !it.workout.startedAt.isBefore(cutoff90) }) {
                val wDate = wf.workout.startedAt.atZone(zoneId).toLocalDate()
                val sessionBw = EffectiveLoadCalculator.resolveBodyWeightForDate(wDate, cleanWeights, denomKg)
                for (we in wf.exercises) {
                    if (we.exercise.type == ExerciseType.CARDIO) continue
                    val best = we.sets
                        .filter {
                            it.setType != SetType.WARMUP &&
                                WorkoutSetFilter.isCompletedForStats(wf.workout, it) &&
                                (it.reps ?: 0) in 1..OneRmEngine.MAX_REPS
                        }
                        .mapNotNull { s ->
                            val effW = EffectiveLoadCalculator.effectiveWeightKg(we.exercise.type, s.weightKg, sessionBw)
                            if (effW <= 0.0) null else OneRmEngine.calculate(effW, s.reps!!, preferredFormula, s.rpe)?.e1rmKg
                        }
                        .maxOrNull() ?: continue
                    val prev = bestByEx[we.exercise.id]?.second ?: 0.0
                    if (best > prev) bestByEx[we.exercise.id] = we.exercise to best
                }
            }
            bestByEx.values.map { (ex, e1rm) ->
                RelativeStrengthEntry(
                    exerciseId = ex.id,
                    slug = ex.slug,
                    nameEn = ex.nameEn,
                    nameUk = ex.nameUk,
                    e1rmKg = OneRmEngine.roundToTwoDecimals(e1rm),
                    ratioPerBodyKg = (e1rm / denomKg).round2(),
                    ratioPerLbmKg = denomLbm?.let { (e1rm / it).round2() }
                )
            }.sortedByDescending { it.ratioPerBodyKg }.take(8)
        } else {
            emptyList()
        }

        val avgRelKg = relEntries.map { it.ratioPerBodyKg }.takeIf { it.isNotEmpty() }?.average()?.round2()
        val avgRelLbm = relEntries.mapNotNull { it.ratioPerLbmKg }.takeIf { it.isNotEmpty() }?.average()?.round2()

        return BodyCompPillarSnapshot(
            latestWeightKg = latestWeight?.round2(),
            latestLbmKg = latestLbm?.round2(),
            latestFatPercent = latestFat?.round1(),
            latestMeasurementDate = latestDate,
            weightDelta30dKg = weightDelta,
            lbmDelta30dKg = lbmDelta,
            fatPercentDelta30d = fatDelta,
            relativeStrengthEntries = relEntries,
            avgRelativeStrengthPerKg = avgRelKg,
            avgRelativeStrengthPerLbm = avgRelLbm
        )
    }

    private fun buildStackPillar(
        cleanStack: List<SupplementWithSchedules>,
        cleanLogs: List<SupplementLogEntity>,
        foodLogs: List<FoodLogEntity>,
        workoutDates: Set<LocalDate>,
        cleanVitals: List<DailyVitalsEntity>,
        startDate: LocalDate,
        endDate: LocalDate,
        bedtimeMinutesOfDay: Int,
        caffeineHalfLifeHours: Double,
        caffeineSleepThresholdMg: Int,
        zoneId: ZoneId
    ): StackPillarSnapshot {
        val periodDates = generateSequence(startDate) { d ->
            if (d.isBefore(endDate)) d.plusDays(1) else null
        }.toList()

        val logsInPeriod = cleanLogs.filter { log ->
            val d = StackDayClock.logicalDateFor(log.takenAt, zoneId)
            !d.isBefore(startDate) && !d.isAfter(endDate)
        }
        val logsBySuppId = logsInPeriod.groupBy { it.supplementId }
        val allLogsBySuppId = cleanLogs.groupBy { it.supplementId }
        val stackById = cleanStack.associateBy { it.item.id }

        val adherenceItems = cleanStack.map { sw ->
            val item = sw.item
            val tag = SupplementInteractionEngine.classify(item)
            val suppLogs = logsBySuppId[item.id].orEmpty()
            val logsByDay = suppLogs.groupBy { StackDayClock.logicalDateFor(it.takenAt, zoneId) }

            // Fair tracking window: in 30D/90D windows, clamp denominator to max(startDate, earliest known existence/log date)
            // so recently added supplements are not penalized for days before they existed, while 7D windows keep full 7-day accountability.
            val firstLogDate = allLogsBySuppId[item.id]
                ?.minOfOrNull { StackDayClock.logicalDateFor(it.takenAt, zoneId) }
            val createdDate = item.createdAt.takeIf { it.epochSecond > 0L }
                ?.let { StackDayClock.logicalDateFor(it, zoneId) }
                ?.takeIf { !it.isAfter(endDate) }
            val updatedDate = item.updatedAt.atZone(zoneId).toLocalDate()
                .takeIf { !it.isAfter(endDate) }
            val itemStartDate = listOfNotNull(item.cycleStartDate, firstLogDate, createdDate ?: updatedDate).minOrNull()
            val effectiveStartDate = if (periodDates.size > 7 && itemStartDate != null && itemStartDate.isAfter(startDate)) {
                itemStartDate
            } else {
                startDate
            }
            val effectivePeriodDates = periodDates.filter { !it.isBefore(effectiveStartDate) }

            val scheduledDates = effectivePeriodDates.filter { date ->
                SupplementScheduleEngine.isCycleActiveOnDate(item, date) &&
                    SupplementScheduleEngine.isScheduledForDate(sw.schedules, date, isWorkoutDay = date in workoutDates)
            }
            val scheduledDays = scheduledDates.size
            val takenScheduledDays = scheduledDates.count { logsByDay[it]?.isNotEmpty() == true }
            val anyTakenDays = logsByDay.keys.size
            val effectiveTakenDays = if (scheduledDays > 0) takenScheduledDays else anyTakenDays
            val adherencePct = if (scheduledDays > 0) {
                ((takenScheduledDays * 100.0) / scheduledDays).roundToInt().coerceIn(0, 100)
            } else if (anyTakenDays > 0) {
                100
            } else {
                0
            }

            // Consecutive missed scheduled days counting backward from endDate
            var missedStreak = 0
            for (d in scheduledDates.asReversed()) {
                if (logsByDay[d].isNullOrEmpty()) missedStreak++ else break
            }

            val totalTakenDoseRaw = suppLogs.sumOf { it.dose.coerceAtLeast(0.0) }
            val divisorDays = scheduledDays.coerceAtLeast(effectivePeriodDates.size).coerceAtLeast(1)
            val avgDailyRaw = (totalTakenDoseRaw / divisorDays).round2()
            val (normDose, normUnit) = normalizeDailyDose(avgDailyRaw, item.unit, tag)

            val lowStock = item.servingsRemaining != null &&
                item.servingsRemaining <= (item.lowStockThreshold ?: 7.0)

            SupplementAdherenceItem(
                itemId = item.id,
                nameEn = item.nameEn,
                nameUk = item.nameUk,
                category = item.category,
                tag = tag,
                isMedication = item.category == SupplementCategory.MEDICATION,
                scheduledDays = scheduledDays,
                takenDays = effectiveTakenDays,
                adherencePercent = adherencePct,
                avgDailyDoseRaw = avgDailyRaw,
                rawUnit = item.unit,
                avgDailyDoseNormalized = normDose.round2(),
                normalizedUnit = normUnit,
                missedDayStreak = missedStreak,
                isLowStock = lowStock,
                servingsRemaining = item.servingsRemaining,
                logsCountInPeriod = suppLogs.size
            )
        }

        val scheduledItems = adherenceItems.filter {
            it.scheduledDays > 0 && it.tag != IngredientTag.PROTEIN && it.category != SupplementCategory.PROTEIN
        }
        val overallAdherence = if (scheduledItems.isNotEmpty()) {
            scheduledItems.map { it.adherencePercent }.average().roundToInt()
        } else null

        // Staple map: if multiple items share a tag (e.g. 2 protein powders), aggregate their taken dose & weighted adherence
        val stapleByTag = adherenceItems
            .groupBy { it.tag }
            .mapValues { (_, list) ->
                if (list.size == 1) {
                    list.first()
                } else {
                    val primary = list.maxBy { it.logsCountInPeriod }
                    val sameUnitTotal = list
                        .filter { it.normalizedUnit == primary.normalizedUnit }
                        .sumOf { it.avgDailyDoseNormalized }
                    primary.copy(
                        adherencePercent = list.map { it.adherencePercent }.average().roundToInt(),
                        avgDailyDoseNormalized = sameUnitTotal.round2(),
                        missedDayStreak = list.minOf { it.missedDayStreak },
                        isLowStock = list.any { it.isLowStock },
                        logsCountInPeriod = list.sumOf { it.logsCountInPeriod }
                    )
                }
            }

        // Late-caffeine incidents: projected bedtime caffeine > threshold paired with that night's vitals
        val vitalsByDate = cleanVitals.associateBy { it.date }
        val normBedMin = ((bedtimeMinutesOfDay % 1440) + 1440) % 1440
        val bedLocalTime = LocalTime.of(normBedMin / 60, normBedMin % 60)

        val caffeineDoses = CaffeineHalfLifeEngine.buildUnifiedDoses(
            supplementLogs = cleanLogs,
            supplementItems = cleanStack.map { it.item },
            foodLogs = foodLogs.filter { it.deletedAt == null && it.caffeineMg > 0 },
            isUk = false
        )

        val incidents = mutableListOf<LateCaffeineIncident>()
        val lateNadirVals = mutableListOf<Double>()
        val cleanNadirVals = mutableListOf<Double>()
        val lateEffVals = mutableListOf<Double>()
        val cleanEffVals = mutableListOf<Double>()

        for (day in periodDates) {
            val dayStart = day.atStartOfDay(zoneId).toInstant()
            val dayEnd = day.plusDays(1).atStartOfDay(zoneId).toInstant()
            val dayDoses = caffeineDoses.filter { !it.takenAt.isBefore(dayStart) && it.takenAt.isBefore(dayEnd) }
            val totalDayMg = dayDoses.sumOf { it.mg }

            // Bedtime for this day: if bedLocalTime is 00:00..05:59, it's early next morning; otherwise same evening
            val bedDate = if (bedLocalTime.hour < 6) day.plusDays(1) else day
            val bedtimeInstant = LocalDateTime.of(bedDate, bedLocalTime).atZone(zoneId).toInstant()
            val projectedBedMg = CaffeineHalfLifeEngine.remainingMgAt(
                doses = caffeineDoses,
                targetTime = bedtimeInstant,
                halfLifeHours = caffeineHalfLifeHours
            )

            // Sleep row for the night following `day` is dated `day + 1` (morning wake date).
            // Never fall back to `day` (which is the previous night, before this day's caffeine!).
            val sleepRow = vitalsByDate[day.plusDays(1)]
            if (projectedBedMg > caffeineSleepThresholdMg.toDouble()) {
                incidents += LateCaffeineIncident(
                    date = day,
                    projectedBedtimeMg = projectedBedMg.round1(),
                    totalDayMg = totalDayMg,
                    sleepMinutesThatNight = sleepRow?.sleepMinutes,
                    sleepEfficiencyPctThatNight = sleepRow?.sleepEfficiencyPct,
                    sleepHrNadirPctThatNight = sleepRow?.sleepHrNadirPct
                )
                sleepRow?.sleepHrNadirPct?.let { lateNadirVals += it }
                sleepRow?.sleepEfficiencyPct?.let { lateEffVals += it }
            } else if (sleepRow != null) {
                sleepRow.sleepHrNadirPct?.let { cleanNadirVals += it }
                sleepRow.sleepEfficiencyPct?.let { cleanEffVals += it }
            }
        }

        return StackPillarSnapshot(
            items = adherenceItems,
            overallAdherencePercent = overallAdherence,
            stapleByTag = stapleByTag,
            lateCaffeineIncidents = incidents,
            lateCaffeineNightsCount = incidents.size,
            avgLateCaffeineNadirPct = lateNadirVals.takeIf { it.isNotEmpty() }?.average()?.round3(),
            avgCleanCaffeineNadirPct = cleanNadirVals.takeIf { it.isNotEmpty() }?.average()?.round3(),
            avgLateCaffeineEfficiencyPct = lateEffVals.takeIf { it.isNotEmpty() }?.average()?.round1(),
            avgCleanCaffeineEfficiencyPct = cleanEffVals.takeIf { it.isNotEmpty() }?.average()?.round1()
        )
    }

    private fun buildLabsMedicalPillar(
        labReports: List<LabReportWithMarkers>,
        cleanEvents: List<HealthEventEntity>,
        cleanPain: List<BodyPainLogEntity>,
        cleanRx: List<MedicalPrescriptionEntity>,
        cleanCases: List<MedicalCaseEntity>,
        cleanAllergies: List<AllergyRecordEntity>,
        endDate: LocalDate,
        now: Instant,
        isMale: Boolean = true
    ): LabsMedicalPillarSnapshot {
        val sortedReports = labReports
            .filter { it.report.deletedAt == null }
            .sortedByDescending { it.report.reportDate }

        val latestReportDate = sortedReports.firstOrNull()?.report?.reportDate
        val latestAgeMonths = latestReportDate?.let { ChronoUnit.MONTHS.between(it, endDate).toInt().coerceAtLeast(0) }

        // Keep the most recent measurement per canonical markerCode across all reports
        val normalizedByCode = linkedMapOf<String, NormalizedLabMarker>()
        for (rep in sortedReports) {
            val repDate = rep.report.reportDate
            val ageMonths = ChronoUnit.MONTHS.between(repDate, endDate).toInt().coerceAtLeast(0)
            for (m in rep.markers) {
                if (m.deletedAt != null) continue
                val code = m.markerCode.trim().uppercase()
                if (code in normalizedByCode) continue
                val spec = LabReferenceCatalog.findByCode(code, isMale)
                val (normVal, normUnit) = normalizeLabMarkerValue(code, m.value, m.unit, spec?.unit)
                val exactZone = LabReferenceCatalog.evaluateZone(
                    value = normVal,
                    labMin = spec?.labRefMin ?: m.labRefMin,
                    labMax = spec?.labRefMax ?: m.labRefMax,
                    optMin = spec?.athleteOptMin ?: m.athleteOptMin,
                    optMax = spec?.athleteOptMax ?: m.athleteOptMax
                )
                val status = when (exactZone) {
                    MarkerZone.BELOW_LAB, MarkerZone.BELOW_OPT -> HolisticLabStatus.BELOW_OPT
                    MarkerZone.OPTIMAL -> HolisticLabStatus.OPTIMAL
                    MarkerZone.ABOVE_OPT, MarkerZone.ABOVE_LAB -> HolisticLabStatus.ABOVE_OPT
                }
                normalizedByCode[code] = NormalizedLabMarker(
                    code = code,
                    nameEn = spec?.nameEn ?: m.markerName,
                    nameUk = spec?.nameUk ?: m.markerName,
                    panel = spec?.panel,
                    value = normVal.round2(),
                    canonicalUnit = normUnit,
                    rawValue = m.value,
                    rawUnit = m.unit,
                    status = status,
                    exactZone = exactZone,
                    reportDate = repDate,
                    isStale6m = ageMonths >= 6,
                    isStale12m = ageMonths >= 12
                )
            }
        }

        val markers = normalizedByCode.values.toList()
        val cutoff90d = endDate.minusDays(90)
        val injuries90d = cleanEvents
            .filter { it.type == HealthEventType.INJURY && !it.startDate.isBefore(cutoff90d) }
            .map {
                HolisticHealthEventSummary(
                    type = it.type,
                    startDate = it.startDate,
                    endDate = it.endDate,
                    severity = it.severity,
                    isActive = it.endDate == null || !it.endDate.isBefore(endDate)
                )
            }
        val activeIllnesses = cleanEvents
            .filter { it.type == HealthEventType.ILLNESS && (it.endDate == null || !it.endDate.isBefore(endDate)) }
            .map {
                HolisticHealthEventSummary(
                    type = it.type,
                    startDate = it.startDate,
                    endDate = it.endDate,
                    severity = it.severity,
                    isActive = true
                )
            }

        val painCutoff = now.minusSeconds(72L * 3600L)
        val activePainZones = cleanPain
            .filter { !it.loggedAt.isBefore(painCutoff) }
            .groupBy { it.bodyZone }
            .map { (zone, list) ->
                val maxLvl = list.maxOf { it.painLevel1To10 }
                HolisticPainZone(
                    bodyZone = zone,
                    maxPainLevel1To10 = maxLvl,
                    isSignificant = maxLvl >= 4,
                    latestLoggedAt = list.maxOf { it.loggedAt }
                )
            }
            .sortedByDescending { it.maxPainLevel1To10 }

        val activeMeds = cleanRx.map { rx ->
            HolisticMedicationSummary(
                medicationName = rx.medicationName,
                activeIngredient = rx.activeIngredient,
                timesPerDay = rx.timesPerDay,
                startDate = rx.startDate,
                endDate = rx.endDate
            )
        }
        val chronicCases = cleanCases
            .filter { it.status == MedicalCaseStatus.CHRONIC || it.status == MedicalCaseStatus.ACTIVE }
            .map { c ->
                HolisticMedicalCaseSummary(
                    status = c.status,
                    diagnosisCode = c.diagnosisCode,
                    startDate = c.startDate
                )
            }
        val allergySummaries = cleanAllergies.map { a ->
            HolisticAllergySummary(
                substanceName = a.substanceName,
                type = a.type,
                severity1To5 = a.severity1To5
            )
        }

        return LabsMedicalPillarSnapshot(
            latestReportDate = latestReportDate,
            reportAgeMonths = latestAgeMonths,
            isStale6m = (latestAgeMonths ?: 0) >= 6,
            isStale12m = (latestAgeMonths ?: 0) >= 12,
            markers = markers,
            outOfOptimumCount = markers.count { it.status != HolisticLabStatus.OPTIMAL },
            injuries90d = injuries90d,
            activeIllnesses = activeIllnesses,
            activePainZones = activePainZones,
            activeMedications = activeMeds,
            chronicCases = chronicCases,
            allergies = allergySummaries
        )
    }

    private fun buildNutritionPillar(
        foodLogs: List<FoodLogEntity>,
        cleanStack: List<SupplementWithSchedules>,
        cleanLogs: List<SupplementLogEntity>,
        cleanVitals: List<DailyVitalsEntity>,
        scaleReadings: Map<LocalDate, ScaleReadingSnapshot>,
        cleanWeights: List<BodyWeightEntity>,
        latestWeightKg: Double?,
        latestLbmKg: Double?,
        nutritionGoalMode: NutritionGoalMode,
        targetKcal: Int,
        targetProteinG: Int,
        targetWeeklyWeightDeltaKg: Double,
        bedtimeMinutesOfDay: Int,
        startDate: LocalDate,
        endDate: LocalDate,
        zoneId: ZoneId
    ): NutritionPillarSnapshot {
        val cleanFood = foodLogs.filter { it.deletedAt == null }
        val stackItems = cleanStack.map { it.item }
        val vitalsByDate = cleanVitals.associateBy { it.date }
        val foodByDate = cleanFood.groupBy { it.logicalDate }

        val periodDates = generateSequence(startDate) { d ->
            if (d.isBefore(endDate)) d.plusDays(1) else null
        }.toList()

        val normBedMin = ((bedtimeMinutesOfDay % 1440) + 1440) % 1440
        val bedLocalTime = LocalTime.of(normBedMin / 60, normBedMin % 60)

        val loggedKcalList = mutableListOf<Double>()
        val loggedFoodProtList = mutableListOf<Double>()
        val loggedStackProtList = mutableListOf<Double>()
        val loggedTotalProtList = mutableListOf<Double>()
        val loggedFatList = mutableListOf<Double>()
        val loggedCarbsList = mutableListOf<Double>()
        val loggedFiberList = mutableListOf<Double>()
        val dailyTotalProtMap = linkedMapOf<LocalDate, Double>()
        val dailyTotalKcalMap = linkedMapOf<LocalDate, Double>()

        val lastMealWrappedMinutes = mutableListOf<Int>()
        val lateMealIncidents = mutableListOf<LateMealIncident>()
        val lateMealNadirVals = mutableListOf<Double>()
        val earlyMealNadirVals = mutableListOf<Double>()
        val lateMealHrMinVals = mutableListOf<Double>()
        val earlyMealHrMinVals = mutableListOf<Double>()

        for (day in periodDates) {
            val dayFood = foodByDate[day].orEmpty()
            val stackContrib = StackProteinEstimator.computeForLogicalDate(
                logicalDate = day,
                items = stackItems,
                logs = cleanLogs,
                zoneId = zoneId,
                foodLogs = dayFood
            )

            val hasFood = dayFood.isNotEmpty()
            val hasStackProt = stackContrib.proteinG > 0.0
            if (hasFood || hasStackProt) {
                val foodKcal = dayFood.sumOf { it.kcal }
                val foodProt = dayFood.sumOf { it.proteinG }
                val foodFat = dayFood.sumOf { it.fatG }
                val foodCarbs = dayFood.sumOf { it.carbsG }
                val foodFiber = dayFood.sumOf { it.fiberG }
                val totalKcal = foodKcal + stackContrib.estimatedKcal
                val totalProt = foodProt + stackContrib.proteinG

                loggedKcalList += totalKcal
                loggedFoodProtList += foodProt
                loggedStackProtList += stackContrib.proteinG
                loggedTotalProtList += totalProt
                loggedFatList += foodFat
                loggedCarbsList += foodCarbs
                loggedFiberList += foodFiber
                dailyTotalProtMap[day] = totalProt.round1()
                dailyTotalKcalMap[day] = totalKcal.round1()
            }

            if (hasFood) {
                val lastMeal = dayFood.maxBy { it.loggedAt }
                val localDt = lastMeal.loggedAt.atZone(zoneId)
                val localTime = localDt.toLocalTime()
                val localMinOfDay = localTime.hour * 60 + localTime.minute
                val wrappedMin = if (localMinOfDay < 240) localMinOfDay + 1440 else localMinOfDay
                lastMealWrappedMinutes += wrappedMin

                // Sleep row for the night following `day` is dated `day + 1` (morning wake date).
                val sleepRow = vitalsByDate[day.plusDays(1)]
                val bedDate = if (bedLocalTime.hour < 6) day.plusDays(1) else day
                val fallbackBedtime = LocalDateTime.of(bedDate, bedLocalTime).atZone(zoneId).toInstant()
                val actualSleepStart = sleepRow?.sleepStartEpochMs?.let { Instant.ofEpochMilli(it) }
                    ?.takeIf { onset ->
                        val diffMin = Duration.between(lastMeal.loggedAt, onset).toMinutes()
                        diffMin in -60L..720L
                    }
                val sleepOnsetInstant = actualSleepStart ?: fallbackBedtime
                val minutesBeforeSleep = Duration.between(lastMeal.loggedAt, sleepOnsetInstant).toMinutes()
                val hoursBeforeSleep = (minutesBeforeSleep / 60.0).round1()

                val isAfter2130 = localMinOfDay >= (21 * 60 + 30) || localMinOfDay < 240
                val isWithin2_5hOfSleep = minutesBeforeSleep in -60L..150L
                val isLateMeal = isAfter2130 || isWithin2_5hOfSleep

                if (isLateMeal) {
                    val lastMealWindowStart = lastMeal.loggedAt.minusSeconds(30 * 60L)
                    val lastMealKcal = dayFood
                        .filter { !it.loggedAt.isBefore(lastMealWindowStart) }
                        .sumOf { it.kcal }
                        .round1()
                    lateMealIncidents += LateMealIncident(
                        date = day,
                        lastMealTimeLocal = String.format(java.util.Locale.US, "%02d:%02d", localTime.hour, localTime.minute),
                        lastMealKcal = lastMealKcal,
                        hoursBeforeBedtime = hoursBeforeSleep,
                        sleepHrNadirPctThatNight = sleepRow?.sleepHrNadirPct,
                        sleepHrMinNightThatNight = sleepRow?.sleepHrMinNight
                    )
                    sleepRow?.sleepHrNadirPct?.let { lateMealNadirVals += it }
                    sleepRow?.sleepHrMinNight?.let { lateMealHrMinVals += it }
                } else if (sleepRow != null) {
                    sleepRow.sleepHrNadirPct?.let { earlyMealNadirVals += it }
                    sleepRow.sleepHrMinNight?.let { earlyMealHrMinVals += it }
                }
            }
        }

        // Compute 14-day AdaptiveEnergyEngine TDEE & weight-trend summary ending at endDate
        val tdeeWindowStart = endDate.minusDays(13)
        val tdeeDailyCalories = (0L..13L).map { offset ->
            val d = tdeeWindowStart.plusDays(offset)
            val dayFood = foodByDate[d].orEmpty()
            val foodKcal = dayFood.sumOf { it.kcal }
            val stackContrib = StackProteinEstimator.computeForLogicalDate(
                logicalDate = d,
                items = stackItems,
                logs = cleanLogs,
                zoneId = zoneId,
                foodLogs = dayFood
            )
            DailyCaloriePoint(date = d, totalKcal = foodKcal + stackContrib.estimatedKcal)
        }
        val tdeeWeightStart = endDate.minusDays((AdaptiveEnergyEngine.EXTENDED_WEIGHT_LOOKBACK_DAYS - 1).toLong())
        val bwMap = cleanWeights
            .filter { !it.date.isBefore(tdeeWeightStart) && !it.date.isAfter(endDate) }
            .associate { it.date to it.kg }
        val scaleMap14d = scaleReadings
            .filterKeys { d -> !d.isBefore(tdeeWeightStart) && !d.isAfter(endDate) }
            .mapValues { (_, snap) -> snap.weightKg }
        val weightPoints = (bwMap.keys + scaleMap14d.keys).distinct().sorted().mapNotNull { d ->
            val kg = scaleMap14d[d] ?: bwMap[d] ?: return@mapNotNull null
            DailyWeightPoint(date = d, weightKg = kg)
        }
        val adaptiveEnergy = if (cleanFood.isNotEmpty() || tdeeDailyCalories.any { it.totalKcal > 0.0 }) {
            AdaptiveEnergyEngine.evaluate(
                weights = weightPoints,
                dailyCalories = tdeeDailyCalories,
                goalMode = nutritionGoalMode,
                currentTargetKcal = targetKcal.coerceAtLeast(1000),
                targetWeeklyWeightDeltaKg = targetWeeklyWeightDeltaKg,
                referenceDate = endDate
            )
        } else null

        val avgKcal = loggedKcalList.takeIf { it.isNotEmpty() }?.average()?.round1()
        val avgFoodProt = loggedFoodProtList.takeIf { it.isNotEmpty() }?.average()?.round1()
        val avgStackProt = loggedStackProtList.takeIf { it.isNotEmpty() }?.average()?.round1()
        val avgTotalProt = loggedTotalProtList.takeIf { it.isNotEmpty() }?.average()?.round1()
        val avgFat = loggedFatList.takeIf { it.isNotEmpty() }?.average()?.round1()
        val avgCarbs = loggedCarbsList.takeIf { it.isNotEmpty() }?.average()?.round1()
        val avgFiber = loggedFiberList.takeIf { it.isNotEmpty() }?.average()?.round1()

        val protPerKgBw = if (avgTotalProt != null && latestWeightKg != null && latestWeightKg > 20.0) {
            (avgTotalProt / latestWeightKg).round2()
        } else null
        val protPerKgLbm = if (avgTotalProt != null && latestLbmKg != null && latestLbmKg > 20.0) {
            (avgTotalProt / latestLbmKg).round2()
        } else null

        val safeTargetKcal = targetKcal.coerceAtLeast(1000)
        val safeTargetProt = targetProteinG.coerceAtLeast(30)
        val calAdherencePct = avgKcal?.let { ((it / safeTargetKcal) * 100.0).roundToInt() }
        val calDelta = avgKcal?.let { (it - safeTargetKcal).roundToInt() }
        val protAdherencePct = avgTotalProt?.let { ((it / safeTargetProt) * 100.0).roundToInt() }

        val avgLastMealWrapped = lastMealWrappedMinutes.takeIf { it.isNotEmpty() }?.average()?.roundToInt()
        val avgLastMealNorm = avgLastMealWrapped?.let { ((it % 1440) + 1440) % 1440 }
        val avgLastMealStr = avgLastMealNorm?.let {
            String.format(java.util.Locale.US, "%02d:%02d", it / 60, it % 60)
        }

        return NutritionPillarSnapshot(
            loggedDaysCount = loggedKcalList.size,
            validCalorieDaysCount = loggedKcalList.count { it >= AdaptiveEnergyEngine.MIN_VALID_DAILY_KCAL },
            avgDailyKcal = avgKcal,
            avgDailyFoodProteinG = avgFoodProt,
            avgDailyStackProteinG = avgStackProt,
            avgDailyTotalProteinG = avgTotalProt,
            proteinGPerKgBodyWeight = protPerKgBw,
            proteinGPerKgLbm = protPerKgLbm,
            avgDailyFatG = avgFat,
            avgDailyCarbsG = avgCarbs,
            avgDailyFiberG = avgFiber,
            targetKcal = safeTargetKcal,
            targetProteinG = safeTargetProt,
            calorieAdherencePercent = calAdherencePct,
            calorieDeltaVsTargetKcal = calDelta,
            proteinAdherencePercent = protAdherencePct,
            adaptiveEnergy = adaptiveEnergy,
            lateMealNightsCount = lateMealIncidents.size,
            lateMealIncidents = lateMealIncidents,
            avgLastMealMinutesOfDay = avgLastMealNorm,
            avgLastMealTimeLocal = avgLastMealStr,
            avgLateMealNadirPct = lateMealNadirVals.takeIf { it.isNotEmpty() }?.average()?.round3(),
            avgEarlyMealNadirPct = earlyMealNadirVals.takeIf { it.isNotEmpty() }?.average()?.round3(),
            avgLateMealHrMinNight = lateMealHrMinVals.takeIf { it.isNotEmpty() }?.average()?.round1(),
            avgEarlyMealHrMinNight = earlyMealHrMinVals.takeIf { it.isNotEmpty() }?.average()?.round1(),
            dailyTotalProteinByDate = dailyTotalProtMap,
            dailyTotalKcalByDate = dailyTotalKcalMap
        )
    }

    internal fun normalizeDailyDose(
        avgDailyRaw: Double,
        unit: SupplementUnit,
        tag: IngredientTag
    ): Pair<Double, NormalizedDoseUnit> {
        return when (unit) {
            SupplementUnit.G -> avgDailyRaw to NormalizedDoseUnit.G
            SupplementUnit.MG -> {
                if (tag in setOf(IngredientTag.PROTEIN, IngredientTag.CREATINE, IngredientTag.COLLAGEN, IngredientTag.GLYCINE, IngredientTag.CITRULLINE, IngredientTag.OMEGA_3)) {
                    (avgDailyRaw / 1000.0) to NormalizedDoseUnit.G
                } else {
                    avgDailyRaw to NormalizedDoseUnit.MG
                }
            }
            SupplementUnit.MCG -> avgDailyRaw to NormalizedDoseUnit.MCG
            SupplementUnit.IU -> avgDailyRaw to NormalizedDoseUnit.IU
            SupplementUnit.ML -> avgDailyRaw to NormalizedDoseUnit.ML
            SupplementUnit.SCOOP -> when (tag) {
                IngredientTag.PROTEIN -> (avgDailyRaw * 25.0) to NormalizedDoseUnit.G
                IngredientTag.CREATINE -> (avgDailyRaw * 5.0) to NormalizedDoseUnit.G
                IngredientTag.COLLAGEN -> (avgDailyRaw * 10.0) to NormalizedDoseUnit.G
                else -> avgDailyRaw to NormalizedDoseUnit.COUNT
            }
            SupplementUnit.CAPSULE -> avgDailyRaw to NormalizedDoseUnit.COUNT
        }
    }

    internal fun normalizeLabMarkerValue(
        code: String,
        value: Double,
        rawUnit: String,
        canonicalUnit: String?
    ): Pair<Double, String> {
        val targetUnit = canonicalUnit ?: rawUnit
        val u = rawUnit.trim().lowercase()
        val t = targetUnit.trim().lowercase()
        if (u == t || u.isBlank() || canonicalUnit == null) {
            return value to targetUnit
        }
        return when (code) {
            "VITAMIN_D" -> if (u.contains("nmol")) (value / 2.5) to targetUnit else value to targetUnit
            "CREATININE" -> if (u.contains("mg/dl")) (value * 88.4) to targetUnit else value to targetUnit
            "GLUCOSE" -> if (u.contains("mg/dl")) (value / 18.0182) to targetUnit else value to targetUnit
            "CHOLESTEROL_TOTAL", "LDL", "HDL", "NON_HDL" ->
                if (u.contains("mg/dl")) (value / 38.67) to targetUnit else value to targetUnit
            "TRIGLYCERIDES" -> if (u.contains("mg/dl")) (value / 88.57) to targetUnit else value to targetUnit
            "TESTOSTERONE_TOTAL" -> if (u.contains("ng/dl")) (value * 0.0347) to targetUnit else value to targetUnit
            "HEMOGLOBIN" -> if (u.contains("g/dl")) (value * 10.0) to targetUnit else value to targetUnit
            "MAGNESIUM" -> if (u.contains("mg/dl")) (value * 0.4114) to targetUnit else value to targetUnit
            "ZINC" -> if (u.contains("umol") || u.contains("µmol") || u.contains("мкмоль")) (value * 6.538) to targetUnit else value to targetUnit
            "COPPER" -> if (u.contains("umol") || u.contains("µmol") || u.contains("мкмоль")) (value * 6.355) to targetUnit else value to targetUnit
            else -> value to targetUnit
        }
    }

    private fun Double.round1(): Double = (this * 10.0).roundToInt() / 10.0
    private fun Double.round2(): Double = (this * 100.0).roundToInt() / 100.0
    private fun Double.round3(): Double = (this * 1000.0).roundToInt() / 1000.0
}
