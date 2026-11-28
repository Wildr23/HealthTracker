package com.gymtracker.app.data.repo

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.gymtracker.app.data.db.CalorieTier
import com.gymtracker.app.data.db.ExerciseType
import com.gymtracker.app.data.db.GymTrackerDatabase
import com.gymtracker.app.data.db.Muscle
import com.gymtracker.app.data.db.SyncState
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.Instant

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class RoutineBuilderRepositoryTest {

    private lateinit var context: Context
    private lateinit var db: GymTrackerDatabase
    private lateinit var builder: RoutineBuilderRepository

    @Before
    fun setup() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, GymTrackerDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        builder = RoutineBuilderRepository(
            context = context,
            database = db,
            routineDao = db.routineDao(),
            exerciseDao = db.exerciseDao()
        )
    }

    @After
    fun teardown() {
        db.close()
    }

    @Test
    fun `create custom exercise, build routine split, superset link, and mark incremental sync`() = runBlocking {
        val ex1 = builder.createCustomExercise(
            nameEn = "Incline Dumbbell Curl",
            nameUk = "Згинання на похилій лаві",
            type = ExerciseType.WEIGHTED,
            primaryMuscle = Muscle.BICEPS,
            secondaryMuscles = listOf(Muscle.FOREARMS, Muscle.BICEPS),
            calorieTier = CalorieTier.TIER_3_ISOLATION
        )
        val ex2 = builder.createCustomExercise(
            nameEn = "Overhead Rope Extension",
            nameUk = "Розгинання з канатом",
            type = ExerciseType.WEIGHTED,
            primaryMuscle = Muscle.TRICEPS,
            secondaryMuscles = emptyList(),
            calorieTier = CalorieTier.TIER_3_ISOLATION
        )

        val custom1 = db.exerciseDao().getById(ex1)!!
        assertEquals(listOf(Muscle.FOREARMS), custom1.secondaryMuscles)

        val routineId = builder.createRoutine("PPL Custom", "Upper A")
        val days = db.routineDao().getActiveDaysForRoutine(routineId)
        assertEquals(1, days.size)
        val dayId = days.first().id

        val de1 = builder.addExerciseToDay(dayId, ex1, targetSets = 4, targetReps = "10-12", restSeconds = 75)
        val de2 = builder.addExerciseToDay(dayId, ex2, targetSets = 3, targetReps = "12-15", restSeconds = 60)

        builder.toggleSupersetWithNext(dayId, de1)
        var dayExs = db.routineDao().getActiveDayExercises(dayId)
        assertNotNull(dayExs[0].supersetGroup)
        assertEquals(dayExs[0].supersetGroup, dayExs[1].supersetGroup)

        // Move second exercise up to first
        builder.moveDayExercise(dayId, de2, -1)
        dayExs = db.routineDao().getActiveDayExercises(dayId)
        assertEquals(listOf(ex2, ex1), dayExs.map { it.exerciseId })

        // Unlink superset & verify cleared
        builder.toggleSupersetWithNext(dayId, de2)
        dayExs = db.routineDao().getActiveDayExercises(dayId)
        assertNull(dayExs[0].supersetGroup)
        assertNull(dayExs[1].supersetGroup)

        // Cutoff sync marking: markSyncedUpTo should mark old dirty rows SYNCED without touching newer ones
        val cutoff = Instant.now().plusMillis(5)
        db.syncStateDao().markAllSyncedUpTo(cutoff)
        assertEquals(SyncState.SYNCED, db.routineDao().getRoutineById(routineId)!!.syncState)
        assertEquals(SyncState.SYNCED, db.exerciseDao().getById(ex1)!!.syncState)

        // Subsequent edit flips back to PENDING_UPLOAD
        builder.renameRoutine(routineId, "PPL Updated")
        assertEquals(SyncState.PENDING_UPLOAD, db.routineDao().getRoutineById(routineId)!!.syncState)
        assertTrue(db.routineDao().observeRoutinesWithDays().first().any { it.routine.name == "PPL Updated" })
    }
}
