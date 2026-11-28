package com.gymtracker.app.domain

import com.gymtracker.app.data.db.WorkoutExerciseWithSets

data class SupersetTransition(
    val targetPageIndex: Int?,
    val shouldStartRestTimer: Boolean,
    val partnerExerciseNameEn: String? = null,
    val partnerExerciseNameUk: String? = null
)

/**
 * Orchestrates alternating execution across exercises sharing a supersetGroup
 * and finds the next incomplete exercise when navigating between exercises.
 */
object SupersetEngine {

    fun resolveAfterSetCompleted(
        orderedExercises: List<WorkoutExerciseWithSets>,
        currentIndex: Int,
        completedSetId: Long
    ): SupersetTransition {
        if (currentIndex !in orderedExercises.indices) {
            return SupersetTransition(targetPageIndex = null, shouldStartRestTimer = true)
        }
        val group = orderedExercises[currentIndex].workoutExercise.supersetGroup
            ?: return SupersetTransition(targetPageIndex = null, shouldStartRestTimer = true)

        val groupIndices = orderedExercises.indices.filter {
            orderedExercises[it].workoutExercise.supersetGroup == group
        }
        if (groupIndices.size < 2) {
            return SupersetTransition(targetPageIndex = null, shouldStartRestTimer = true)
        }

        fun doneCount(idx: Int): Int = orderedExercises[idx].sets.count {
            it.deletedAt == null && (it.completedAt != null || it.id == completedSetId)
        }

        fun hasPending(idx: Int): Boolean = orderedExercises[idx].sets.any {
            it.deletedAt == null && it.completedAt == null && it.id != completedSetId
        }

        val currentDone = doneCount(currentIndex)
        val pos = groupIndices.indexOf(currentIndex)
        val cyclicalPartners = (1 until groupIndices.size).map { offset ->
            groupIndices[(pos + offset) % groupIndices.size]
        }

        val partnerIdx = cyclicalPartners.firstOrNull { hasPending(it) }
            ?: return SupersetTransition(targetPageIndex = null, shouldStartRestTimer = true)

        val partnerDone = doneCount(partnerIdx)
        val midRound = partnerDone < currentDone
        val partnerEx = orderedExercises[partnerIdx].exercise
        return SupersetTransition(
            targetPageIndex = partnerIdx,
            shouldStartRestTimer = !midRound,
            partnerExerciseNameEn = partnerEx.nameEn,
            partnerExerciseNameUk = partnerEx.nameUk
        )
    }

    fun findNextIncompleteExerciseIndex(
        orderedExercises: List<WorkoutExerciseWithSets>,
        currentIndex: Int
    ): Int? {
        if (orderedExercises.size <= 1 || currentIndex !in orderedExercises.indices) return null
        return (1 until orderedExercises.size)
            .map { offset -> (currentIndex + offset) % orderedExercises.size }
            .firstOrNull { idx ->
                orderedExercises[idx].sets.any { it.deletedAt == null && it.completedAt == null }
            }
    }
}
