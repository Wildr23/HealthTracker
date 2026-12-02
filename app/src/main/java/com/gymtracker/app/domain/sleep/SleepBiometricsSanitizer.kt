package com.gymtracker.app.domain.sleep

import kotlin.math.abs
import kotlin.math.ceil

/**
 * Pure-Kotlin biometric sanitizer and uniform 2-minute epoch grid builder.
 * Handles outlier rejection, the OHealth RespiratoryRateRecord x10 bug, sampling density gating,
 * short-gap HR interpolation, and SpO2 measurement-gap movement proxying (without using raw SpO2 %).
 */
object SleepBiometricsSanitizer {

    const val EPOCH_DURATION_MS = 120_000L
    private const val MAX_HR_GAP_INTERP_MS = 6 * 60_000L
    private const val MAX_RR_NEAREST_MS = 15 * 60_000L
    private const val MIN_RR_IN_SLEEP_SAMPLES = 6
    private const val MAX_RR_MEDIAN_INTERVAL_MIN = 15.0
    private const val MIN_SPO2_IN_SLEEP_SAMPLES = 8
    private const val MAX_SPO2_MEDIAN_INTERVAL_MIN = 15.0
    private const val SPO2_GAP_MULTIPLIER = 1.8

    fun normalizeRrSample(rawRate: Double): Pair<Double, Boolean>? {
        if (!rawRate.isFinite()) return null
        val wasScaled = rawRate > 50.0
        val normalized = if (wasScaled) rawRate / 10.0 else rawRate
        return if (normalized in 6.0..40.0) normalized to wasScaled else null
    }

    fun sanitize(raw: OvernightSleepRawData): SanitizedSleepData {
        val startMs = raw.sleepStartEpochMs
        val endMs = raw.sleepEndEpochMs.coerceAtLeast(startMs + EPOCH_DURATION_MS)

        val validHr = deduplicateAndSort(
            raw.hrSamples.filter { it.value.isFinite() && it.value in 30.0..220.0 }
        )

        var wasRrScaledDown = false
        val validRr = deduplicateAndSort(
            raw.rrSamples.mapNotNull { s ->
                val (norm, scaled) = normalizeRrSample(s.value) ?: return@mapNotNull null
                if (scaled) wasRrScaledDown = true
                TimestampedValue(s.epochMs, norm)
            }
        )

        val validSpo2 = deduplicateAndSort(
            raw.spo2Samples.filter { it.value.isFinite() && it.value in 70.0..100.0 }
        )

        val hrInSleep = validHr.filter { it.epochMs in startMs..endMs }
        val rrInSleep = validRr.filter { it.epochMs in startMs..endMs }
        val spo2InSleep = validSpo2.filter { it.epochMs in startMs..endMs }

        val hrMedIntMin = computeMedianIntervalMin(hrInSleep)
        val rrMedIntMin = computeMedianIntervalMin(rrInSleep)
        val spo2MedIntMin = computeMedianIntervalMin(spo2InSleep)

        val isRrTimeSeriesUsable =
            rrInSleep.size >= MIN_RR_IN_SLEEP_SAMPLES &&
                rrMedIntMin != null &&
                rrMedIntMin <= MAX_RR_MEDIAN_INTERVAL_MIN

        val isSpo2GapProxyUsable =
            spo2InSleep.size >= MIN_SPO2_IN_SLEEP_SAMPLES &&
                spo2MedIntMin != null &&
                spo2MedIntMin <= MAX_SPO2_MEDIAN_INTERVAL_MIN

        val spo2GapThresholdMs = if (isSpo2GapProxyUsable) {
            SPO2_GAP_MULTIPLIER * spo2MedIntMin!! * 60_000.0
        } else {
            Double.POSITIVE_INFINITY
        }

        val numEpochs = ceil((endMs - startMs).toDouble() / EPOCH_DURATION_MS.toDouble())
            .toInt()
            .coerceAtLeast(1)

        // Step 1: bucket observed HR medians per 2-min epoch
        val bucketMedians = arrayOfNulls<Double>(numEpochs)
        val bucketSampleTimes = arrayOfNulls<Long>(numEpochs)
        for (i in 0 until numEpochs) {
            val eStart = startMs + i * EPOCH_DURATION_MS
            val eEnd = minOf(endMs, eStart + EPOCH_DURATION_MS)
            val inBucket = validHr.filter { it.epochMs in eStart until eEnd || (i == numEpochs - 1 && it.epochMs == endMs) }
            if (inBucket.isNotEmpty()) {
                bucketMedians[i] = medianOf(inBucket.map { it.value })
                bucketSampleTimes[i] = inBucket.map { it.epochMs }.average().toLong()
            }
        }

        // Step 2: linearly interpolate HR across short gaps (<= 6 min between observed buckets)
        val observedIndices = (0 until numEpochs).filter { bucketMedians[it] != null }
        val interpolatedHr = bucketMedians.copyOf()
        for (k in 0 until observedIndices.lastIndex) {
            val leftIdx = observedIndices[k]
            val rightIdx = observedIndices[k + 1]
            if (rightIdx - leftIdx > 1) {
                val leftTime = bucketSampleTimes[leftIdx] ?: (startMs + leftIdx * EPOCH_DURATION_MS + EPOCH_DURATION_MS / 2)
                val rightTime = bucketSampleTimes[rightIdx] ?: (startMs + rightIdx * EPOCH_DURATION_MS + EPOCH_DURATION_MS / 2)
                if (rightTime - leftTime <= MAX_HR_GAP_INTERP_MS) {
                    val vLeft = bucketMedians[leftIdx]!!
                    val vRight = bucketMedians[rightIdx]!!
                    val span = (rightIdx - leftIdx).toDouble()
                    for (m in (leftIdx + 1) until rightIdx) {
                        val frac = (m - leftIdx) / span
                        interpolatedHr[m] = vLeft + (vRight - vLeft) * frac
                    }
                }
            }
        }

        // Step 3: assemble uniform epoch grid
        val epochs = (0 until numEpochs).map { i ->
            val eStart = startMs + i * EPOCH_DURATION_MS
            val eEnd = minOf(endMs, eStart + EPOCH_DURATION_MS)
            val centerMs = (eStart + eEnd) / 2L
            val tNorm = if (numEpochs <= 1) 0.5 else i.toDouble() / (numEpochs - 1).toDouble()
            val hr = interpolatedHr[i]
            val rr = if (isRrTimeSeriesUsable) interpolateOrNearest(validRr, centerMs, MAX_RR_NEAREST_MS) else null
            val spo2Gap = if (isSpo2GapProxyUsable) {
                val nearestDistMs = nearestDistanceMs(validSpo2, centerMs)
                nearestDistMs > spo2GapThresholdMs
            } else false
            val forcedAwake = raw.interSessionAwakeGaps.any { (gs, ge) -> centerMs in gs until ge }

            SleepEpoch(
                index = i,
                centerEpochMs = centerMs,
                tNorm = tNorm,
                hrBpm = hr,
                hrMissing = hr == null,
                rrRpm = rr,
                hasSpo2Gap = spo2Gap,
                isForcedAwakeGap = forcedAwake
            )
        }

        return SanitizedSleepData(
            sleepStartEpochMs = startMs,
            sleepEndEpochMs = endMs,
            epochs = epochs,
            validHrSamples = validHr,
            validRrSamples = validRr,
            validSpo2Samples = validSpo2,
            hrInSleepCount = hrInSleep.size,
            rrInSleepCount = rrInSleep.size,
            spo2InSleepCount = spo2InSleep.size,
            hrMedianIntervalMin = hrMedIntMin,
            rrMedianIntervalMin = rrMedIntMin,
            spo2MedianIntervalMin = spo2MedIntMin,
            wasRrScaledDown = wasRrScaledDown,
            isRrTimeSeriesUsable = isRrTimeSeriesUsable,
            isSpo2GapProxyUsable = isSpo2GapProxyUsable
        )
    }

