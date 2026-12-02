package com.gymtracker.app.domain

import com.gymtracker.app.data.db.CalorieTier
import com.gymtracker.app.data.db.ExerciseEntity
import com.gymtracker.app.data.db.ExerciseType
import com.gymtracker.app.data.db.Muscle
import com.gymtracker.app.data.db.SetType
import com.gymtracker.app.data.db.WorkoutSetEntity
import com.gymtracker.app.data.prefs.TrainingCycleConfig
import com.gymtracker.app.data.prefs.TrainingCycleFocus
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.math.round

enum class MesocyclePhase {
    RAMP_UP,
    ACCUMULATION,
    INTENSIFICATION,
    DELOAD
}

enum class TargetBadgeTag {
    PROGRESSION,
    HOLD_CONSOLIDATE,
    CNS_SPARING,
    DELOAD,
    RAMP_UP,
    INJURY_CAUTION,
    ILLNESS_BRIDGE,
    MEDICATION_GUARD,
    AVOID_SWAP
}

data class MesocycleState(
    val enabled: Boolean,
    val focus: TrainingCycleFocus,
    val weekNumber: Int,
    val totalWeeks: Int,
    val phase: MesocyclePhase,
    val isAutoDeload: Boolean,
    val autoDeloadReasonUk: String? = null,
    val autoDeloadReasonEn: String? = null,
    val priorityExerciseId: Long? = null,
    val priorityExerciseNameEn: String? = null,
    val priorityExerciseNameUk: String? = null,
    val priorityGoalKg: Double? = null,
    val priorityCurrentE1rmKg: Double? = null
)

data class ExerciseTargetRecommendation(
    val exerciseId: Long,
    val targetWeightKg: Double?,
    val targetRepsMin: Int,
    val targetRepsMax: Int,
    val targetSets: Int,
    val targetRir: Int,
    val badgeTag: TargetBadgeTag,
    val isPriorityGoalExercise: Boolean,
    val cnsTrimmedForGoal: Boolean,
    val reasonUk: String,
    val reasonEn: String,
    val safety: ExerciseSafetyAssessment? = null
)

/**
 * Jefit Elite-inspired 4-phase adaptive periodization engine with priority-goal CNS budget
 * (e.g., Bench Press 160 kg peak -> trims synergists/heavy CNS fatigue on secondary lifts),
 * double progression, real plate increments, and bodyweight load support.
 */
object TrainingPeriodizationEngine {

    fun resolveMesocycleState(
        config: TrainingCycleConfig,
        today: LocalDate,
        readinessPercent: Int?,
        avgSleep3dMinutes: Double? = null,
        highPainCount: Int = 0,
        priorityExercise: ExerciseEntity? = null,
        priorityGoalKg: Double? = null,
        priorityCurrentE1rmKg: Double? = null
    ): MesocycleState {
        val totalWeeks = config.cycleWeeks.coerceIn(4, 8)
        val startDate = config.cycleStartDateIso?.let {
            runCatching { LocalDate.parse(it) }.getOrNull()
        } ?: today
        val daysElapsed = ChronoUnit.DAYS.between(startDate, today).coerceAtLeast(0L)
        val weekNumber = ((daysElapsed / 7L).toInt() % totalWeeks) + 1

        val plannedPhase = when {
            weekNumber == 1 -> MesocyclePhase.RAMP_UP
            weekNumber >= totalWeeks -> MesocyclePhase.DELOAD
            weekNumber == totalWeeks - 1 || (totalWeeks >= 8 && weekNumber == totalWeeks - 2) -> MesocyclePhase.INTENSIFICATION
            else -> MesocyclePhase.ACCUMULATION
        }

        val autoDeloadReasonUk: String?
        val autoDeloadReasonEn: String?
        val isAutoDeload: Boolean
        when {
            readinessPercent != null && readinessPercent < 60 -> {
                isAutoDeload = true
                autoDeloadReasonUk = "Авто-делоад: низька готовність ($readinessPercent%)"
                autoDeloadReasonEn = "Auto-deload: low readiness ($readinessPercent%)"
            }
            avgSleep3dMinutes != null && avgSleep3dMinutes < 330.0 -> {
                isAutoDeload = true
                autoDeloadReasonUk = "Авто-делоад: накопичений недосип (<5.5 год)"
                autoDeloadReasonEn = "Auto-deload: accumulated sleep debt (<5.5h)"
            }
            highPainCount >= 2 -> {
                isAutoDeload = true
                autoDeloadReasonUk = "Авто-делоад: кілька активних зон болю"
                autoDeloadReasonEn = "Auto-deload: multiple active pain zones"
            }
            else -> {
                isAutoDeload = false
                autoDeloadReasonUk = null
                autoDeloadReasonEn = null
            }
        }

        val effectivePhase = if (isAutoDeload) MesocyclePhase.DELOAD else plannedPhase

        return MesocycleState(
            enabled = config.enabled,
            focus = config.focus,
            weekNumber = weekNumber,
            totalWeeks = totalWeeks,
            phase = effectivePhase,
            isAutoDeload = isAutoDeload,
            autoDeloadReasonUk = autoDeloadReasonUk,
            autoDeloadReasonEn = autoDeloadReasonEn,
            priorityExerciseId = config.priorityExerciseId,
            priorityExerciseNameEn = priorityExercise?.nameEn,
            priorityExerciseNameUk = priorityExercise?.nameUk,
            priorityGoalKg = priorityGoalKg,
            priorityCurrentE1rmKg = priorityCurrentE1rmKg
        )
    }

