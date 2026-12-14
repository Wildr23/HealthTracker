package com.gymtracker.app.data.cloud

import android.app.Application
import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.gymtracker.app.data.db.CalorieTier
import com.gymtracker.app.data.db.DataSource
import com.gymtracker.app.data.db.ExerciseEntity
import com.gymtracker.app.data.db.ExerciseType
import com.gymtracker.app.data.db.GymTrackerDatabase
import com.gymtracker.app.data.db.Muscle
import com.gymtracker.app.data.db.RoutineDayEntity
import com.gymtracker.app.data.db.RoutineDayExerciseEntity
import com.gymtracker.app.data.db.RoutineEntity
import com.gymtracker.app.data.db.SyncState
import com.gymtracker.app.data.db.WorkoutEntity
import com.gymtracker.app.data.db.WorkoutExerciseEntity
import com.gymtracker.app.data.db.WorkoutSetEntity
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.Instant

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34])
class CloudSyncSafetyTest {

    @Test
    fun `soft-delete tombstones are visible to cloud upload queries and hidden from active queries`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, GymTrackerDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val exId = db.exerciseDao().insertIgnore(
                ExerciseEntity(
                    slug = "bench_press_sync_test",
                    nameEn = "Bench Press",
                    nameUk = "Жим лежачи",
                    type = ExerciseType.WEIGHTED,
                    primaryMuscle = Muscle.CHEST,
                    calorieTier = CalorieTier.TIER_2_UPPER_COMPOUND
                )
            )
            val routineId = db.routineDao().insertRoutine(
                RoutineEntity(name = "PPL", source = DataSource.APP)
            )
            val dayId = db.routineDao().insertDay(
                RoutineDayEntity(routineId = routineId, name = "Push", orderIndex = 0, source = DataSource.APP)
            )
            val dayExId = db.routineDao().upsertDayExercise(
                RoutineDayExerciseEntity(routineDayId = dayId, exerciseId = exId, orderIndex = 0, targetSets = 3)
            )
            val wId = db.workoutDao().insertWorkout(
                WorkoutEntity(startedAt = Instant.parse("2026-12-12T10:00:00Z"), source = DataSource.APP, isInProgress = false)
            )
            val weId = db.workoutDao().insertWorkoutExercise(
                WorkoutExerciseEntity(workoutId = wId, exerciseId = exId, orderIndex = 0)
            )
            val setId = db.workoutDao().insertWorkoutSet(
                WorkoutSetEntity(workoutExerciseId = weId, setIndex = 0, weightKg = 100.0, reps = 5)
            )

            val deleteTime = Instant.parse("2026-12-12T12:00:00Z")
            db.routineDao().softDeleteDayExerciseById(dayExId, deleteTime)
            db.workoutDao().softDeleteWorkoutSetById(setId, deleteTime)
            db.workoutDao().softDeleteWorkoutExerciseById(weId, deleteTime)
            db.workoutDao().softDeleteWorkoutById(wId, deleteTime)

            // Active queries hide tombstones
            assertTrue(db.routineDao().getAllDayExercisesOnce().isEmpty())
            assertTrue(db.workoutDao().getAllWorkoutsOnce().isEmpty())
            assertTrue(db.workoutDao().getAllWorkoutExercisesOnce().isEmpty())
            assertTrue(db.workoutDao().getAllWorkoutSetsOnce().isEmpty())

            // Cloud tombstone-inclusive queries include soft-deleted rows with PENDING_UPLOAD
            val allDayEx = db.routineDao().getAllDayExercisesIncludingDeletedOnce()
            assertEquals(1, allDayEx.size)
            assertNotNull(allDayEx.first().deletedAt)
            assertEquals(SyncState.PENDING_UPLOAD, allDayEx.first().syncState)

            val allWorkouts = db.workoutDao().getAllWorkoutsIncludingDeletedOnce()
            assertEquals(1, allWorkouts.size)
            assertNotNull(allWorkouts.first().deletedAt)
            assertEquals(SyncState.PENDING_UPLOAD, allWorkouts.first().syncState)

