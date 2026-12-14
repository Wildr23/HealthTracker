package com.gymtracker.app.domain

import com.gymtracker.app.data.db.FoodLogEntity
import com.gymtracker.app.data.db.SupplementItemEntity
import com.gymtracker.app.data.db.SupplementLogEntity
import java.time.Duration
import java.time.Instant
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import kotlin.math.pow

enum class CaffeineSource {
    SUPPLEMENT,
    FOOD
}

data class CaffeineDose(
    val takenAt: Instant,
    val mg: Int,
    val label: String,
    val source: CaffeineSource = CaffeineSource.SUPPLEMENT,
    val sourceId: Long = 0L
)

enum class CaffeineSleepStatus {
    SAFE,
    MODERATE,
    HIGH
}

data class CaffeineCurvePoint(
    val instant: Instant,
    val mg: Double
)

data class CaffeineAnalysis(
    val activeMgNow: Double,
    val totalTodayMg: Int,
    val projectedMgAtBedtime: Double,
    val bedtimeInstant: Instant,
    val bedtimeLocal: LocalTime,
    val sleepThresholdMg: Int,
    val status: CaffeineSleepStatus,
    val safeSleepInstant: Instant?,
    val curvePoints: List<CaffeineCurvePoint>
)

object CaffeineHalfLifeEngine {

    /**
     * Builds a unified, deduplicated list of [CaffeineDose] from both:
     * 1. Logged [FoodLogEntity] rows with `caffeineMg > 0` (using meal `loggedAt` timestamp)
     * 2. Logged [SupplementLogEntity] rows with `caffeineMg > 0` (caffeinated pre-workouts / historical caffeine logs)
     *
     * Soft-deleted rows and zero/negative caffeine rows are excluded.
     */
    fun buildUnifiedDoses(
        supplementLogs: List<SupplementLogEntity>,
        supplementItems: List<SupplementItemEntity>,
        foodLogs: List<FoodLogEntity>,
        isUk: Boolean = true
    ): List<CaffeineDose> {
        val itemById = supplementItems.associateBy { it.id }
        val suppDoses = supplementLogs
            .asSequence()
            .filter { it.deletedAt == null }
            .distinctBy { if (it.id > 0L) "s:${it.id}" else "sr:${it.remoteId}" }
            .mapNotNull { log ->
                val mg = log.caffeineMg ?: itemById[log.supplementId]?.caffeineMgPerServing ?: 0
                if (mg <= 0) return@mapNotNull null
                val item = itemById[log.supplementId]
                val label = if (isUk) {
                    item?.nameUk?.ifBlank { item.nameEn } ?: "Кофеїн"
                } else {
                    item?.nameEn?.ifBlank { item.nameUk } ?: "Caffeine"
                }
                CaffeineDose(
                    takenAt = log.takenAt,
                    mg = mg,
                    label = label,
                    source = CaffeineSource.SUPPLEMENT,
                    sourceId = log.id
                )
            }

        val foodDoses = foodLogs
            .asSequence()
            .filter { it.deletedAt == null && it.caffeineMg > 0 }
            .distinctBy { if (it.id > 0L) "f:${it.id}" else "fr:${it.remoteId}" }
            .map { fl ->
                CaffeineDose(
                    takenAt = fl.loggedAt,
                    mg = fl.caffeineMg,
                    label = fl.localizedName(isUk),
                    source = CaffeineSource.FOOD,
                    sourceId = fl.id
                )
            }

        return (suppDoses + foodDoses)
            .sortedBy { it.takenAt }
            .toList()
    }

    fun remainingMgAt(
        doses: List<CaffeineDose>,
        targetTime: Instant,
        halfLifeHours: Double = 5.0
    ): Double {
        val hl = halfLifeHours.coerceIn(1.0, 24.0)
        var total = 0.0
        for (dose in doses) {
            if (dose.mg <= 0 || dose.takenAt.isAfter(targetTime)) continue
            val elapsedHours = Duration.between(dose.takenAt, targetTime).toMinutes().toDouble() / 60.0
            if (elapsedHours in 0.0..36.0) {
                total += dose.mg * 0.5.pow(elapsedHours / hl)
            }
        }
        return total
    }

