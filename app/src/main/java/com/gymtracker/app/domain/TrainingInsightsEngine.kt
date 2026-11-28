package com.gymtracker.app.domain

import com.gymtracker.app.data.db.BodyPainLogEntity
import com.gymtracker.app.data.db.BodyWeightEntity
import com.gymtracker.app.data.db.DailyVitalsEntity
import com.gymtracker.app.data.db.ExerciseType
import com.gymtracker.app.data.db.Muscle
import com.gymtracker.app.data.db.OneRmFormula
import com.gymtracker.app.data.db.SetType
import com.gymtracker.app.data.db.SupplementCategory
import com.gymtracker.app.data.db.SupplementLogEntity
import com.gymtracker.app.data.db.SupplementWithSchedules
import com.gymtracker.app.data.db.WorkoutFull
import com.gymtracker.app.data.scale.ScaleReadingSnapshot
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit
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
    BODY_COMP_VS_STRENGTH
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
    val activePainZones: List<BodyPainLogEntity>
)

/**
 * Pure offline training analytics engine:
 * 1. Weekly/Monthly effective muscle sets vs evidence-based MEV / MAV / MRV landmarks
 * 2. Progression & >=3-session plateau detector using e1RM trends
 * 3. Cross-module correlations (Sleep/RHR <-> gym, Pre-workout/Caffeine <-> gym & sleep, Xiaomi LBM/Fat% <-> relative strength)
 * Notice: strictly excludes HRV in compliance with app sensor policy.
 */
object TrainingInsightsEngine {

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

    fun analyze(
        completedWorkouts: List<WorkoutFull>,
        vitals: List<DailyVitalsEntity> = emptyList(),
        scaleReadings: Map<LocalDate, ScaleReadingSnapshot> = emptyMap(),
        bodyWeights: List<BodyWeightEntity> = emptyList(),
        supplementLogs: List<SupplementLogEntity> = emptyList(),
        supplementStack: List<SupplementWithSchedules> = emptyList(),
        activePainLogs: List<BodyPainLogEntity> = emptyList(),
        periodDays: Int = 7,
        now: Instant = Instant.now(),
        zoneId: ZoneId = ZoneId.systemDefault()
    ): TrainingInsightsSnapshot {
        val safeDays = periodDays.coerceIn(7, 90)
        val endDate = LocalDate.now(zoneId)
        val startDate = endDate.minusDays((safeDays - 1).toLong())
        val periodStartInstant = startDate.atStartOfDay(zoneId).toInstant()

        val validWorkouts = completedWorkouts
            .filter { !it.workout.isInProgress && !it.workout.excludedFromStats && it.workout.deletedAt == null }
            .sortedBy { it.workout.startedAt }

        val periodWorkouts = validWorkouts.filter { !it.workout.startedAt.isBefore(periodStartInstant) && !it.workout.startedAt.isAfter(now) }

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

            val status = when {
                eff < mev -> VolumeZoneStatus.BELOW_MEV
                eff <= mavHigh -> VolumeZoneStatus.OPTIMAL_MAV
                eff <= mrv -> VolumeZoneStatus.APPROACHING_MRV
                else -> VolumeZoneStatus.ABOVE_MRV
            }
            MuscleVolumeInsight(
                group = grp,
                effectiveSets = eff,
                mev = mev,
                mavLow = mavLow,
                mavHigh = mavHigh,
                mrv = mrv,
                status = status,
                tonnageKg = OneRmEngine.roundToTwoDecimals(tonnageMap[grp] ?: 0.0)
            )
        }.sortedWith(
            compareByDescending<MuscleVolumeInsight> { it.effectiveSets > 0.0 }
                .thenByDescending { it.effectiveSets }
        )

        val trendWindowStart = now.minus(90L, ChronoUnit.DAYS)
        val trendWorkouts = validWorkouts.filter { !it.workout.startedAt.isBefore(trendWindowStart) }
        val (progressing, plateaus, regressing) = detectExerciseTrends(trendWorkouts)

