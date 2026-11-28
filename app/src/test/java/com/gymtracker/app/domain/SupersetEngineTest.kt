package com.gymtracker.app.domain

import com.gymtracker.app.data.db.CalorieTier
import com.gymtracker.app.data.db.ExerciseEntity
import com.gymtracker.app.data.db.ExerciseType
import com.gymtracker.app.data.db.Muscle
import com.gymtracker.app.data.db.SetType
import com.gymtracker.app.data.db.WorkoutExerciseEntity
import com.gymtracker.app.data.db.WorkoutExerciseWithSets
import com.gymtracker.app.data.db.WorkoutSetEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

class SupersetEngineTest {

    private fun makeExercise(
        weId: Long,
        orderIndex: Int,
        supersetGroup: Int?,
        completedFlags: List<Boolean>
    ): WorkoutExerciseWithSets {
        val now = Instant.now()
        val exId = weId * 10L
        return WorkoutExerciseWithSets(
            workoutExercise = WorkoutExerciseEntity(
                id = weId,
                workoutId = 1L,
                exerciseId = exId,
                orderIndex = orderIndex,
                supersetGroup = supersetGroup
            ),
            exercise = ExerciseEntity(
                id = exId,
                slug = "ex-$weId",
                nameEn = "Exercise $weId",
                nameUk = "Вправа $weId",
                type = ExerciseType.WEIGHTED,
                primaryMuscle = Muscle.CHEST,
                calorieTier = CalorieTier.TIER_2_UPPER_COMPOUND
            ),
            sets = completedFlags.mapIndexed { idx, done ->
                WorkoutSetEntity(
                    id = weId * 100L + idx,
                    workoutExerciseId = weId,
                    setIndex = idx,
                    weightKg = 60.0,
                    reps = 10,
                    setType = SetType.WORK,
                    completedAt = if (done) now else null
                )
            },
            blockMetrics = null
        )
    }

    @Test
    fun `two-exercise superset switches A1 to B1 without rest then B1 to A2 with rest`() {
        // Step 1: User just toggled A's set 1 (id = 100), B has 0 done
        val exA1 = makeExercise(1L, 0, supersetGroup = 1, completedFlags = listOf(false, false, false))
        val exB1 = makeExercise(2L, 1, supersetGroup = 1, completedFlags = listOf(false, false, false))
        val t1 = SupersetEngine.resolveAfterSetCompleted(listOf(exA1, exB1), currentIndex = 0, completedSetId = 100L)
        assertEquals(1, t1.targetPageIndex)
        assertFalse(t1.shouldStartRestTimer)

        // Step 2: Now A has 1 done, user logs B's set 1 (id = 200) -> round done -> jump back to A with rest timer!
        val exA2 = makeExercise(1L, 0, supersetGroup = 1, completedFlags = listOf(true, false, false))
        val t2 = SupersetEngine.resolveAfterSetCompleted(listOf(exA2, exB1), currentIndex = 1, completedSetId = 200L)
        assertEquals(0, t2.targetPageIndex)
        assertTrue(t2.shouldStartRestTimer)
    }

    @Test
    fun `starting second exercise first transitions B1 to A1 without rest then A1 to B2 with rest`() {
        val exA = makeExercise(1L, 0, supersetGroup = 1, completedFlags = listOf(false, false))
        val exB = makeExercise(2L, 1, supersetGroup = 1, completedFlags = listOf(false, false))
        val t1 = SupersetEngine.resolveAfterSetCompleted(listOf(exA, exB), currentIndex = 1, completedSetId = 200L)
        assertEquals(0, t1.targetPageIndex)
        assertFalse(t1.shouldStartRestTimer)

        val exBDone1 = makeExercise(2L, 1, supersetGroup = 1, completedFlags = listOf(true, false))
        val t2 = SupersetEngine.resolveAfterSetCompleted(listOf(exA, exBDone1), currentIndex = 0, completedSetId = 100L)
        assertEquals(1, t2.targetPageIndex)
        assertTrue(t2.shouldStartRestTimer)
    }

    @Test
    fun `triset cycles A to B to C without rest then C back to A with rest`() {
        val exA = makeExercise(1L, 0, supersetGroup = 2, completedFlags = listOf(false, false))
        val exB = makeExercise(2L, 1, supersetGroup = 2, completedFlags = listOf(false, false))
        val exC = makeExercise(3L, 2, supersetGroup = 2, completedFlags = listOf(false, false))

        val ab = SupersetEngine.resolveAfterSetCompleted(listOf(exA, exB, exC), 0, 100L)
        assertEquals(1, ab.targetPageIndex)
        assertFalse(ab.shouldStartRestTimer)

        val exADone1 = makeExercise(1L, 0, supersetGroup = 2, completedFlags = listOf(true, false))
        val bc = SupersetEngine.resolveAfterSetCompleted(listOf(exADone1, exB, exC), 1, 200L)
        assertEquals(2, bc.targetPageIndex)
        assertFalse(bc.shouldStartRestTimer)

        val exBDone1 = makeExercise(2L, 1, supersetGroup = 2, completedFlags = listOf(true, false))
        val ca = SupersetEngine.resolveAfterSetCompleted(listOf(exADone1, exBDone1, exC), 2, 300L)
        assertEquals(0, ca.targetPageIndex)
        assertTrue(ca.shouldStartRestTimer)
    }

    @Test
    fun `unequal set counts finishes partner gracefully and non-superset starts normal rest`() {
        val exA = makeExercise(1L, 0, supersetGroup = 1, completedFlags = listOf(true, false, false))
        val exBAllDone = makeExercise(2L, 1, supersetGroup = 1, completedFlags = listOf(true))
        val t = SupersetEngine.resolveAfterSetCompleted(listOf(exA, exBAllDone), 0, 101L)
        assertNull(t.targetPageIndex)
        assertTrue(t.shouldStartRestTimer)

        val exSolo = makeExercise(3L, 0, supersetGroup = null, completedFlags = listOf(false, false))
        val tSolo = SupersetEngine.resolveAfterSetCompleted(listOf(exSolo), 0, 300L)
        assertNull(tSolo.targetPageIndex)
        assertTrue(tSolo.shouldStartRestTimer)
    }

    @Test
    fun `findNextIncompleteExerciseIndex wraps cyclically and returns null when all sets done`() {
        val done0 = makeExercise(1L, 0, null, listOf(true))
        val pending1 = makeExercise(2L, 1, null, listOf(false))
        val done2 = makeExercise(3L, 2, null, listOf(true))

        assertEquals(0, SupersetEngine.findNextIncompleteExerciseIndex(listOf(pending1, done0, done2), 1))
        assertEquals(1, SupersetEngine.findNextIncompleteExerciseIndex(listOf(done0, pending1, done2), 2))
        assertNull(SupersetEngine.findNextIncompleteExerciseIndex(listOf(done0, done2), 0))
    }
}