    private fun deduplicateAndSort(samples: List<TimestampedValue>): List<TimestampedValue> {
        if (samples.isEmpty()) return emptyList()
        return samples
            .groupBy { it.epochMs }
            .entries
            .sortedBy { it.key }
            .map { (ts, grp) ->
                TimestampedValue(ts, grp.map { it.value }.average())
            }
    }

    private fun computeMedianIntervalMin(sortedSamples: List<TimestampedValue>): Double? {
        if (sortedSamples.size < 2) return null
        val diffsMin = sortedSamples.zipWithNext { a, b -> (b.epochMs - a.epochMs) / 60_000.0 }
            .filter { it > 0.0 }
        if (diffsMin.isEmpty()) return null
        return medianOf(diffsMin)
    }

    private fun interpolateOrNearest(
        sorted: List<TimestampedValue>,
        targetMs: Long,
        maxDistMs: Long
    ): Double? {
        if (sorted.isEmpty()) return null
        val idx = sorted.binarySearchBy(targetMs) { it.epochMs }
        if (idx >= 0) return sorted[idx].value
        val insertPos = -idx - 1
        val left = sorted.getOrNull(insertPos - 1)
        val right = sorted.getOrNull(insertPos)
        if (left != null && right != null) {
            val dl = targetMs - left.epochMs
            val dr = right.epochMs - targetMs
            if (dl <= maxDistMs && dr <= maxDistMs && right.epochMs > left.epochMs) {
                val frac = dl.toDouble() / (right.epochMs - left.epochMs).toDouble()
                return left.value + (right.value - left.value) * frac
            }
        }
        val best = listOfNotNull(left, right).minByOrNull { abs(it.epochMs - targetMs) } ?: return null
        return if (abs(best.epochMs - targetMs) <= maxDistMs) best.value else null
    }

    private fun nearestDistanceMs(sorted: List<TimestampedValue>, targetMs: Long): Double {
        if (sorted.isEmpty()) return Double.POSITIVE_INFINITY
        val idx = sorted.binarySearchBy(targetMs) { it.epochMs }
        if (idx >= 0) return 0.0
        val insertPos = -idx - 1
        val dLeft = sorted.getOrNull(insertPos - 1)?.let { abs(targetMs - it.epochMs).toDouble() } ?: Double.POSITIVE_INFINITY
        val dRight = sorted.getOrNull(insertPos)?.let { abs(it.epochMs - targetMs).toDouble() } ?: Double.POSITIVE_INFINITY
        return minOf(dLeft, dRight)
    }

    internal fun medianOf(values: List<Double>): Double {
        val s = values.sorted()
        val n = s.size
        return if (n % 2 == 1) s[n / 2] else (s[n / 2 - 1] + s[n / 2]) / 2.0
    }
}
