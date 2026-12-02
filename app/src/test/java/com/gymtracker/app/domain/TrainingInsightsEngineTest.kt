package com.gymtracker.app.domain

import com.gymtracker.app.data.db.BodyWeightEntity
import com.gymtracker.app.data.db.CalorieTier
import com.gymtracker.app.data.db.DailyVitalsEntity
import com.gymtracker.app.data.db.DataSource
import com.gymtracker.app.data.db.ExerciseEntity
import com.gymtracker.app.data.db.ExerciseType
import com.gymtracker.app.data.db.Muscle
import com.gymtracker.app.data.db.SetType
import com.gymtracker.app.data.db.WorkoutEntity
import com.gymtracker.app.data.db.WorkoutExerciseEntity
import com.gymtracker.app.data.db.WorkoutExerciseWithSets
import com.gymtracker.app.data.db.WorkoutFull
import com.gymtracker.app.data.db.WorkoutMetricsEntity
import com.gymtracker.app.data.db.WorkoutSetEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.temporal.ChronoUnit

class TrainingInsightsEngineTest {

    private val bench = ExerciseEntity(
        id = 1L,
        slug = "bench-press",
        nameEn = "Bench Press",
        nameUk = "Жим лежачи",
        type = ExerciseType.WEIGHTED,
        primaryMuscle = Muscle.CHEST,
        secondaryMuscles = listOf(Muscle.TRICEPS, Muscle.FRONT_DELTS),
        calorieTier = CalorieTier.TIER_2_UPPER_COMPOUND
    )

    private val squat = ExerciseEntity(
        id = 2L,
        slug = "back-squat",
        nameEn = "Barbell Back Squat",
        nameUk = "Присідання",
        type = ExerciseType.WEIGHTED,
        primaryMuscle = Muscle.QUADS,
        secondaryMuscles = listOf(Muscle.GLUTES),
        calorieTier = CalorieTier.TIER_1_LOWER_COMPOUND
    )

    @Test
    fun `weekly muscle volume counts completed primary sets and 0_5 secondary sets against MEV MAV MRV`() {
        val now = Instant.now()
        val workouts = (1..2).map { idx ->
            makeWorkout(
                id = idx.toLong(),
                startedAt = now.minus(idx.toLong(), ChronoUnit.DAYS),
                exercise = bench,
                sets = listOf(
                    Triple(40.0, 10, SetType.WARMUP) to true,
                    Triple(100.0, 8, SetType.WORK) to true,
                    Triple(100.0, 8, SetType.WORK) to true,
                    Triple(100.0, 8, SetType.WORK) to true,
                    Triple(100.0, 8, SetType.WORK) to true,
                    Triple(100.0, 8, SetType.WORK) to true,
                    // Uncompleted placeholder set on APP workout must NOT count
                    Triple(100.0, 8, SetType.WORK) to false
                )
            )
        }

        val snap = TrainingInsightsEngine.analyze(
            completedWorkouts = workouts,
            periodDays = 7,
            now = now
        )

        val chest = snap.muscleVolumes.first { it.group == RecoveryMuscleGroup.CHEST }
        val triceps = snap.muscleVolumes.first { it.group == RecoveryMuscleGroup.TRICEPS }

        // 2 workouts * 5 completed work sets = 10 effective sets (MAV for chest is 10..18)
        assertEquals(10.0, chest.effectiveSets, 0.01)
        assertEquals(VolumeZoneStatus.OPTIMAL_MAV, chest.status)
        // Secondary gets 0.5x = 5.0 sets (MAV for triceps is 8..14)
        assertEquals(5.0, triceps.effectiveSets, 0.01)
        assertEquals(VolumeZoneStatus.OPTIMAL_MAV, triceps.status)
        assertEquals(8000.0, snap.totalTonnageKg, 0.01)
    }

    @Test
    fun `progression and plateau detector separates rising lifts from stagnating lifts`() {
        val now = Instant.now()
        val benchWorkouts = listOf(
            80.0 to 25L,
            85.0 to 18L,
            90.0 to 11L,
            100.0 to 4L
        ).mapIndexed { idx, (w, daysAgo) ->
            makeWorkout(
                id = 100L + idx,
                startedAt = now.minus(daysAgo, ChronoUnit.DAYS),
                exercise = bench,
                sets = listOf(Triple(w, 8, SetType.WORK) to true)
            )
        }
        val squatWorkouts = listOf(
            120.0 to 24L,
            120.0 to 16L,
            120.0 to 9L,
            120.0 to 2L
        ).mapIndexed { idx, (w, daysAgo) ->
            makeWorkout(
                id = 200L + idx,
                startedAt = now.minus(daysAgo, ChronoUnit.DAYS),
                exercise = squat,
                sets = listOf(Triple(w, 8, SetType.WORK) to true)
            )
        }

        val snap = TrainingInsightsEngine.analyze(
            completedWorkouts = benchWorkouts + squatWorkouts,
            periodDays = 30,
            now = now
        )

        assertTrue(snap.progressing.any { it.exerciseId == bench.id && it.deltaPercent > 5.0 })
        assertTrue(snap.plateaus.any { it.exerciseId == squat.id })
    }