            val allSets = db.workoutDao().getAllWorkoutSetsIncludingDeletedOnce()
            assertEquals(1, allSets.size)
            assertNotNull(allSets.first().deletedAt)
            assertEquals(SyncState.PENDING_UPLOAD, allSets.first().syncState)
        } finally {
            db.close()
        }
    }

    @Test
    fun `partial failure leaves failed tables PENDING_UPLOAD and never marks active workout sets SYNCED`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, GymTrackerDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val t0 = Instant.parse("2026-12-12T10:00:00Z")
            val cutoff = Instant.parse("2026-12-12T10:05:00Z")

            val exId = db.exerciseDao().insertIgnore(
                ExerciseEntity(
                    slug = "squat_sync_test",
                    nameEn = "Squat",
                    nameUk = "Присідання",
                    type = ExerciseType.WEIGHTED,
                    primaryMuscle = Muscle.QUADS,
                    calorieTier = CalorieTier.TIER_2_UPPER_COMPOUND,
                    updatedAt = t0,
                    syncState = SyncState.PENDING_UPLOAD
                )
            )
            // Active (in-progress) workout whose sets must NOT be marked SYNCED
            val activeWId = db.workoutDao().insertWorkout(
                WorkoutEntity(startedAt = t0, source = DataSource.APP, isInProgress = true, updatedAt = t0, syncState = SyncState.PENDING_UPLOAD)
            )
            val activeWeId = db.workoutDao().insertWorkoutExercise(
                WorkoutExerciseEntity(workoutId = activeWId, exerciseId = exId, orderIndex = 0, updatedAt = t0, syncState = SyncState.PENDING_UPLOAD)
            )
            db.workoutDao().insertWorkoutSet(
                WorkoutSetEntity(workoutExerciseId = activeWeId, setIndex = 0, weightKg = 120.0, reps = 5, updatedAt = t0, syncState = SyncState.PENDING_UPLOAD)
            )

            // Routine succeeds, food_logs fails
            val routineId = db.routineDao().insertRoutine(
                RoutineEntity(name = "Upper", source = DataSource.APP, updatedAt = t0, syncState = SyncState.PENDING_UPLOAD)
            )
            db.foodLogDao().insert(
                com.gymtracker.app.data.db.FoodLogEntity(
                    logicalDate = java.time.LocalDate.of(2026, 12, 12),
                    loggedAt = t0,
                    name = "Oats",
                    grams = 100.0,
                    kcal = 370.0,
                    proteinG = 13.0,
                    fatG = 7.0,
                    carbsG = 62.0,
                    updatedAt = t0,
                    syncState = SyncState.PENDING_UPLOAD
                )
            )

            CloudSyncManager.markSucceededTablesSynced(
                syncStateDao = db.syncStateDao(),
                cutoff = cutoff,
                outcomes = CloudSyncManager.TableSyncOutcomes(
                    routines = true,
                    workouts = true,
                    workoutExercises = true,
                    workoutSets = true,
                    foodLogs = false // simulated network failure
                )
            )

            assertEquals(SyncState.SYNCED, db.routineDao().getRoutineById(routineId)!!.syncState)
            assertEquals(SyncState.PENDING_UPLOAD, db.foodLogDao().getAllOnce().first().syncState)
            assertEquals(SyncState.PENDING_UPLOAD, db.workoutDao().getAllWorkoutExercisesIncludingDeletedOnce().first().syncState)
            assertEquals(SyncState.PENDING_UPLOAD, db.workoutDao().getAllWorkoutSetsIncludingDeletedOnce().first().syncState)
        } finally {
            db.close()
        }
    }

    @Test
    fun `shouldOverwriteLocalOnRestore protects newer local pending edits`() {
        val t1 = Instant.parse("2026-12-12T10:00:00Z")
        val t2 = Instant.parse("2026-12-12T11:00:00Z")

        assertFalse(CloudSyncManager.shouldOverwriteLocalOnRestore(SyncState.PENDING_UPLOAD, localUpdatedAt = t2, remoteUpdatedAt = t1))
        assertFalse(CloudSyncManager.shouldOverwriteLocalOnRestore(SyncState.PENDING_UPLOAD, localUpdatedAt = t2, remoteUpdatedAt = t2))
        assertTrue(CloudSyncManager.shouldOverwriteLocalOnRestore(SyncState.PENDING_UPLOAD, localUpdatedAt = t1, remoteUpdatedAt = t2))
        assertTrue(CloudSyncManager.shouldOverwriteLocalOnRestore(SyncState.SYNCED, localUpdatedAt = t2, remoteUpdatedAt = t1))
    }
}
