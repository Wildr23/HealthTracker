package com.gymtracker.app.domain

import com.gymtracker.app.data.db.CalorieTier
import com.gymtracker.app.data.db.ExerciseEntity
import com.gymtracker.app.data.db.ExerciseType
import com.gymtracker.app.data.db.Muscle
import com.gymtracker.app.data.db.SetType
import com.gymtracker.app.data.db.WorkoutSetEntity
import com.gymtracker.app.data.prefs.ExerciseGoalConfig
import com.gymtracker.app.data.prefs.TrainingCycleConfig
import com.gymtracker.app.data.prefs.TrainingCycleFocus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class ExerciseGoalProgressTest {

    private val bench = ExerciseEntity(
        id = 10L,
        slug = "barbell_bench_press",
        nameEn = "Barbell Bench Press",
        nameUk = "Жим штанги лежачи",
        type = ExerciseType.WEIGHTED,
        primaryMuscle = Muscle.CHEST,
        secondaryMuscles = listOf(Muscle.TRICEPS, Muscle.FRONT_DELTS),
        calorieTier = CalorieTier.TIER_2_UPPER_COMPOUND
    )

    private val squat = ExerciseEntity(
        id = 20L,
        slug = "barbell_back_squat",
        nameEn = "Barbell Back Squat",
        nameUk = "Присідання зі штангою",
        type = ExerciseType.WEIGHTED,
        primaryMuscle = Muscle.QUADS,
        secondaryMuscles = listOf(Muscle.GLUTES, Muscle.HAMSTRINGS),
        calorieTier = CalorieTier.TIER_1_LOWER_COMPOUND
    )

    private val inclinePress = ExerciseEntity(
        id = 30L,
        slug = "incline_dumbbell_press",
        nameEn = "Incline Dumbbell Press",
        nameUk = "Жим гантелей на похилій лаві",
        type = ExerciseType.WEIGHTED,
        primaryMuscle = Muscle.CHEST,
        secondaryMuscles = listOf(Muscle.FRONT_DELTS, Muscle.TRICEPS),
        calorieTier = CalorieTier.TIER_2_UPPER_COMPOUND
    )

    @Test
    fun migrateLegacyGoals_preservesAllEntriesAndPriorityWithoutLoss() {
        val legacyMap = mapOf(
            bench.id to 150.0,
            squat.id to 180.0
        )
        val existingRich = mapOf(
            bench.slug to ExerciseGoalConfig(
                exerciseSlug = bench.slug,
                targetWeightKg = 155.0,
                baselineWeightKg = 120.0,
                targetDateEpochDay = LocalDate.of(2026, 6, 1).toEpochDay(),
                isPriorityLift = true
            )
        )

        val migrated = ExerciseGoalEngine.migrateLegacyGoals(
            legacyGoalsById = legacyMap,
            existingConfigsBySlug = existingRich,
            exercises = listOf(bench, squat),
            priorityExerciseId = bench.id
        )

        assertEquals(2, migrated.size)
        // Rich existing config preserved over legacy flat target
        val benchCfg = migrated[bench.slug]!!
        assertEquals(155.0, benchCfg.targetWeightKg, 0.001)
        assertEquals(120.0, benchCfg.baselineWeightKg!!, 0.001)
        assertTrue(benchCfg.isPriorityLift)

        // Legacy squat seamlessly migrated to slug key
        val squatCfg = migrated[squat.slug]!!
        assertEquals(180.0, squatCfg.targetWeightKg, 0.001)
        assertNull(squatCfg.baselineWeightKg)
        assertFalse(squatCfg.isPriorityLift)
    }

    @Test
    fun migrateRawLegacyMap_handlesNumericIdsWithoutCatalogLosslessly() {
        val migrated = ExerciseGoalEngine.migrateRawLegacyMap(
            rawLegacyMap = mapOf("10" to 140.0, "20" to 170.0),
            existingConfigs = emptyMap(),
            priorityExerciseId = 10L
        )

        assertEquals(2, migrated.size)
        assertTrue(migrated["id_10"]!!.isPriorityLift)
        assertEquals(140.0, migrated["id_10"]!!.targetWeightKg, 0.001)
        assertFalse(migrated["id_20"]!!.isPriorityLift)
        assertEquals(170.0, migrated["id_20"]!!.targetWeightKg, 0.001)
    }

    @Test
    fun computeProgress_withoutBaselineAndWithBaseline() {
        val today = LocalDate.of(2026, 3, 1)
        val noBaseline = ExerciseGoalConfig(
            exerciseSlug = bench.slug,
            targetWeightKg = 150.0,
            targetDateEpochDay = today.plusDays(70).toEpochDay(), // 10 weeks
            isPriorityLift = true
        )
        val p1 = ExerciseGoalEngine.computeProgress(noBaseline, currentWeightKg = 140.0, exerciseId = bench.id, today = today)
        assertEquals(93, p1.progressPercent)
        assertEquals(10.0, p1.remainingKg, 0.001)
        assertFalse(p1.isAchieved)
        assertFalse(p1.isOverdue)
        assertEquals(70L, p1.daysRemaining)
        assertEquals(1.0, p1.requiredKgPerWeek!!, 0.01)

        val withBaseline = ExerciseGoalConfig(
            exerciseSlug = bench.slug,
            targetWeightKg = 150.0,
            baselineWeightKg = 100.0
        )
        val p2 = ExerciseGoalEngine.computeProgress(withBaseline, currentWeightKg = 125.0, exerciseId = bench.id, today = today)
        assertEquals(50, p2.progressPercent)
        assertEquals(25.0, p2.remainingKg, 0.001)
        assertFalse(p2.isAchieved)
    }

    @Test
    fun computeProgress_handlesBaselineEqualsTargetAndAlreadyAchievedEdgeCases() {
        val today = LocalDate.of(2026, 3, 1)
        val sameBaseline = ExerciseGoalConfig(
            exerciseSlug = bench.slug,
            targetWeightKg = 150.0,
            baselineWeightKg = 150.0
        )

        // Edge case 1: baseline == target and current < target -> no NaN or /0
        val below = ExerciseGoalEngine.computeProgress(sameBaseline, currentWeightKg = 135.0, today = today)
        assertFalse(below.isAchieved)
        assertEquals(90, below.progressPercent)
        assertEquals(15.0, below.remainingKg, 0.001)
        assertTrue(below.progressFraction.isFinite())

        // Edge case 2: baseline == target and current == target -> 100% achieved
        val exact = ExerciseGoalEngine.computeProgress(sameBaseline, currentWeightKg = 150.0, today = today)
        assertTrue(exact.isAchieved)
        assertEquals(100, exact.progressPercent)
        assertEquals(1.0f, exact.progressFraction, 0.0001f)
        assertEquals(0.0, exact.remainingKg, 0.001)

        // Edge case 3: already achieved (>= 100%, surplus > 0)
        val exceeded = ExerciseGoalEngine.computeProgress(
            ExerciseGoalConfig(exerciseSlug = bench.slug, targetWeightKg = 150.0, baselineWeightKg = 110.0),
            currentWeightKg = 162.5,
            today = today
        )
        assertTrue(exceeded.isAchieved)
        assertEquals(100, exceeded.progressPercent)
        assertEquals(1.0f, exceeded.progressFraction, 0.0001f)
        assertEquals(0.0, exceeded.remainingKg, 0.001)
        assertEquals(12.5, exceeded.surplusKg, 0.001)
    }

    @Test
    fun singlePriorityLiftExclusivity_andPeriodizationCnsBudgetSync() {
        val initial = mapOf(
            bench.slug to ExerciseGoalConfig(bench.slug, 150.0, isPriorityLift = true),
            squat.slug to ExerciseGoalConfig(squat.slug, 180.0, isPriorityLift = false)
        )

        // Enabling priority on squat automatically clears priority on bench
        val afterSwitch = ExerciseGoalEngine.applyGoalSave(
            existing = initial,
            updated = ExerciseGoalConfig(squat.slug, 190.0, isPriorityLift = true),
            legacyExerciseId = squat.id
        )
        assertFalse(afterSwitch[bench.slug]!!.isPriorityLift)
        assertTrue(afterSwitch[squat.slug]!!.isPriorityLift)
        assertEquals(1, afterSwitch.values.count { it.isPriorityLift })

        // Switch priority back to bench and verify automatic sync with TrainingPeriodizationEngine CNS budget
        val benchPriority = ExerciseGoalEngine.applyGoalSave(
            existing = afterSwitch,
            updated = ExerciseGoalConfig(bench.slug, 160.0, isPriorityLift = true),
            legacyExerciseId = bench.id
        )
        val catalogBySlug = listOf(bench, squat, inclinePress).associateBy { it.slug }
        val today = LocalDate.of(2026, 3, 15)
        val baseCycle = TrainingCycleConfig(
            enabled = true,
            focus = TrainingCycleFocus.STRENGTH_PEAK,
            priorityExerciseId = null,
            cycleStartDateIso = today.minusWeeks(4).toString(), // week 5 of 6 -> INTENSIFICATION
            cycleWeeks = 6
        )
        val syncedCycle = ExerciseGoalEngine.syncTrainingCycleConfig(
            cycleConfig = baseCycle,
            configs = benchPriority,
            exercisesBySlug = catalogBySlug,
            today = today
        )
        assertEquals(bench.id, syncedCycle.priorityExerciseId)

        val meso = TrainingPeriodizationEngine.resolveMesocycleState(
            config = syncedCycle,
            today = today,
            readinessPercent = 85,
            priorityExercise = bench,
            priorityGoalKg = benchPriority[bench.slug]!!.targetWeightKg,
            priorityCurrentE1rmKg = 145.0
        )
        assertEquals(MesocyclePhase.INTENSIFICATION, meso.phase)
        assertEquals(bench.id, meso.priorityExerciseId)

        val sampleSets = listOf(
            WorkoutSetEntity(id = 1L, workoutExerciseId = 1L, setIndex = 0, weightKg = 40.0, reps = 8, setType = SetType.WORK)
        )
        val synergistRec = TrainingPeriodizationEngine.computeExerciseTarget(
            exercise = inclinePress,
            plannedSetsCount = 4,
            lastSessionWorkSets = sampleSets,
            bestE1rmKg = 50.0,
            userBodyWeightKg = 100.0,
            mesocycle = meso,
            priorityExercise = bench,
            readinessPercent = 85
        )
        assertTrue(synergistRec.cnsTrimmedForGoal)
        assertEquals(TargetBadgeTag.CNS_SPARING, synergistRec.badgeTag)
        assertNotNull(synergistRec.targetWeightKg)
        assertTrue(synergistRec.targetWeightKg!! < 40.0)
    }
}
