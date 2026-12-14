package com.gymtracker.app.domain

import com.gymtracker.app.data.db.BodyWeightEntity
import com.gymtracker.app.data.scale.ScaleReadingSnapshot
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.math.abs

data class ResolvedBodyWeight(
    val weightKg: Double,
    val date: LocalDate?,
    val isFromLoggedData: Boolean
)

/**
 * Single canonical source of truth for resolving body weight across Today, Gym, Health,
 * Stack, Insights, MuscleRecovery, widgets, and AI payloads.
 *
 * Rules:
 * - Soft-deleted (`deletedAt != null`) and outlier-flagged (`flaggedOutlier == true`) rows are excluded.
 * - Any [ScaleReadingSnapshot] on a date whose `BodyWeightEntity` is flagged as outlier or soft-deleted
 *   is also excluded so flagged scale errors never leak into charts, TDEE, or latest weight.
 * - Between valid `BodyWeightEntity` rows and valid `ScaleReadingSnapshot` entries, the most recent
 *   date wins; on the same date, `BodyWeightEntity.kg` is authoritative (because both scale and manual
 *   edits write to `body_weights`).
 */
object CanonicalBodyWeightResolver {

    fun excludedDates(bodyWeights: List<BodyWeightEntity>): Set<LocalDate> =
        bodyWeights
            .asSequence()
            .filter { it.flaggedOutlier || it.deletedAt != null }
            .map { it.date }
            .toSet()

    fun validBodyWeights(bodyWeights: List<BodyWeightEntity>): List<BodyWeightEntity> =
        bodyWeights.filter { it.deletedAt == null && !it.flaggedOutlier && it.kg > 0.0 }

    fun validScaleReadings(
        bodyWeights: List<BodyWeightEntity>,
        scaleReadingsByDate: Map<LocalDate, ScaleReadingSnapshot>
    ): Map<LocalDate, ScaleReadingSnapshot> {
        val excluded = excludedDates(bodyWeights)
        return scaleReadingsByDate.filterKeys { it !in excluded }
    }

    fun mergedDailyWeights(
        bodyWeights: List<BodyWeightEntity>,
        scaleReadingsByDate: Map<LocalDate, ScaleReadingSnapshot>
    ): Map<LocalDate, Double> {
        val validBwByDate = validBodyWeights(bodyWeights)
            .sortedBy { it.updatedAt }
            .associateBy { it.date }
        val validScale = validScaleReadings(bodyWeights, scaleReadingsByDate)
        val allDates = (validBwByDate.keys + validScale.keys).distinct().sorted()
        val result = LinkedHashMap<LocalDate, Double>(allDates.size)
        for (d in allDates) {
            val kg = validBwByDate[d]?.kg ?: validScale[d]?.weightKg
            if (kg != null && kg.isFinite() && kg > 0.0) {
                result[d] = kg
            }
        }
        return result
    }

    fun resolveLatest(
        bodyWeights: List<BodyWeightEntity>,
        scaleReadingsByDate: Map<LocalDate, ScaleReadingSnapshot> = emptyMap(),
        fallbackKg: Double
    ): ResolvedBodyWeight {
        val merged = mergedDailyWeights(bodyWeights, scaleReadingsByDate)
        val latestEntry = merged.entries.maxByOrNull { it.key }
        return if (latestEntry != null) {
            ResolvedBodyWeight(
                weightKg = latestEntry.value,
                date = latestEntry.key,
                isFromLoggedData = true
            )
        } else {
            ResolvedBodyWeight(
                weightKg = fallbackKg,
                date = null,
                isFromLoggedData = false
            )
        }
    }

    fun resolveLatestKg(
        bodyWeights: List<BodyWeightEntity>,
        scaleReadingsByDate: Map<LocalDate, ScaleReadingSnapshot> = emptyMap(),
        fallbackKg: Double
    ): Double = resolveLatest(bodyWeights, scaleReadingsByDate, fallbackKg).weightKg

    fun resolveForDate(
        targetDate: LocalDate,
        bodyWeights: List<BodyWeightEntity>,
        scaleReadingsByDate: Map<LocalDate, ScaleReadingSnapshot> = emptyMap(),
        fallbackKg: Double
    ): Double {
        val merged = mergedDailyWeights(bodyWeights, scaleReadingsByDate)
        merged[targetDate]?.let { return it }
        val nearest = merged.entries.minByOrNull { abs(ChronoUnit.DAYS.between(it.key, targetDate)) }
        return nearest?.value ?: fallbackKg
    }
}
