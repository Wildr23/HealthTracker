package com.gymtracker.app.domain.sleep

import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sqrt

data class DesaturationEvent(
    val startEpochMs: Long,
    val endEpochMs: Long,
    val nadirPct: Double,
    val dropPct: Double,
    val dominantStage: SleepStage
)

data class SleepQualityReport(
    val sleepStartEpochMs: Long,
    val sleepEndEpochMs: Long,
    val timeInBedMin: Int,
    val actualSleepMin: Int,
    val awakeMin: Int,
    val lightMin: Int,
    val deepMin: Int,
    val remMin: Int,
    val deepPct: Double,
    val lightPct: Double,
    val remPct: Double,
    val awakePct: Double,
    val sleepEfficiencyPct: Double,
    val fragmentCount: Int,
    val source: SleepStagesSource,
    val minNightHr: Int?,
    val avgNightHr: Int?,
    val sleepHrMinNight: Double? = null,
    val sleepHrNadirPct: Double? = null,
    val sleepHrNadirEpochMs: Long? = null,
    val rrAvg: Double?,
    val rrMin: Double?,
    val rrMax: Double?,
    val rrNightlyStd: Double?,
    val spo2Median: Double?,
    val spo2Min: Double?,
    val spo2Avg: Double?,
    val spo2PctBelow95: Double?,
    val spo2PctBelow90: Double?,
    val odi3: Double?,
    val odi4: Double?,
    val desatRemCount: Int,
    val desatEvents: List<DesaturationEvent>,
    val bedtimeDeviationMin: Int?,
    val wakeTimeDeviationMin: Int?
)

/**
 * Pure-Kotlin nocturnal breathing, SpO2 desaturation (ODI-3 / ODI-4), and sleep architecture analyzer.
 * Raw SpO2 percentages are analyzed ONLY here, layered onto the finalized hypnogram.
 */
object SleepQualityAnalyzer {

    const val DEFAULT_SLEEP_TARGET_MINUTES = 450
    private const val ROLLING_BASELINE_HALF_MS = 15 * 60_000L
    private const val DESAT_CLUSTER_GAP_MS = 3 * 60_000L
    private const val SPO2_ODI_ABSOLUTE_CEILING_PCT = 94.0
    private const val HR_NADIR_SMOOTH_HALF_MS = 12 * 60_000L // 24-min centered smoothing window
    private const val MIN_SLEEP_DURATION_FOR_NADIR_MS = 30 * 60_000L

    /**
     * Computes rolling 3-night sleep debt in minutes vs user's sleep target (default 450 min = 7h 30m).
     * Positive values indicate cumulative deficit; surplus nights offset prior deficit down to 0.
     */
    fun computeRollingSleepDebt3dMinutes(
        recentNightSleepMinutes: List<Int>,
        targetMinutes: Int = DEFAULT_SLEEP_TARGET_MINUTES
    ): Int? {
        val valid = recentNightSleepMinutes.filter { it > 0 }.take(3)
        if (valid.isEmpty()) return null
        val netDeficit = valid.sumOf { targetMinutes - it }
        return netDeficit.coerceAtLeast(0)
    }

    /**
     * Computes the smoothed overnight HR nadir (minimum bpm, normalized position in [0.0, 1.0], and epochMs)
     * using a 24-minute centered moving average so single-point PPG dips do not skew the "hammock curve".
     */
    fun computeNocturnalHrNadir(
        hrInSleep: List<TimestampedValue>,
        sleepStartEpochMs: Long,
        sleepEndEpochMs: Long
    ): Triple<Double?, Double?, Long?> {
        if (hrInSleep.isEmpty()) return Triple(null, null, null)
        val spanMs = (sleepEndEpochMs - sleepStartEpochMs).coerceAtLeast(1L)
        if (hrInSleep.size < 4 || spanMs < MIN_SLEEP_DURATION_FOR_NADIR_MS) {
            val rawMin = hrInSleep.minByOrNull { it.value } ?: return Triple(null, null, null)
            return Triple(rawMin.value, null, null)
        }

        var bestAvg = Double.POSITIVE_INFINITY
        var bestEpochMs = hrInSleep.first().epochMs
        for (sample in hrInSleep) {
            val window = hrInSleep.filter { abs(it.epochMs - sample.epochMs) <= HR_NADIR_SMOOTH_HALF_MS }
            val avg = window.map { it.value }.average()
            if (avg.isFinite() && avg < bestAvg) {
                bestAvg = avg
                bestEpochMs = sample.epochMs
            }
        }
        if (!bestAvg.isFinite()) return Triple(null, null, null)
        val nadirPct = ((bestEpochMs - sleepStartEpochMs).toDouble() / spanMs.toDouble()).coerceIn(0.0, 1.0)
        return Triple(bestAvg, nadirPct, bestEpochMs)
    }