    @Test
    fun `sleep vs performance correlation surfaces tonnage advantage on well-rested days`() {
        val now = Instant.now()
        val zone = ZoneOffset.UTC
        val workouts = mutableListOf<WorkoutFull>()
        val vitals = mutableListOf<DailyVitalsEntity>()

        // 2 good-sleep workouts (tonnage 5000 each) & 2 short-sleep workouts (tonnage 3500 each)
        val specs = listOf(
            Triple(10L, 480, 100.0), // 100 * 10 * 5 = 5000
            Triple(8L, 460, 100.0),
            Triple(5L, 330, 70.0),   // 70 * 10 * 5 = 3500
            Triple(2L, 320, 70.0)
        )
        specs.forEachIndexed { idx, (daysAgo, sleepMin, weight) ->
            val started = now.minus(daysAgo, ChronoUnit.DAYS)
            val date = started.atZone(zone).toLocalDate()
            workouts += makeWorkout(
                id = 300L + idx,
                startedAt = started,
                exercise = bench,
                sets = (1..5).map { Triple(weight, 10, SetType.WORK) to true },
                metricsTonnage = weight * 50.0,
                avgHr = if (sleepMin >= 420) 132 else 144
            )
            vitals += DailyVitalsEntity(
                date = date,
                sleepMinutes = sleepMin,
                restingHr = if (sleepMin >= 420) 56 else 64
            )
        }

        val snap = TrainingInsightsEngine.analyze(
            completedWorkouts = workouts,
            vitals = vitals,
            bodyWeights = listOf(BodyWeightEntity(date = LocalDate.now(zone), kg = 104.0, source = DataSource.APP)),
            periodDays = 30,
            now = now,
            zoneId = zone
        )

        val sleepCorr = snap.correlations.firstOrNull { it.kind == CorrelationKind.SLEEP_VS_PERFORMANCE }
        assertTrue("Expected SLEEP_VS_PERFORMANCE correlation", sleepCorr != null)
        assertEquals(CorrelationDirection.POSITIVE, sleepCorr!!.direction)
        assertTrue((sleepCorr.primaryDeltaPercent ?: 0.0) > 30.0)
        // Only 4 paired days (< 5) -> habitConnections must enforce honest small-sample guard!
        val habitLink = snap.habitConnections.firstOrNull { it.kind == HabitConnectionKind.SLEEP_NADIR_VS_STRENGTH }
        assertTrue("Expected SLEEP_NADIR_VS_STRENGTH habit link", habitLink != null)
        assertTrue("4 paired days must remain locked under <5 guard", !habitLink!!.isUnlocked)
        assertEquals(4, habitLink.pairedSamplesCount)
    }

    private fun makeWorkout(
        id: Long,
        startedAt: Instant,
        exercise: ExerciseEntity,
        sets: List<Pair<Triple<Double, Int, SetType>, Boolean>>,
        metricsTonnage: Double? = null,
        avgHr: Int? = null
    ): WorkoutFull {
        val workout = WorkoutEntity(
            id = id,
            startedAt = startedAt,
            endedAt = startedAt.plus(45, ChronoUnit.MINUTES),
            source = DataSource.APP,
            isInProgress = false
        )
        val weId = id * 10
        val we = WorkoutExerciseEntity(id = weId, workoutId = id, exerciseId = exercise.id, orderIndex = 0)
        val setEntities = sets.mapIndexed { sIdx, (spec, done) ->
            WorkoutSetEntity(
                id = weId * 10 + sIdx,
                workoutExerciseId = weId,
                setIndex = sIdx,
                weightKg = spec.first,
                reps = spec.second,
                setType = spec.third,
                completedAt = if (done) startedAt.plus((sIdx + 1) * 2L, ChronoUnit.MINUTES) else null
            )
        }
        val metrics = metricsTonnage?.let {
            WorkoutMetricsEntity(
                workoutId = id,
                avgHr = avgHr,
                volumeKg = it,
                totalSets = setEntities.size,
                totalReps = setEntities.sumOf { s -> s.reps ?: 0 },
                durationSec = 2700
            )
        }
        return WorkoutFull(workout, listOf(WorkoutExerciseWithSets(we, exercise, setEntities, null)), metrics)
    }
}