    fun computeExerciseTarget(
        exercise: ExerciseEntity,
        plannedSetsCount: Int,
        lastSessionWorkSets: List<WorkoutSetEntity>,
        bestE1rmKg: Double?,
        userBodyWeightKg: Double,
        mesocycle: MesocycleState,
        priorityExercise: ExerciseEntity?,
        readinessPercent: Int?,
        safety: ExerciseSafetyAssessment? = null
    ): ExerciseTargetRecommendation {
        val baseSets = plannedSetsCount.coerceAtLeast(1)
        val isPriority = mesocycle.priorityExerciseId != null && exercise.id == mesocycle.priorityExerciseId

        // Determine base rep range & RIR from focus + phase
        val (baseRepMin, baseRepMax, baseRir) = when {
            isPriority && mesocycle.phase == MesocyclePhase.INTENSIFICATION -> Triple(3, 5, 1)
            isPriority && mesocycle.focus == TrainingCycleFocus.STRENGTH_PEAK -> Triple(4, 6, 1)
            mesocycle.focus == TrainingCycleFocus.STRENGTH_PEAK -> Triple(5, 8, 2)
            mesocycle.focus == TrainingCycleFocus.HYPERTROPHY -> Triple(8, 12, 1)
            mesocycle.focus == TrainingCycleFocus.RECOMP_CUT -> Triple(8, 12, 2)
            else -> Triple(8, 12, 2)
        }

        // Check CNS budget trimming for non-priority exercises when a priority goal is active
        val priorityMuscles = priorityExercise?.let { setOf(it.primaryMuscle) + it.secondaryMuscles }.orEmpty()
        val exMuscles = setOf(exercise.primaryMuscle) + exercise.secondaryMuscles
        val isSynergistOrHeavyCns = !isPriority && priorityExercise != null && (
            exMuscles.any { it in priorityMuscles } ||
                exercise.calorieTier == CalorieTier.TIER_1_LOWER_COMPOUND ||
                exercise.calorieTier == CalorieTier.TIER_2_UPPER_COMPOUND
            )
        val shouldTrimForCns = mesocycle.enabled &&
            isSynergistOrHeavyCns &&
            (mesocycle.focus == TrainingCycleFocus.STRENGTH_PEAK || mesocycle.priorityGoalKg != null) &&
            (mesocycle.phase == MesocyclePhase.INTENSIFICATION || (readinessPercent != null && readinessPercent < 80))

        // Base working weight from last session (or e1RM estimate)
        val workSets = lastSessionWorkSets.filter { it.setType != SetType.WARMUP && (it.reps ?: 0) > 0 }
        val prevTopWeight = workSets.mapNotNull { it.weightKg }.maxOrNull()
        val prevMinReps = workSets.mapNotNull { it.reps }.minOrNull()
        val prevAvgReps = workSets.mapNotNull { it.reps }.takeIf { it.isNotEmpty() }?.average()
        val stepKg = if (exercise.calorieTier == CalorieTier.TIER_3_ISOLATION) 1.25 else 2.5

        var targetWeight: Double? = when {
            exercise.type == ExerciseType.CARDIO -> null
            exercise.type == ExerciseType.BODYWEIGHT -> (prevTopWeight ?: 0.0).coerceAtLeast(0.0)
            prevTopWeight != null && prevTopWeight > 0.0 -> prevTopWeight
            bestE1rmKg != null && bestE1rmKg > 0.0 -> roundToStep(bestE1rmKg * 0.76, stepKg)
            else -> null
        }

        var repMin = baseRepMin
        var repMax = baseRepMax
        var targetSets = baseSets
        var targetRir = baseRir
        var badge = TargetBadgeTag.HOLD_CONSOLIDATE
        var reasonUk: String
        var reasonEn: String

        when {
            mesocycle.phase == MesocyclePhase.DELOAD && mesocycle.enabled -> {
                targetWeight = targetWeight?.let { scaleWeight(exercise.type, it, 0.82, stepKg) }
                targetSets = (baseSets - 1).coerceAtLeast(2)
                targetRir = 3
                badge = TargetBadgeTag.DELOAD
                reasonUk = mesocycle.autoDeloadReasonUk ?: "Тиждень розвантаження (Т${mesocycle.weekNumber}/${mesocycle.totalWeeks}): -15–20% для відновлення ЦНС."
                reasonEn = mesocycle.autoDeloadReasonEn ?: "Deload week (W${mesocycle.weekNumber}/${mesocycle.totalWeeks}): -15–20% to clear CNS fatigue."
            }
            shouldTrimForCns -> {
                targetWeight = targetWeight?.let { scaleWeight(exercise.type, it, 0.90, stepKg) }
                targetSets = if (baseSets >= 4) baseSets - 1 else baseSets
                targetRir = 2
                badge = TargetBadgeTag.CNS_SPARING
                val goalTagUk = mesocycle.priorityExerciseNameUk?.let { n ->
                    val g = mesocycle.priorityGoalKg?.let { " ${PrEngine.formatKg(it)} кг" }.orEmpty()
                    "$n$g"
                } ?: "головної цілі"
                val goalTagEn = mesocycle.priorityExerciseNameEn?.let { n ->
                    val g = mesocycle.priorityGoalKg?.let { " ${PrEngine.formatKg(it)} kg" }.orEmpty()
                    "$n$g"
                } ?: "priority goal"
                reasonUk = "Щадний режим для ЦНС (-10%, RIR 2) під ціль: $goalTagUk."
                reasonEn = "CNS-sparing load (-10%, RIR 2) to protect recovery for $goalTagEn."
            }
            mesocycle.phase == MesocyclePhase.RAMP_UP && mesocycle.enabled -> {
                targetWeight = targetWeight?.let { scaleWeight(exercise.type, it, 0.94, stepKg) }
                targetRir = 2
                badge = TargetBadgeTag.RAMP_UP
                reasonUk = "Втягування (Т1/${mesocycle.totalWeeks}): контроль техніки, RIR 2–3."
                reasonEn = "Ramp-up (W1/${mesocycle.totalWeeks}): lock in technique at RIR 2–3."
            }
            else -> {
                // Double progression check
                val readinessReady = readinessPercent == null || readinessPercent >= 70
                val hitTopOfRange = prevMinReps != null && prevMinReps >= repMax
                val canPushWeight = hitTopOfRange && readinessReady &&
                    (safety == null || safety.level == SafetyLevel.OK)

                if (canPushWeight && exercise.type != ExerciseType.CARDIO && targetWeight != null) {
                    val bump = if (exercise.type == ExerciseType.BODYWEIGHT && targetWeight == 0.0) 2.5 else stepKg
                    targetWeight = roundToStep(targetWeight + bump, stepKg)
                    badge = TargetBadgeTag.PROGRESSION
                    reasonUk = if (isPriority && mesocycle.priorityGoalKg != null) {
                        "Подвійна прогресія +${PrEngine.formatKg(bump)} кг на шляху до ${PrEngine.formatKg(mesocycle.priorityGoalKg)} кг."
                    } else {
                        "Минулого разу закрито верх діапазону ($prevMinReps повт.) — додаємо +${PrEngine.formatKg(bump)} кг."
                    }
                    reasonEn = if (isPriority && mesocycle.priorityGoalKg != null) {
                        "Double progression +${PrEngine.formatKg(bump)} kg toward ${PrEngine.formatKg(mesocycle.priorityGoalKg)} kg goal."
                    } else {
                        "Hit top of rep range last session ($prevMinReps reps) — step up +${PrEngine.formatKg(bump)} kg."
                    }
                } else if (prevAvgReps != null && readinessReady) {
                    val nextRep = (prevAvgReps.toInt() + 1).coerceIn(repMin, repMax)
                    repMin = nextRep
                    repMax = (nextRep + 1).coerceAtMost(baseRepMax + 1)
                    badge = TargetBadgeTag.PROGRESSION
                    reasonUk = "Тримай вагу й додай +1 повторення ($repMin–$repMax повт., RIR $targetRir)."
                    reasonEn = "Keep load and push +1 rep ($repMin–$repMax reps, RIR $targetRir)."
                } else {
                    badge = TargetBadgeTag.HOLD_CONSOLIDATE
                    reasonUk = "Закріплення робочої ваги ($repMin–$repMax повт., RIR $targetRir)."
                    reasonEn = "Consolidate working load ($repMin–$repMax reps, RIR $targetRir)."
                }
            }
        }

        // Apply Health Safety Overlay (always takes precedence over aggressive progression!)
        if (safety != null && (safety.level != SafetyLevel.OK || safety.forceMinRir != null)) {
            if (safety.loadMultiplier < 1.0 && targetWeight != null) {
                targetWeight = scaleWeight(exercise.type, targetWeight, safety.loadMultiplier, stepKg)
            }
            safety.forceMinRir?.let { targetRir = maxOf(targetRir, it) }
            badge = when {
                safety.level == SafetyLevel.AVOID -> TargetBadgeTag.AVOID_SWAP
                HealthFlagKind.POST_ILLNESS_BRIDGE in safety.flags -> TargetBadgeTag.ILLNESS_BRIDGE
                HealthFlagKind.NSAID_PAIN_MASKING in safety.flags ||
                    HealthFlagKind.FLUOROQUINOLONE_TENDON in safety.flags -> TargetBadgeTag.MEDICATION_GUARD
                else -> TargetBadgeTag.INJURY_CAUTION
            }
            safety.detailUk?.let { reasonUk = it }
            safety.detailEn?.let { reasonEn = it }
        }

        return ExerciseTargetRecommendation(
            exerciseId = exercise.id,
            targetWeightKg = targetWeight,
            targetRepsMin = repMin,
            targetRepsMax = repMax,
            targetSets = targetSets,
            targetRir = targetRir,
            badgeTag = badge,
            isPriorityGoalExercise = isPriority,
            cnsTrimmedForGoal = shouldTrimForCns,
            reasonUk = reasonUk,
            reasonEn = reasonEn,
            safety = safety
        )
    }

    private fun scaleWeight(type: ExerciseType, weightKg: Double, factor: Double, stepKg: Double): Double {
        if (type == ExerciseType.BODYWEIGHT && weightKg <= 0.0) return 0.0
        return roundToStep(weightKg * factor, stepKg).coerceAtLeast(if (type == ExerciseType.BODYWEIGHT) 0.0 else stepKg)
    }

    fun roundToStep(value: Double, step: Double = 2.5): Double {
        if (value <= 0.0) return 0.0
        return round(value / step) * step
    }
}