    fun analyze(
        raw: OvernightSleepRawData,
        sanitized: SanitizedSleepData,
        segments: List<SleepStageSegment>,
        source: SleepStagesSource,
        historicalBedtimesMinOfDay: List<Int> = emptyList(),
        historicalWakeTimesMinOfDay: List<Int> = emptyList(),
        currentBedtimeMinOfDay: Int? = null,
        currentWakeTimeMinOfDay: Int? = null
    ): SleepQualityReport {
        val startMs = sanitized.sleepStartEpochMs
        val endMs = sanitized.sleepEndEpochMs
        val timeInBedMin = ((endMs - startMs) / 60_000L).toInt().coerceAtLeast(1)

        var awakeMin = 0
        var lightMin = 0
        var deepMin = 0
        var remMin = 0
        for (seg in segments) {
            val mins = seg.durationMinutes
            when (seg.stage) {
                SleepStage.AWAKE -> awakeMin += mins
                SleepStage.LIGHT -> lightMin += mins
                SleepStage.DEEP -> deepMin += mins
                SleepStage.REM -> remMin += mins
            }
        }
        val segTotal = awakeMin + lightMin + deepMin + remMin
        if (segTotal == 0 && source == SleepStagesSource.NONE) {
            lightMin = timeInBedMin
        }
        val actualSleepMin = (lightMin + deepMin + remMin).coerceAtLeast(0)
        val denomActual = actualSleepMin.coerceAtLeast(1).toDouble()
        val efficiencyPct = (actualSleepMin * 100.0 / timeInBedMin).coerceIn(0.0, 100.0)

        // Fragmentation: inter-session gaps or AWAKE segments occurring strictly after first asleep segment
        val firstAsleepIdx = segments.indexOfFirst { it.stage != SleepStage.AWAKE }
        val lastAsleepIdx = segments.indexOfLast { it.stage != SleepStage.AWAKE }
        val internalAwakes = if (firstAsleepIdx >= 0 && lastAsleepIdx > firstAsleepIdx) {
            (firstAsleepIdx + 1 until lastAsleepIdx).count { segments[it].stage == SleepStage.AWAKE }
        } else 0
        val fragmentCount = maxOf(raw.fragmentCount, internalAwakes)

        // HR summary & smoothed nocturnal nadir curve within sleep window
        val hrInSleep = sanitized.validHrSamples.filter { it.epochMs in startMs..endMs }
        val minNightHr = hrInSleep.minOfOrNull { it.value.roundToInt() }
        val avgNightHr = hrInSleep.takeIf { it.isNotEmpty() }?.map { it.value }?.average()?.roundToInt()
        val (sleepHrMinNight, sleepHrNadirPct, sleepHrNadirEpochMs) = computeNocturnalHrNadir(hrInSleep, startMs, endMs)

        // Respiratory rate summary within sleep window (post-x10 fix)
        val rrInSleep = sanitized.validRrSamples.filter { it.epochMs in startMs..endMs }.map { it.value }
        val rrAvg = rrInSleep.takeIf { it.isNotEmpty() }?.average()
        val rrMin = rrInSleep.minOrNull()
        val rrMax = rrInSleep.maxOrNull()
        val rrStd = if (rrInSleep.size >= 2) {
            val mean = rrAvg!!
            sqrt(rrInSleep.sumOf { (it - mean) * (it - mean) } / rrInSleep.size)
        } else null

        // Nocturnal SpO2 & ODI-3 / ODI-4 analysis (strictly inside [startMs, endMs])
        val spo2InSleep = sanitized.validSpo2Samples.filter { it.epochMs in startMs..endMs }
        val spo2Median: Double?
        val spo2Min: Double?
        val spo2Avg: Double?
        val pctBelow95: Double?
        val pctBelow90: Double?
        val odi3: Double?
        val odi4: Double?
        val desatEvents: List<DesaturationEvent>
        val desatRemCount: Int

        if (spo2InSleep.isNotEmpty()) {
            val vals = spo2InSleep.map { it.value }
            spo2Median = SleepBiometricsSanitizer.medianOf(vals)
            spo2Min = vals.min()
            spo2Avg = vals.average()
            pctBelow95 = vals.count { it < 95.0 } * 100.0 / vals.size
            pctBelow90 = vals.count { it < 90.0 } * 100.0 / vals.size

            val dropPoints3 = mutableListOf<Triple<Long, Double, Double>>() // (epochMs, spo2, drop)
            val dropPoints4 = mutableListOf<Triple<Long, Double, Double>>()

            for (sample in spo2InSleep) {
                val windowVals = spo2InSleep
                    .filter { abs(it.epochMs - sample.epochMs) <= ROLLING_BASELINE_HALF_MS }
                    .map { it.value }
                val localBase = if (windowVals.size >= 3) {
                    SleepBiometricsSanitizer.medianOf(windowVals)
                } else {
                    spo2Median
                }
                val baseline = maxOf(spo2Median, localBase)
                val drop = baseline - sample.value
                // Require both >= 3%/4% drop from local 30-min baseline AND absolute <= 94.0%
                // to eliminate healthy wrist-PPG 98% -> 95% single-point jitter false pins.
                if (drop >= 3.0 && sample.value <= SPO2_ODI_ABSOLUTE_CEILING_PCT) {
                    dropPoints3 += Triple(sample.epochMs, sample.value, drop)
                }
                if (drop >= 4.0 && sample.value <= SPO2_ODI_ABSOLUTE_CEILING_PCT) {
                    dropPoints4 += Triple(sample.epochMs, sample.value, drop)
                }
            }

            desatEvents = clusterDesaturations(dropPoints3, segments)
            val events4 = clusterDesaturations(dropPoints4, segments)
            val sleepHours = (if (actualSleepMin > 0) actualSleepMin else timeInBedMin) / 60.0
            odi3 = if (sleepHours > 0.0) desatEvents.size / sleepHours else 0.0
            odi4 = if (sleepHours > 0.0) events4.size / sleepHours else 0.0
            desatRemCount = desatEvents.count { it.dominantStage == SleepStage.REM }
        } else {
            spo2Median = null
            spo2Min = null
            spo2Avg = null
            pctBelow95 = null
            pctBelow90 = null
            odi3 = null
            odi4 = null
            desatEvents = emptyList()
            desatRemCount = 0
        }

        val bedtimeDev = computeCircularBedtimeDeviationMin(currentBedtimeMinOfDay, historicalBedtimesMinOfDay)
        val wakeDev = computeCircularWakeDeviationMin(currentWakeTimeMinOfDay, historicalWakeTimesMinOfDay)

        return SleepQualityReport(
            sleepStartEpochMs = startMs,
            sleepEndEpochMs = endMs,
            timeInBedMin = timeInBedMin,
            actualSleepMin = actualSleepMin,
            awakeMin = awakeMin,
            lightMin = lightMin,
            deepMin = deepMin,
            remMin = remMin,
            deepPct = deepMin * 100.0 / denomActual,
            lightPct = lightMin * 100.0 / denomActual,
            remPct = remMin * 100.0 / denomActual,
            awakePct = awakeMin * 100.0 / timeInBedMin.toDouble(),
            sleepEfficiencyPct = efficiencyPct,
            fragmentCount = fragmentCount,
            source = source,
            minNightHr = minNightHr,
            avgNightHr = avgNightHr,
            sleepHrMinNight = sleepHrMinNight,
            sleepHrNadirPct = sleepHrNadirPct,
            sleepHrNadirEpochMs = sleepHrNadirEpochMs,
            rrAvg = rrAvg,
            rrMin = rrMin,
            rrMax = rrMax,
            rrNightlyStd = rrStd,
            spo2Median = spo2Median,
            spo2Min = spo2Min,
            spo2Avg = spo2Avg,
            spo2PctBelow95 = pctBelow95,
            spo2PctBelow90 = pctBelow90,
            odi3 = odi3,
            odi4 = odi4,
            desatRemCount = desatRemCount,
            desatEvents = desatEvents,
            bedtimeDeviationMin = bedtimeDev,
            wakeTimeDeviationMin = wakeDev
        )
    }

