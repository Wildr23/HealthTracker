package com.gymtracker.app.data.repo

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.gymtracker.app.data.db.CalorieTier
import com.gymtracker.app.data.db.DataSource
import com.gymtracker.app.data.db.ExerciseCatalogSeeder
import com.gymtracker.app.data.db.ExerciseEntity
import com.gymtracker.app.data.db.ExerciseType
import com.gymtracker.app.data.db.GymTrackerDatabase
import com.gymtracker.app.data.db.Muscle
import com.gymtracker.app.data.db.SetType
import com.gymtracker.app.data.db.WorkoutEntity
import com.gymtracker.app.data.db.WorkoutExerciseEntity
import com.gymtracker.app.data.db.WorkoutSetEntity
import com.gymtracker.app.data.prefs.UserPreferencesRepository
import com.gymtracker.app.ui.components.computeWorkoutMuscleBreakdown
import com.gymtracker.app.work.StackReminderScheduler
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.Instant

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class WorkoutPartialCompletionTest {

    private lateinit var context: Context
    private lateinit var db: GymTrackerDatabase
    private lateinit var repo: WorkoutRepository

    @Before
    fun setup() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, GymTrackerDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val prefsRepo = UserPreferencesRepository(context)
        val recomputer = WorkoutMetricsRecomputer(
            workoutDao = db.workoutDao(),
            metricsDao = db.metricsDao(),
            bodyWeightDao = db.bodyWeightDao(),
            prefsRepo = prefsRepo
        )
        val supplementRepo = SupplementRepository(
            database = db,
            supplementDao = db.supplementDao(),
            workoutDao = db.workoutDao(),
            reminderScheduler = StackReminderScheduler(context, db.supplementDao(), prefsRepo),
            prefsRepo = prefsRepo
        )
        repo = WorkoutRepository(
            context = context,
            database = db,
            seeder = ExerciseCatalogSeeder(context, db.exerciseDao()),
            metricsRecomputer = recomputer,
            supplementRepository = supplementRepo
        )
    }

    @After
    fun teardown() {
        db.close()
    }

    @Test
    fun `finishWorkout deletes skipped exercises and uncompleted sets so only worked muscles and tonnage count`() = runBlocking {
        val chestExId = db.exerciseDao().insertIgnore(
            ExerciseEntity(
                slug = "bench-partial",
                nameEn = "Bench Press",
                nameUk = "Жим лежачи",
                type = ExerciseType.WEIGHTED,
                primaryMuscle = Muscle.CHEST,
                secondaryMuscles = listOf(Muscle.TRICEPS),
                calorieTier = CalorieTier.TIER_2_UPPER_COMPOUND
            )
        )
        val squatExId = db.exerciseDao().insertIgnore(
            ExerciseEntity(
                slug = "squat-partial",
                nameEn = "Back Squat",
                nameUk = "Присідання",
                type = ExerciseType.WEIGHTED,
                primaryMuscle = Muscle.QUADS,
                secondaryMuscles = listOf(Muscle.GLUTES),
                calorieTier = CalorieTier.TIER_1_LOWER_COMPOUND
            )
        )

        val start = Instant.now().minusSeconds(1800)
        val wId = db.workoutDao().insertWorkout(
            WorkoutEntity(
                startedAt = start,
                title = "Full Body",
                source = DataSource.APP,
                isInProgress = true
            )
        )
        val weChest = db.workoutDao().insertWorkoutExercise(
            WorkoutExerciseEntity(workoutId = wId, exerciseId = chestExId, orderIndex = 0)
        )
        val weSquat = db.workoutDao().insertWorkoutExercise(
            WorkoutExerciseEntity(workoutId = wId, exerciseId = squatExId, orderIndex = 1)
        )

        // Chest: 2 sets completed (80x10 each = 1600 kg), 1 set uncompleted (80x10 = would inflate +800)
        db.workoutDao().insertWorkoutSets(
            listOf(
                WorkoutSetEntity(workoutExerciseId = weChest, setIndex = 0, weightKg = 80.0, reps = 10, setType = SetType.WORK, completedAt = start.plusSeconds(120)),
                WorkoutSetEntity(workoutExerciseId = weChest, setIndex = 1, weightKg = 80.0, reps = 10, setType = SetType.WORK, completedAt = start.plusSeconds(300)),
                WorkoutSetEntity(workoutExerciseId = weChest, setIndex = 2, weightKg = 80.0, reps = 10, setType = SetType.WORK, completedAt = null)
            )
        )
        // Squat: pre-filled routine placeholder, 0 sets completed!
        db.workoutDao().insertWorkoutSets(
            listOf(
                WorkoutSetEntity(workoutExerciseId = weSquat, setIndex = 0, weightKg = 120.0, reps = 8, setType = SetType.WORK, completedAt = null),
                WorkoutSetEntity(workoutExerciseId = weSquat, setIndex = 1, weightKg = 120.0, reps = 8, setType = SetType.WORK, completedAt = null)
            )
        )

        repo.finishWorkout(wId)

        val finished = db.workoutDao().getWorkoutFullOnce(wId)!!
        assertFalse(finished.workout.excludedFromStats)
        assertEquals(1, finished.exercises.size)
        assertEquals(chestExId, finished.exercises.first().exercise.id)
        assertEquals(2, finished.exercises.first().sets.size)
        assertEquals(1600.0, finished.metrics!!.volumeKg, 0.01)
        assertEquals(2, finished.metrics!!.totalSets)

        val (intensity, _) = computeWorkoutMuscleBreakdown(finished.exercises, onlyCompleted = true)
        assertTrue(Muscle.CHEST in intensity)
        assertFalse("Skipped Squat must not load QUADS", Muscle.QUADS in intensity)
        assertFalse("Skipped Squat must not load GLUTES", Muscle.GLUTES in intensity)
    }

    @Test
    fun `finishWorkout with zero completed sets cleans up all placeholders and excludes from stats`() = runBlocking {
        val exId = db.exerciseDao().insertIgnore(
            ExerciseEntity(
                slug = "curl-zero",
                nameEn = "Curl",
                nameUk = "Згинання",
                type = ExerciseType.WEIGHTED,
                primaryMuscle = Muscle.BICEPS,
                calorieTier = CalorieTier.TIER_3_ISOLATION
            )
        )
        val start = Instant.now().minusSeconds(600)
        val wId = db.workoutDao().insertWorkout(
            WorkoutEntity(
                startedAt = start,
                title = "Empty",
                source = DataSource.APP,
                isInProgress = true
            )
        )
        val weId = db.workoutDao().insertWorkoutExercise(
            WorkoutExerciseEntity(workoutId = wId, exerciseId = exId, orderIndex = 0)
        )
        db.workoutDao().insertWorkoutSets(
            listOf(
                WorkoutSetEntity(workoutExerciseId = weId, setIndex = 0, weightKg = 40.0, reps = 10, setType = SetType.WORK, completedAt = null)
            )
        )

        repo.finishWorkout(wId)

        val finished = db.workoutDao().getWorkoutFullOnce(wId)!!
        assertTrue(finished.workout.excludedFromStats)
        assertEquals(0, finished.exercises.size)
        assertEquals(0.0, finished.metrics!!.volumeKg, 0.01)
        assertEquals(0, finished.metrics!!.totalSets)
    }
}
