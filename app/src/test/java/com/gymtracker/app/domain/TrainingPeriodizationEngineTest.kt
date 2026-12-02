package com.gymtracker.app.domain

import com.gymtracker.app.data.db.CalorieTier
import com.gymtracker.app.data.db.ExerciseEntity
import com.gymtracker.app.data.db.ExerciseType
import com.gymtracker.app.data.db.Muscle
import com.gymtracker.app.data.db.SetType
import com.gymtracker.app.data.db.WorkoutSetEntity
import com.gymtracker.app.data.prefs.TrainingCycleConfig
import com.gymtracker.app.data.prefs.TrainingCycleFocus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class TrainingPeriodizationEngineTest {

    private val bench = ExerciseEntity(
        id = 1L,
        slug = "bench-press",
        nameEn = "Barbell Bench Press",
        nameUk = "Жим лежачи",
        type = ExerciseType.WEIGHTED,
        primaryMuscle = Muscle.CHEST,
        secondaryMuscles = listOf(Muscle.FRONT_DELTS, Muscle.TRICEPS),
        calorieTier = CalorieTier.TIER_2_UPPER_COMPOUND
    )

    private val ohp = ExerciseEntity(
        id = 2L,
        slug = "overhead-press",
        nameEn = "Overhead Press",
        nameUk = "Армійський жим",
        type = ExerciseType.WEIGHTED,
        primaryMuscle = Muscle.FRONT_DELTS,
        secondaryMuscles = listOf(Muscle.TRICEPS),
        calorieTier = CalorieTier.TIER_2_UPPER_COMPOUND
    )

    @Test
    fun `resolves 6-week mesocycle phases and triggers auto-deload on low readiness`() {
        val start = LocalDate.of(2026, 10, 1)
        val cfg = TrainingCycleConfig(
            enabled = true,
            focus = TrainingCycleFocus.STRENGTH_PEAK,
            priorityExerciseId = bench.id,
            cycleStartDateIso = start.toString(),
            cycleWeeks = 6
        )

        val w1 = TrainingPeriodizationEngine.resolveMesocycleState(cfg, start, readinessPercent = 85)
        assertEquals(MesocyclePhase.RAMP_UP, w1.phase)
        assertFalse(w1.isAutoDeload)

        val w3 = TrainingPeriodizationEngine.resolveMesocycleState(cfg, start.plusDays(15), readinessPercent = 85)
        assertEquals(MesocyclePhase.ACCUMULATION, w3.phase)

        val w5 = TrainingPeriodizationEngine.resolveMesocycleState(cfg, start.plusDays(29), readinessPercent = 85)
        assertEquals(MesocyclePhase.INTENSIFICATION, w5.phase)

        val w6 = TrainingPeriodizationEngine.resolveMesocycleState(cfg, start.plusDays(36), readinessPercent = 85)
        assertEquals(MesocyclePhase.DELOAD, w6.phase)

        val autoDeload = TrainingPeriodizationEngine.resolveMesocycleState(cfg, start.plusDays(15), readinessPercent = 52)
        assertEquals(MesocyclePhase.DELOAD, autoDeload.phase)
        assertTrue(autoDeload.isAutoDeload)
    }

    @Test
    fun `trims synergist CNS load during intensification for priority bench 160 kg goal`() {
        val start = LocalDate.of(2026, 10, 1)
        val cfg = TrainingCycleConfig(
            enabled = true,
            focus = TrainingCycleFocus.STRENGTH_PEAK,
            priorityExerciseId = bench.id,
            cycleStartDateIso = start.toString(),
            cycleWeeks = 6
        )
        val meso = TrainingPeriodizationEngine.resolveMesocycleState(
            config = cfg,
            today = start.plusDays(29), // Week 5: INTENSIFICATION
            readinessPercent = 82,
            priorityExercise = bench,
            priorityGoalKg = 160.0
        )

        val prevOhpSets = listOf(
            WorkoutSetEntity(workoutExerciseId = 10L, setIndex = 0, weightKg = 80.0, reps = 8, setType = SetType.WORK),
            WorkoutSetEntity(workoutExerciseId = 10L, setIndex = 1, weightKg = 80.0, reps = 8, setType = SetType.WORK)
        )
        val ohpRec = TrainingPeriodizationEngine.computeExerciseTarget(
            exercise = ohp,
            plannedSetsCount = 4,
            lastSessionWorkSets = prevOhpSets,
            bestE1rmKg = 101.0,
            userBodyWeightKg = 105.0,
            mesocycle = meso,
            priorityExercise = bench,
            readinessPercent = 82
        )

        assertTrue(ohpRec.cnsTrimmedForGoal)
        assertEquals(TargetBadgeTag.CNS_SPARING, ohpRec.badgeTag)
        assertEquals(72.5, ohpRec.targetWeightKg!!, 0.01) // 80 * 0.90 = 72 -> rounded to 72.5
        assertEquals(3, ohpRec.targetSets)
        assertTrue(ohpRec.reasonUk.contains("160"))
    }

    @Test
    fun `double progression bumps weight by 2_5 kg when top of rep range achieved`() {
        val start = LocalDate.of(2026, 10, 1)
        val cfg = TrainingCycleConfig(
            enabled = true,
            focus = TrainingCycleFocus.STRENGTH_PEAK,
            priorityExerciseId = bench.id,
            cycleStartDateIso = start.toString(),
            cycleWeeks = 6
        )
        val meso = TrainingPeriodizationEngine.resolveMesocycleState(
            config = cfg,
            today = start.plusDays(15), // Week 3: ACCUMULATION
            readinessPercent = 88,
            priorityExercise = bench,
            priorityGoalKg = 160.0
        )
        val prevBenchSets = listOf(
            WorkoutSetEntity(workoutExerciseId = 1L, setIndex = 0, weightKg = 130.0, reps = 6, setType = SetType.WORK),
            WorkoutSetEntity(workoutExerciseId = 1L, setIndex = 1, weightKg = 130.0, reps = 6, setType = SetType.WORK)
        )
        val rec = TrainingPeriodizationEngine.computeExerciseTarget(
            exercise = bench,
            plannedSetsCount = 4,
            lastSessionWorkSets = prevBenchSets,
            bestE1rmKg = 156.0,
            userBodyWeightKg = 105.0,
            mesocycle = meso,
            priorityExercise = bench,
            readinessPercent = 88
        )

        assertEquals(TargetBadgeTag.PROGRESSION, rec.badgeTag)
        assertEquals(132.5, rec.targetWeightKg!!, 0.01)
    }
}