        val correlations = computeCorrelations(
            workouts = trendWorkouts,
            vitals = vitals.filter { it.deletedAt == null },
            scaleReadings = scaleReadings,
            bodyWeights = bodyWeights.filter { it.deletedAt == null && !it.flaggedOutlier },
            supplementLogs = supplementLogs.filter { it.deletedAt == null },
            supplementStack = supplementStack,
            zoneId = zoneId
        )

        return TrainingInsightsSnapshot(
            periodDays = safeDays,
            startDate = startDate,
            endDate = endDate,
            workoutCount = periodWorkouts.size,
            totalTonnageKg = OneRmEngine.roundToTwoDecimals(totalTonnage),
            totalWorkSets = totalWorkSets,
            avgDurationMin = if (periodWorkouts.isEmpty()) 0 else (totalDurationMin.toDouble() / periodWorkouts.size).roundToInt(),
            muscleVolumes = muscleVolumes,
            progressing = progressing,
            plateaus = plateaus,
            regressing = regressing,
            correlations = correlations,
            activePainZones = activePainLogs.filter { it.deletedAt == null }.sortedByDescending { it.painLevel1To10 }
        )
    }

    private fun detectExerciseTrends(
        workouts: List<WorkoutFull>
    ): Triple<List<ExerciseTrendInsight>, List<ExerciseTrendInsight>, List<ExerciseTrendInsight>> {
        data class SessionE1rm(
            val startedAt: Instant,
            val e1rm: Double,
            val nameEn: String,
            val nameUk: String
        )

        val byExId = mutableMapOf<Long, MutableList<SessionE1rm>>()
        for (wf in workouts) {
            for (we in wf.exercises) {
                val ex = we.exercise
                if (ex.type == ExerciseType.CARDIO) continue
                val best = we.sets
                    .filter {
                        it.setType != SetType.WARMUP &&
                            WorkoutSetFilter.isCompletedForStats(wf.workout, it) &&
                            (it.reps ?: 0) in 1..OneRmEngine.MAX_REPS
                    }
                    .mapNotNull {
                        val effW = EffectiveLoadCalculator.effectiveWeightKg(ex.type, it.weightKg, 105.0)
                        if (effW <= 0.0) null else OneRmEngine.calculate(effW, it.reps!!, OneRmFormula.EPLEY, it.rpe)?.e1rmKg
                    }
                    .maxOrNull() ?: continue
                byExId.getOrPut(ex.id) { mutableListOf() }.add(
                    SessionE1rm(wf.workout.startedAt, best, ex.nameEn, ex.nameUk)
                )
            }
        }

        val progressing = mutableListOf<ExerciseTrendInsight>()
        val plateaus = mutableListOf<ExerciseTrendInsight>()
        val regressing = mutableListOf<ExerciseTrendInsight>()

        for ((exId, rawSessions) in byExId) {
            val sessions = rawSessions.sortedBy { it.startedAt }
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

            val item = ExerciseTrendInsight(
                exerciseId = exId,
                nameEn = latest.nameEn,
                nameUk = latest.nameUk,
                latestE1rmKg = OneRmEngine.roundToTwoDecimals(latest.e1rm),
                previousAvgE1rmKg = OneRmEngine.roundToTwoDecimals(prevAvg),
                deltaPercent = roundedDelta,
                sessionsCount = sessions.size,
                status = status
            )
            when (status) {
                ProgressionStatus.PROGRESSING -> progressing += item
                ProgressionStatus.PLATEAU -> plateaus += item
                ProgressionStatus.REGRESSING -> regressing += item
            }
        }

        return Triple(
            progressing.sortedByDescending { it.deltaPercent }.take(8),
            plateaus.sortedByDescending { it.sessionsCount }.take(8),
            regressing.sortedBy { it.deltaPercent }.take(6)
        )
    }

    private fun computeCorrelations(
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