    private fun clusterDesaturations(
        points: List<Triple<Long, Double, Double>>,
        segments: List<SleepStageSegment>
    ): List<DesaturationEvent> {
        if (points.isEmpty()) return emptyList()
        val clusters = mutableListOf<MutableList<Triple<Long, Double, Double>>>()
        var current = mutableListOf(points[0])
        for (i in 1 until points.size) {
            if (points[i].first - points[i - 1].first <= DESAT_CLUSTER_GAP_MS) {
                current += points[i]
            } else {
                clusters += current
                current = mutableListOf(points[i])
            }
        }
        clusters += current

        return clusters.map { cluster ->
            val start = cluster.first().first
            val end = cluster.last().first
            val nadir = cluster.minOf { it.second }
            val maxDrop = cluster.maxOf { it.third }
            val mid = (start + end) / 2L
            val stage = resolveDominantStage(start, end, mid, segments)
            DesaturationEvent(
                startEpochMs = start,
                endEpochMs = end,
                nadirPct = nadir,
                dropPct = maxDrop,
                dominantStage = stage
            )
        }
    }

    private fun resolveDominantStage(
        startMs: Long,
        endMs: Long,
        midMs: Long,
        segments: List<SleepStageSegment>
    ): SleepStage {
        if (segments.isEmpty()) return SleepStage.LIGHT
        if (endMs > startMs) {
            val overlapByStage = mutableMapOf<SleepStage, Long>()
            for (seg in segments) {
                val overlapStart = maxOf(startMs, seg.startEpochMs)
                val overlapEnd = minOf(endMs, seg.endEpochMs)
                if (overlapEnd > overlapStart) {
                    overlapByStage[seg.stage] = (overlapByStage[seg.stage] ?: 0L) + (overlapEnd - overlapStart)
                }
            }
            overlapByStage.maxByOrNull { it.value }?.key?.let { return it }
        }
        return segments.firstOrNull { midMs in it.startEpochMs..it.endEpochMs }?.stage ?: SleepStage.LIGHT
    }

    private fun computeCircularBedtimeDeviationMin(
        currentMinOfDay: Int?,
        historyMinOfDay: List<Int>
    ): Int? {
        if (currentMinOfDay == null || historyMinOfDay.size < 2) return null
        fun unwrapBedtime(min: Int): Double = if (min < 12 * 60) (min + 1440).toDouble() else min.toDouble()
        val med = SleepBiometricsSanitizer.medianOf(historyMinOfDay.map(::unwrapBedtime))
        return (unwrapBedtime(currentMinOfDay) - med).roundToInt()
    }

    private fun computeCircularWakeDeviationMin(
        currentMinOfDay: Int?,
        historyMinOfDay: List<Int>
    ): Int? {
        if (currentMinOfDay == null || historyMinOfDay.size < 2) return null
        val med = SleepBiometricsSanitizer.medianOf(historyMinOfDay.map { it.toDouble() })
        return (currentMinOfDay.toDouble() - med).roundToInt()
    }
}
