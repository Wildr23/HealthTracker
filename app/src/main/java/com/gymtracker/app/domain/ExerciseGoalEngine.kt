package com.gymtracker.app.domain

import com.gymtracker.app.data.db.ExerciseEntity
import com.gymtracker.app.data.prefs.ExerciseGoalConfig
import com.gymtracker.app.data.prefs.TrainingCycleConfig
import java.time.LocalDate
import kotlin.math.roundToInt

/**
 * Computed visual progress state for a single training goal.
 */
data class ExerciseGoalProgress(
    val config: ExerciseGoalConfig,
    val exerciseId: Long?,
    val currentWeightKg: Double?,
    val targetWeightKg: Double,
    val baselineWeightKg: Double?,
    val progressPercent: Int,
    val progressFraction: Float,
    val remainingKg: Double,
    val surplusKg: Double,
    val isAchieved: Boolean,
    val daysRemaining: Long?,
    val requiredKgPerWeek: Double?,
    val isOverdue: Boolean
)

/**
 * Pure domain engine for Jefit-style visual training goals:
 * - Lossless migration from legacy `exerciseGoalsKg` (id -> kg) maps to [ExerciseGoalConfig]
 * - Progress %, remaining delta, deadline & weekly pace calculation (NaN/0-safe)
 * - Single priority-lift exclusivity & automatic [TrainingCycleConfig] CNS budget sync
 */
object ExerciseGoalEngine {

    const val LEGACY_ID_PREFIX = "id_"

    fun legacyKeyForId(exerciseId: Long): String = "$LEGACY_ID_PREFIX$exerciseId"

    /**
     * Migrates legacy [legacyGoalsById] entries into [ExerciseGoalConfig] keyed by exercise slug,
     * preserving any richer metadata already present in [existingConfigsBySlug] with zero data loss.
     */
    fun migrateLegacyGoals(
        legacyGoalsById: Map<Long, Double>,
        existingConfigsBySlug: Map<String, ExerciseGoalConfig> = emptyMap(),
        exercises: List<ExerciseEntity> = emptyList(),
        priorityExerciseId: Long? = null
    ): Map<String, ExerciseGoalConfig> {
        val exById = exercises.associateBy { it.id }
        val exBySlug = exercises.associateBy { it.slug }
        val merged = linkedMapOf<String, ExerciseGoalConfig>()

        // 1. Copy existing rich configs, normalizing any temporary "id_<N>" keys to real slugs if known
        for ((rawKey, cfg) in existingConfigsBySlug) {
            if (cfg.targetWeightKg <= 0.0 || !cfg.targetWeightKg.isFinite()) continue
            val normalizedSlug = resolveCanonicalSlug(cfg.exerciseSlug.ifBlank { rawKey }, exById)
            val existing = merged[normalizedSlug]
            if (existing == null || cfg.baselineWeightKg != null || cfg.targetDateEpochDay != null || cfg.isPriorityLift) {
                merged[normalizedSlug] = cfg.copy(exerciseSlug = normalizedSlug)
            }
        }

        // 2. Migrate any legacy exerciseGoalsKg entries not yet covered
        for ((exId, targetKg) in legacyGoalsById) {
            if (targetKg <= 0.0 || !targetKg.isFinite()) continue
            val slug = exById[exId]?.slug ?: legacyKeyForId(exId)
            if (slug !in merged) {
                merged[slug] = ExerciseGoalConfig(
                    exerciseSlug = slug,
                    targetWeightKg = OneRmEngine.roundToTwoDecimals(targetKg),
                    baselineWeightKg = null,
                    targetDateEpochDay = null,
                    isPriorityLift = priorityExerciseId != null && priorityExerciseId == exId
                )
            }
        }

        // 3. Enforce single priority-lift exclusivity
        val explicitPrioritySlug = priorityExerciseId?.let { exById[it]?.slug ?: legacyKeyForId(it) }
        val prioritySlugs = merged.values.filter { it.isPriorityLift }.map { it.exerciseSlug }
        val winningPrioritySlug = when {
            prioritySlugs.size == 1 -> prioritySlugs.first()
            prioritySlugs.size > 1 -> {
                if (explicitPrioritySlug != null && explicitPrioritySlug in prioritySlugs) explicitPrioritySlug
                else prioritySlugs.first()
            }
            explicitPrioritySlug != null && explicitPrioritySlug in merged -> explicitPrioritySlug
            else -> null
        }

        return merged.mapValues { (slug, cfg) ->
            val shouldBePriority = winningPrioritySlug != null && slug == winningPrioritySlug
            val resolvedSlug = if (slug in exBySlug) slug else cfg.exerciseSlug
            cfg.copy(exerciseSlug = resolvedSlug, isPriorityLift = shouldBePriority)
        }
    }