    fun analyze(
        doses: List<CaffeineDose>,
        now: Instant,
        bedtimeMinutesOfDay: Int = 0,
        halfLifeHours: Double = 5.0,
        sleepThresholdMg: Int = 50,
        zoneId: ZoneId = ZoneId.systemDefault()
    ): CaffeineAnalysis {
        val normBedtime = ((bedtimeMinutesOfDay % 1440) + 1440) % 1440
        val bedtimeLocal = LocalTime.of(normBedtime / 60, normBedtime % 60)
        val nowLocal = now.atZone(zoneId).toLocalDateTime()
        val logicalToday = StackDayClock.logicalDateFor(nowLocal)
        val (logicalDayStart, _) = StackDayClock.windowForLogicalDate(logicalToday, zoneId)

        // Bedtime belongs to the current logical waking day:
        // times < 04:00 (e.g. 00:00 / 24:00 or 01:00) fall on logicalToday + 1.
        // If now is already past tonight's bedtime (e.g. 00:05 when bedtime is 00:00),
        // project at `now` (0h until bedtime) rather than jumping +24h to tomorrow night.
        val bedtimeDate = if (normBedtime < StackDayClock.DEFAULT_CUTOFF_HOUR * 60) {
            logicalToday.plusDays(1)
        } else {
            logicalToday
        }
        val bedtimeLdt = LocalDateTime.of(bedtimeDate, bedtimeLocal)
        val bedtimeInstant = if (bedtimeLdt.isAfter(nowLocal)) {
            bedtimeLdt.atZone(zoneId).toInstant()
        } else {
            now
        }

        val activeNow = remainingMgAt(doses, now, halfLifeHours)
        val projectedBedtime = remainingMgAt(doses, bedtimeInstant, halfLifeHours)
        val totalToday = doses
            .filter { !it.takenAt.isBefore(logicalDayStart) && !it.takenAt.isAfter(now) }
            .sumOf { it.mg.coerceAtLeast(0) }

        val threshold = sleepThresholdMg.coerceAtLeast(10)
        val status = when {
            projectedBedtime <= threshold -> CaffeineSleepStatus.SAFE
            projectedBedtime <= threshold * 2.0 -> CaffeineSleepStatus.MODERATE
            else -> CaffeineSleepStatus.HIGH
        }

        val safeSleepInstant = if (activeNow <= threshold) {
            null
        } else {
            var cursor = now.plusSeconds(15 * 60L)
            var found: Instant? = null
            val limit = now.plusSeconds(24 * 3600L)
            while (!cursor.isAfter(limit)) {
                if (remainingMgAt(doses, cursor, halfLifeHours) <= threshold) {
                    found = cursor
                    break
                }
                cursor = cursor.plusSeconds(15 * 60L)
            }
            found
        }

        val startCurve = now.minusSeconds(2 * 3600L)
        val endCurve = maxOf(bedtimeInstant.plusSeconds(2 * 3600L), now.plusSeconds(10 * 3600L))
        val points = mutableListOf<CaffeineCurvePoint>()
        var t = startCurve
        while (!t.isAfter(endCurve)) {
            points += CaffeineCurvePoint(
                instant = t,
                mg = remainingMgAt(doses, t, halfLifeHours)
            )
            t = t.plusSeconds(30 * 60L)
        }

        return CaffeineAnalysis(
            activeMgNow = activeNow,
            totalTodayMg = totalToday,
            projectedMgAtBedtime = projectedBedtime,
            bedtimeInstant = bedtimeInstant,
            bedtimeLocal = bedtimeLocal,
            sleepThresholdMg = threshold,
            status = status,
            safeSleepInstant = safeSleepInstant,
            curvePoints = points
        )
    }
}
