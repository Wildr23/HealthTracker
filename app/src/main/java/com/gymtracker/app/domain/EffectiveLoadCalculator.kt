package com.gymtracker.app.domain

import com.gymtracker.app.data.db.BodyWeightEntity
import com.gymtracker.app.data.db.ExerciseType
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.math.abs

/**
 * Resolves effective training load (kg) across weighted, bodyweight (+ optional belt/vest weight),
 * and cardio exercises using the user's closest logged body weight.
 */
object EffectiveLoadCalculator {

    fun effectiveWeightKg(
        exerciseType: ExerciseType,
        loggedWeightKg: Double?,
        bodyWeightKg: Double
    ): Double = when (exerciseType) {
        ExerciseType.BODYWEIGHT ->
            bodyWeightKg.coerceAtLeast(0.0) + (loggedWeightKg ?: 0.0).coerceAtLeast(0.0)
        ExerciseType.WEIGHTED ->
            (loggedWeightKg ?: 0.0).coerceAtLeast(0.0)
        ExerciseType.CARDIO -> 0.0
    }

    fun resolveBodyWeightForDate(
        date: LocalDate,
        bodyWeights: List<BodyWeightEntity>,
        fallbackKg: Double
    ): Double {
        val valid = bodyWeights.filter { !it.flaggedOutlier && it.deletedAt == null && it.kg > 0.0 }
        val nearest = valid.minByOrNull { abs(ChronoUnit.DAYS.between(it.date, date)) }
        return nearest?.kg ?: fallbackKg
    }
}