    /**
     * Migrates raw string-keyed legacy DataStore maps (either numeric IDs or slugs) into configs
     * without requiring the exercise catalog at DataStore read time.
     */
    fun migrateRawLegacyMap(
        rawLegacyMap: Map<String, Double>,
        existingConfigs: Map<String, ExerciseGoalConfig> = emptyMap(),
        priorityExerciseId: Long? = null
    ): Map<String, ExerciseGoalConfig> {
        val merged = linkedMapOf<String, ExerciseGoalConfig>()
        existingConfigs.forEach { (k, v) ->
            if (v.targetWeightKg > 0.0 && v.targetWeightKg.isFinite()) {
                val slug = v.exerciseSlug.ifBlank { k }
                merged[slug] = v.copy(exerciseSlug = slug)
            }
        }
        rawLegacyMap.forEach { (rawKey, targetKg) ->
            if (targetKg <= 0.0 || !targetKg.isFinite()) return@forEach
            val numericId = rawKey.toLongOrNull()
            val key = if (numericId != null) legacyKeyForId(numericId) else rawKey
            val alreadyHas = key in merged || rawKey in merged
            if (!alreadyHas) {
                merged[key] = ExerciseGoalConfig(
                    exerciseSlug = key,
                    targetWeightKg = OneRmEngine.roundToTwoDecimals(targetKg),
                    baselineWeightKg = null,
                    targetDateEpochDay = null,
                    isPriorityLift = numericId != null && priorityExerciseId != null && numericId == priorityExerciseId
                )
            }
        }
        return enforceSinglePriority(merged)
    }

    /**
     * Computes Jefit-style progress %, remaining kg, and optional deadline pace safely.
     * Handles edge cases: `current == null`, `baseline == target`, `baseline > target`, and `current >= target` (>= 100%).
     */
    fun computeProgress(
        config: ExerciseGoalConfig,
        currentWeightKg: Double?,
        exerciseId: Long? = null,
        today: LocalDate = LocalDate.now()
    ): ExerciseGoalProgress {
        val target = config.targetWeightKg.takeIf { it.isFinite() && it > 0.0 } ?: 0.0
        val current = currentWeightKg?.takeIf { it.isFinite() && it >= 0.0 }
        val baseline = config.baselineWeightKg?.takeIf { it.isFinite() && it >= 0.0 }

        val isAchieved = target > 0.0 && current != null && current >= target - 0.001
        val remainingKg = when {
            target <= 0.0 -> 0.0
            current == null -> OneRmEngine.roundToTwoDecimals(target)
            isAchieved -> 0.0
            else -> OneRmEngine.roundToTwoDecimals((target - current).coerceAtLeast(0.0))
        }
        val surplusKg = if (isAchieved && current != null) {
            OneRmEngine.roundToTwoDecimals((current - target).coerceAtLeast(0.0))
        } else 0.0

        val fractionDouble: Double = when {
            target <= 0.0 || current == null -> 0.0
            isAchieved -> 1.0
            baseline != null -> {
                val span = target - baseline
                if (span > 0.001) {
                    ((current - baseline) / span).coerceIn(0.0, 1.0)
                } else {
                    // Edge case: baseline == target or baseline > target while current < target -> avoid /0 and NaN
                    (current / target).coerceIn(0.0, 0.99)
                }
            }
            else -> (current / target).coerceIn(0.0, 1.0)
        }

        val safeFraction = if (fractionDouble.isFinite()) fractionDouble.coerceIn(0.0, 1.0) else 0.0
        val progressPercent = if (isAchieved) 100 else (safeFraction * 100.0).roundToInt().coerceIn(0, 99)

        val daysRemaining = config.targetDateEpochDay?.let { it - today.toEpochDay() }
        val isOverdue = !isAchieved && daysRemaining != null && daysRemaining < 0L
        val requiredKgPerWeek = if (!isAchieved && remainingKg > 0.0 && daysRemaining != null && daysRemaining > 0L) {
            val weeks = (daysRemaining / 7.0).coerceAtLeast(1.0 / 7.0)
            OneRmEngine.roundToTwoDecimals(remainingKg / weeks)
        } else null

        return ExerciseGoalProgress(
            config = config,
            exerciseId = exerciseId,
            currentWeightKg = current?.let { OneRmEngine.roundToTwoDecimals(it) },
            targetWeightKg = OneRmEngine.roundToTwoDecimals(target),
            baselineWeightKg = baseline?.let { OneRmEngine.roundToTwoDecimals(it) },
            progressPercent = progressPercent,
            progressFraction = safeFraction.toFloat(),
            remainingKg = remainingKg,
            surplusKg = surplusKg,
            isAchieved = isAchieved,
            daysRemaining = daysRemaining,
            requiredKgPerWeek = requiredKgPerWeek,
            isOverdue = isOverdue
        )
    }

