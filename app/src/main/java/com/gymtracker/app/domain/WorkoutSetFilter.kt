package com.gymtracker.app.domain

import com.gymtracker.app.data.db.DataSource
import com.gymtracker.app.data.db.WorkoutEntity
import com.gymtracker.app.data.db.WorkoutSetEntity

object WorkoutSetFilter {
    /**
     * Returns true when [set] should count toward tonnage, sets/reps, and muscle load.
     * - Soft-deleted sets never count.
     * - Active workouts only count sets explicitly checked off (`completedAt != null`).
     * - Completed in-app (`DataSource.APP`) workouts only count checked-off sets (`completedAt != null`),
     *   so unfinished routine placeholders never inflate volume or muscle stimulus.
     * - Historical Jefit CSV imports may lack per-set timestamps, so non-deleted sets count.
     */
    fun isCompletedForStats(workout: WorkoutEntity, set: WorkoutSetEntity): Boolean {
        if (set.deletedAt != null) return false
        if (workout.isInProgress) return set.completedAt != null
        if (workout.source == DataSource.APP) return set.completedAt != null
        return true
    }
}