    /**
     * Saves/updates [updated] while enforcing single priority-lift exclusivity:
     * enabling `isPriorityLift = true` on [updated] clears it on all other goals.
     */
    fun applyGoalSave(
        existing: Map<String, ExerciseGoalConfig>,
        updated: ExerciseGoalConfig,
        legacyExerciseId: Long? = null
    ): Map<String, ExerciseGoalConfig> {
        val result = linkedMapOf<String, ExerciseGoalConfig>()
        val legacyKey = legacyExerciseId?.let { legacyKeyForId(it) }
        val rawIdKey = legacyExerciseId?.toString()
        for ((k, cfg) in existing) {
            if (k == updated.exerciseSlug || k == legacyKey || k == rawIdKey || cfg.exerciseSlug == updated.exerciseSlug) {
                continue
            }
            result[cfg.exerciseSlug] = if (updated.isPriorityLift && cfg.isPriorityLift) {
                cfg.copy(isPriorityLift = false)
            } else {
                cfg
            }
        }
        result[updated.exerciseSlug] = updated
        return result
    }

    fun removeGoal(
        existing: Map<String, ExerciseGoalConfig>,
        exerciseSlug: String,
        legacyExerciseId: Long? = null
    ): Map<String, ExerciseGoalConfig> {
        val legacyKey = legacyExerciseId?.let { legacyKeyForId(it) }
        val rawIdKey = legacyExerciseId?.toString()
        return existing.filterNot { (k, cfg) ->
            k == exerciseSlug || cfg.exerciseSlug == exerciseSlug ||
                (legacyKey != null && (k == legacyKey || cfg.exerciseSlug == legacyKey)) ||
                (rawIdKey != null && (k == rawIdKey || cfg.exerciseSlug == rawIdKey))
        }
    }

    /**
     * Automatically wires the priority lift from [configs] into [TrainingCycleConfig] so
     * [TrainingPeriodizationEngine] applies its CNS budget to the active priority lift.
     */
    fun syncTrainingCycleConfig(
        cycleConfig: TrainingCycleConfig,
        configs: Map<String, ExerciseGoalConfig>,
        exercisesBySlug: Map<String, ExerciseEntity>,
        today: LocalDate = LocalDate.now()
    ): TrainingCycleConfig {
        val priorityGoal = configs.values.firstOrNull { it.isPriorityLift }
        val resolvedId = priorityGoal?.let { cfg ->
            exercisesBySlug[cfg.exerciseSlug]?.id
                ?: cfg.exerciseSlug.removePrefix(LEGACY_ID_PREFIX).toLongOrNull()
        }
        return cycleConfig.copy(
            priorityExerciseId = resolvedId,
            cycleStartDateIso = cycleConfig.cycleStartDateIso ?: today.toString()
        )
    }

    fun resolveGoalForExercise(
        exercise: ExerciseEntity,
        configs: Map<String, ExerciseGoalConfig>,
        legacyGoalsKg: Map<Long, Double>,
        priorityExerciseId: Long?
    ): ExerciseGoalConfig? {
        val direct = configs[exercise.slug]
            ?: configs[legacyKeyForId(exercise.id)]
            ?: configs[exercise.id.toString()]
            ?: configs.values.firstOrNull { it.exerciseSlug == exercise.slug }
        if (direct != null) {
            return direct.copy(
                exerciseSlug = exercise.slug,
                isPriorityLift = direct.isPriorityLift || (priorityExerciseId == exercise.id && configs.values.none { it.isPriorityLift })
            )
        }
        val legacyTarget = legacyGoalsKg[exercise.id]?.takeIf { it > 0.0 } ?: return null
        return ExerciseGoalConfig(
            exerciseSlug = exercise.slug,
            targetWeightKg = OneRmEngine.roundToTwoDecimals(legacyTarget),
            baselineWeightKg = null,
            targetDateEpochDay = null,
            isPriorityLift = priorityExerciseId == exercise.id
        )
    }

    private fun resolveCanonicalSlug(raw: String, exById: Map<Long, ExerciseEntity>): String {
        if (raw.startsWith(LEGACY_ID_PREFIX)) {
            val id = raw.removePrefix(LEGACY_ID_PREFIX).toLongOrNull()
            if (id != null) return exById[id]?.slug ?: raw
        }
        val bareId = raw.toLongOrNull()
        if (bareId != null) return exById[bareId]?.slug ?: legacyKeyForId(bareId)
        return raw
    }

    private fun enforceSinglePriority(map: Map<String, ExerciseGoalConfig>): Map<String, ExerciseGoalConfig> {
        var foundPriority = false
        return map.mapValues { (_, cfg) ->
            if (cfg.isPriorityLift) {
                if (!foundPriority) {
                    foundPriority = true
                    cfg
                } else {
                    cfg.copy(isPriorityLift = false)
                }
            } else {
                cfg
            }
        }
    }
}
