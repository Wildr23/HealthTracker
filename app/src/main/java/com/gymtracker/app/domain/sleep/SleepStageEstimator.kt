package com.gymtracker.app.domain.sleep

import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.sqrt

data class SleepStageEstimateResult(
    val source: SleepStagesSource,
    val segments: List<SleepStageSegment>,
    val epochStages: List<SleepStage>
)

/**
 * Pure-Kotlin PSG-calibrated PulseStages-style 4-state HMM + Viterbi sleep stage estimator.
 *
 * Core pipeline:
 * 1. Detrend overnight HR using a blended robust linear trend + centered 110-min rolling trimmed baseline
 *    so downward-sloping nights (high evening HR cooling toward morning) never invert DEEP into morning.
 * 2. Normalize detrended HR with a clamped trimmed IQR scale, plus compute short 30-min local HR deltas
 *    to catch genuine transient AWAKE spikes at any point in the night.
 * 3. Apply smooth circadian priors and a gentle sleep-onset AWAKE dampener (first 25 min, since OHealth
 *    already trims sleep-onset latency).
 * 4. Apply Respiratory Rate variance and SpO2 measurement-gap proxy strictly as bounded secondary
 *    probability adjustments (raw SpO2 % values are NEVER used here).
 * 5. Decode globally optimal state path with log-space Viterbi HMM and prune isolated 2-min glitches.
 */
object SleepStageEstimator {

    private val stagesOrder = arrayOf(
        SleepStage.AWAKE,
        SleepStage.LIGHT,
        SleepStage.DEEP,
        SleepStage.REM
    )

    fun estimate(
        sanitized: SanitizedSleepData,
        config: SleepEstimatorConfig = SleepEstimatorConfig()
    ): SleepStageEstimateResult {
        val epochs = sanitized.epochs
        if (epochs.isEmpty()) {
            return SleepStageEstimateResult(SleepStagesSource.NONE, emptyList(), emptyList())
        }

        val validHrValues = epochs.mapNotNull { it.hrBpm }
        if (validHrValues.size < config.minValidHrEpochs) {
            return SleepStageEstimateResult(SleepStagesSource.NONE, emptyList(), emptyList())
        }

        val n = epochs.size
        val hrSeries = epochs.map { it.hrBpm }

        // 1. Detrended macro baseline (slope-unbiased at edges):
        // Fit robust trimmed linear trend first, then smooth only the zero-slope linear residuals
        // over a centered 110-min window so monotonic downward slopes never lag at night edges.
        val linearTrend = computeRobustLinearTrend(epochs)
        val linResid = List<Double?>(n) { i ->
            hrSeries[i]?.let { it - linearTrend[i] }
        }
        val rollingCurve = computeCenteredTrimmedMean(linResid, config.macroBaselineHalfEpochs, trimFraction = 0.15)
        val macroBaseline = DoubleArray(n) { i ->
            linearTrend[i] + 0.45 * (rollingCurve[i] ?: 0.0)
        }

        // Short 30-min local baseline (median) and 3-epoch (6-min) smoothed HR to distinguish
        // sustained AWAKE elevations from rapid oscillating REM phasic variability.
        val shortBaseline = computeCenteredRollingMedian(hrSeries, config.shortBaselineHalfEpochs)
        val hrSmooth3 = computeCenteredRollingMean(hrSeries, halfWindow = 1)

        // Detrended HR residuals
        val hrDetrended = arrayOfNulls<Double>(n)
        val validDetrended = mutableListOf<Double>()
        for (i in 0 until n) {
            val hr = hrSeries[i]
            if (hr != null) {
                val resid = hr - macroBaseline[i]
                hrDetrended[i] = resid
                validDetrended += resid
            }
        }

        // Clamped trimmed IQR on detrended HR so flat nights don't over-amplify 1-bpm jitter
        // and extreme spike nights don't crush NREM/REM amplitude
        val rawDetrendedIqr = computeTrimmedIqr(validDetrended)
        val hrScale = rawDetrendedIqr.coerceIn(config.minHrIqr, config.maxHrIqr)

        val hrZs = DoubleArray(n) { i ->
            val resid = hrDetrended[i]
            if (resid != null && resid.isFinite()) (resid / hrScale).coerceIn(-4.0, 4.5) else 0.0
        }

        val hrSmooth3Zs = DoubleArray(n) { i ->
            val sm = hrSmooth3[i]
            if (sm != null && sm.isFinite()) ((sm - macroBaseline[i]) / hrScale).coerceIn(-4.0, 4.5) else hrZs[i]
        }

        val hrShortDeltas = DoubleArray(n) { i ->
            val sm = hrSmooth3[i] ?: hrSeries[i]
            val base = shortBaseline[i] ?: macroBaseline[i]
            if (sm != null && base.isFinite()) sm - base else 0.0
        }

        // Centered local HR variability (14-min window) computed on detrended HR so macro slope doesn't inflate std
        val hrRollingStd = computeCenteredRollingStd(hrDetrended.toList(), config.rollingWindowHalfEpochs)
        val validHrStds = hrRollingStd.filterNotNull()
        val hrStdMed = if (validHrStds.isNotEmpty()) {
            SleepBiometricsSanitizer.medianOf(validHrStds).coerceIn(0.75, 4.5)
        } else {
            1.4
        }

        // Epoch-to-epoch HR jump for sharp awakening spike detection
        val hrDeltas = DoubleArray(n)
        var lastValidHr: Double? = null
        for (i in 0 until n) {
            val cur = hrSeries[i]
            hrDeltas[i] = if (cur != null && lastValidHr != null) cur - lastValidHr else 0.0
            if (cur != null) lastValidHr = cur
        }

        // Secondary Respiratory Rate features (bounded adjustment only)
        val useRr = sanitized.isRrTimeSeriesUsable
        val validRrValues = if (useRr) epochs.mapNotNull { it.rrRpm } else emptyList()
        val rrReady = useRr && validRrValues.size >= 4
        val rrMed = if (rrReady) SleepBiometricsSanitizer.medianOf(validRrValues) else 0.0
        val rrIqr = if (rrReady) max(computeTrimmedIqr(validRrValues), config.minRrIqr) else 1.0
        val rrRollingStd = if (rrReady) {
            computeCenteredRollingStd(epochs.map { it.rrRpm }, config.rollingWindowHalfEpochs)
        } else {
            arrayOfNulls<Double>(n)
        }
        val validRrStds = rrRollingStd.filterNotNull()
        val rrStdMed = if (validRrStds.isNotEmpty()) {
            SleepBiometricsSanitizer.medianOf(validRrStds).coerceAtLeast(0.25)
        } else {
            0.5
        }

        val maxRrAdj = config.maxRrLogitAdjustment

        // 2. Build finite calibrated log-emission probabilities [epoch][state]
        val logEmissions = Array(n) { i ->
            val ep = epochs[i]
            if (ep.isForcedAwakeGap) {
                doubleArrayOf(0.0, -50.0, -60.0, -60.0)
            } else if (ep.hrMissing || ep.hrBpm == null) {
                val neutral = -ln(4.0)
                doubleArrayOf(neutral, neutral, neutral, neutral)
            } else {
                val hrZ = hrZs[i]
                val hrSmoothZ = hrSmooth3Zs[i]
                val hrStd = hrRollingStd[i] ?: hrStdMed
                val hrStdRatio = hrStd / hrStdMed
                val hrDelta = hrDeltas[i]
                val hrShortDelta = hrShortDeltas[i]
                val hrShortZ = (hrShortDelta / hrScale).coerceIn(-3.5, 4.5)
                val tNorm = ep.tNorm.coerceIn(0.0, 1.0)
                val elapsedMin = ((ep.centerEpochMs - sanitized.sleepStartEpochMs) / 60_000L).toDouble()

                val rrRpm = ep.rrRpm
                val rrZ = if (rrReady && rrRpm != null) ((rrRpm - rrMed) / rrIqr).coerceIn(-3.0, 3.0) else null
                val rrStd = if (rrReady) rrRollingStd[i] else null

                // --- 0: AWAKE (sustained 6-min short-baseline elevation + sharp spike + optional SpO2 gap) ---
                var sAwake = -1.10
                val effectiveAwakeZ = max(hrSmoothZ, hrShortZ)
                if (effectiveAwakeZ > config.awakeHrZThreshold) {
                    sAwake += 2.15 + 1.25 * (effectiveAwakeZ - config.awakeHrZThreshold).coerceAtMost(2.6)
                } else if (effectiveAwakeZ > 0.65) {
                    sAwake += 0.50 * (effectiveAwakeZ - 0.65)
                } else if (hrSmoothZ < -0.10 && hrShortDelta < 2.5) {
                    sAwake -= 1.65
                }
                if (hrShortDelta >= config.awakeShortDeltaBpm) {
                    sAwake += 1.45 + 0.15 * (hrShortDelta - config.awakeShortDeltaBpm).coerceAtMost(12.0)
                }
                if (hrDelta >= config.awakeHrDeltaBpm && hrShortDelta >= 4.5 && hrStdRatio >= 0.85) {
                    sAwake += 1.85
                }
                if (hrStdRatio > 1.55 && effectiveAwakeZ > 0.65) {
                    sAwake += 0.65
                }
                // Gentle onset dampener for the first 25 min unless HR spike is unmistakable
                if (elapsedMin < config.onsetAwakeDampenerMinutes && hrShortDelta < 11.0 && hrSmoothZ < 1.8) {
                    sAwake += config.onsetAwakeDampenerLogit
                }
                // Slight natural rise near final wake
                if (tNorm > 0.92 && hrShortDelta > 3.0) {
                    sAwake += 0.35
                }
                if (ep.hasSpo2Gap) {
                    sAwake += config.awakeSpo2GapBoost
                }
                if (rrZ != null && rrStd != null) {
                    val rrAwakeAdj = if (rrZ > 0.9 || rrStd > rrStdMed * 1.45) config.awakeIrregularRrBoost else 0.0
                    sAwake += rrAwakeAdj.coerceIn(-maxRrAdj, maxRrAdj)
                }

                // --- 2: DEEP (meaningful low detrended HR trough + low local HR variability + smooth early-night circadian prior) ---
                val hrResidBpm = hrDetrended[i] ?: 0.0
                var sDeep = -0.05
                if (hrZ < config.deepHrZThreshold && hrResidBpm <= -config.deepMinDropBpm) {
                    sDeep += 1.95 + 1.25 * (config.deepHrZThreshold - hrZ).coerceAtMost(2.2)
                } else if (hrZ < config.deepHrZThreshold * 0.65 && hrResidBpm <= -config.deepMinDropBpm * 0.7) {
                    sDeep += 0.65
                } else if (hrZ > 0.25) {
                    sDeep -= 2.35
                } else {
                    sDeep -= 0.55
                }
                if (hrStdRatio <= 0.82 && hrResidBpm <= -config.deepMinDropBpm * 0.5) {
                    sDeep += 1.45
                } else if (hrStdRatio <= 0.95 && hrZ < -0.35 && hrResidBpm <= -config.deepMinDropBpm * 0.7) {
                    sDeep += 0.55
                } else if (hrStdRatio > 1.25) {
                    sDeep -= 1.40
                }
                // Smooth circadian DEEP curve: strong first half, strongly discouraged in late morning
                sDeep += computeDeepCircadianPrior(tNorm, config)
                if (hrShortDelta >= config.awakeShortDeltaBpm * 0.75) {
                    sDeep -= 1.60
                }
                if (ep.hasSpo2Gap) {
                    sDeep -= 1.15
                }
                if (rrZ != null && rrStd != null) {
                    val rrDeepAdj = when {
                        rrZ <= 0.05 && rrStd <= rrStdMed * 0.95 -> config.deepRrBoost
                        rrStd > rrStdMed * 1.30 -> -0.55
                        else -> 0.0
                    }
                    sDeep += rrDeepAdj.coerceIn(-maxRrAdj, maxRrAdj)
                }

                // --- 3: REM (moderate smoothed HR + elevated local HR variability + late-night circadian prior) ---
                var sRem = -0.20
                val meetsAwakeCriteria = effectiveAwakeZ > config.awakeHrZThreshold + 0.25 ||
                    hrShortDelta >= config.awakeShortDeltaBpm + 1.5 ||
                    (hrDelta >= config.awakeHrDeltaBpm && hrShortDelta >= 5.5)
                if (hrSmoothZ in config.remHrZMin..config.remHrZMax) {
                    sRem += 1.25
                } else if (hrSmoothZ > config.remHrZMax + 0.45) {
                    sRem -= 1.90
                } else if (hrSmoothZ < -0.55) {
                    sRem -= 1.05
                }
                if (hrStdRatio > 1.10 && !meetsAwakeCriteria) {
                    sRem += 1.75
                } else if (hrStdRatio < 0.72) {
                    sRem -= 0.95
                }
                // Smooth circadian REM curve: suppressed early, rises in second half of night
                sRem += computeRemCircadianPrior(tNorm, config)
                if (ep.hasSpo2Gap) {
                    sRem -= 0.45
                }
                if (rrStd != null && !meetsAwakeCriteria) {
                    val rrRemAdj = when {
                        rrStd > rrStdMed * 1.12 -> config.remRrBoost
                        rrStd < rrStdMed * 0.75 -> -0.45
                        else -> 0.0
                    }
                    sRem += rrRemAdj.coerceIn(-maxRrAdj, maxRrAdj)
                }

                // --- 1: LIGHT (physiological baseline & transition stage) ---
                var sLight = 0.85
                if (hrSmoothZ in -0.45..0.70 && abs(hrShortDelta) < config.awakeShortDeltaBpm) {
                    sLight += 0.60
                } else if (effectiveAwakeZ > 1.30 || hrShortDelta >= config.awakeShortDeltaBpm + 1.0) {
                    sLight -= 1.25
                }
                if (hrStdRatio in 0.65..1.35) {
                    sLight += 0.35
                }

                logSoftmax(doubleArrayOf(sAwake, sLight, sDeep, sRem))
            }
        }

        // 3. Viterbi decoding in log-space
        val k = stagesOrder.size
        val logInit = DoubleArray(k) { s -> ln(config.initialProbs[s].coerceAtLeast(1e-9)) }
        val logTrans = Array(k) { from ->
            DoubleArray(k) { to -> ln(config.transitionMatrix[from][to].coerceAtLeast(1e-9)) }
        }

        val dp = Array(n) { DoubleArray(k) }
        val back = Array(n) { IntArray(k) }
        for (s in 0 until k) {
            dp[0][s] = logInit[s] + logEmissions[0][s]
        }
        for (t in 1 until n) {
            for (cur in 0 until k) {
                var bestVal = Double.NEGATIVE_INFINITY
                var bestPrev = 0
                for (prev in 0 until k) {
                    val cand = dp[t - 1][prev] + logTrans[prev][cur]
                    if (cand > bestVal) {
                        bestVal = cand
                        bestPrev = prev
                    }
                }
                dp[t][cur] = bestVal + logEmissions[t][cur]
                back[t][cur] = bestPrev
            }
        }

        val pathIndices = IntArray(n)
        var bestLast = 0
        for (s in 1 until k) {
            if (dp[n - 1][s] > dp[n - 1][bestLast]) bestLast = s
        }
        pathIndices[n - 1] = bestLast
        for (t in (n - 1) downTo 1) {
            pathIndices[t - 1] = back[t][pathIndices[t]]
        }

        // 4. Post-processing: prune single-epoch (2-min) glitches while preserving genuine HR-surge or gap AWAKEs
        val cleanedIndices = pathIndices.copyOf()
        for (i in 1 until n - 1) {
            val prev = cleanedIndices[i - 1]
            val cur = cleanedIndices[i]
            val next = cleanedIndices[i + 1]
            if (cur != prev && cur != next && prev == next) {
                val keepAwake = cur == 0 && (
                    epochs[i].isForcedAwakeGap ||
                        hrDeltas[i] >= config.awakeHrDeltaBpm ||
                        hrShortDeltas[i] >= config.awakeShortDeltaBpm ||
                        hrZs[i] > 1.25
                    )
                if (!keepAwake) {
                    cleanedIndices[i] = prev
                }
            } else if (cur != prev && cur != next && (cur == 2 || cur == 3)) {
                cleanedIndices[i] = prev
            }
        }

        val finalStages = cleanedIndices.map { stagesOrder[it] }
        val segments = mergeEpochsToSegments(
            sleepStartEpochMs = sanitized.sleepStartEpochMs,
            sleepEndEpochMs = sanitized.sleepEndEpochMs,
            epochStages = finalStages
        )

        val source = if (sanitized.isRrTimeSeriesUsable) {
            SleepStagesSource.ESTIMATED_HR_RR
        } else {
            SleepStagesSource.ESTIMATED_HR_ONLY
        }

        return SleepStageEstimateResult(
            source = source,
            segments = segments,
            epochStages = finalStages
        )
    }

    private fun computeDeepCircadianPrior(tNorm: Double, config: SleepEstimatorConfig): Double {
        return when {
            tNorm <= 0.40 -> config.deepEarlyBonus
            tNorm < config.deepEarlyCutoffTNorm -> {
                val frac = (tNorm - 0.40) / (config.deepEarlyCutoffTNorm - 0.40).coerceAtLeast(0.05)
                config.deepEarlyBonus * (1.0 - frac) + 0.15 * frac
            }
            tNorm < 0.72 -> {
                val frac = (tNorm - config.deepEarlyCutoffTNorm) / (0.72 - config.deepEarlyCutoffTNorm).coerceAtLeast(0.05)
                0.15 * (1.0 - frac) + config.deepLatePenalty * frac
            }
            else -> config.deepLatePenalty - 0.45 * ((tNorm - 0.72) / 0.28).coerceIn(0.0, 1.0)
        }
    }

    private fun computeRemCircadianPrior(tNorm: Double, config: SleepEstimatorConfig): Double {
        return when {
            tNorm <= 0.22 -> config.remEarlyPenalty - 0.35
            tNorm < config.remLateCutoffTNorm -> {
                val frac = (tNorm - 0.22) / (config.remLateCutoffTNorm - 0.22).coerceAtLeast(0.05)
                config.remEarlyPenalty * (1.0 - frac)
            }
            tNorm < 0.60 -> {
                val frac = (tNorm - config.remLateCutoffTNorm) / (0.60 - config.remLateCutoffTNorm).coerceAtLeast(0.05)
                config.remLateBonus * frac
            }
            else -> config.remLateBonus + 0.20 * ((tNorm - 0.60) / 0.40).coerceIn(0.0, 1.0)
        }
    }

    /**
     * Fits a 2-pass residual-trimmed least-squares linear trend across the night.
     * Trimming by Pass-1 residual (rather than raw global percentiles) excludes transient AWAKE
     * spikes without clipping the true start/end of a downward-sloping overnight HR curve.
     */
    private fun computeRobustLinearTrend(epochs: List<SleepEpoch>): DoubleArray {
        val validPairs = epochs.mapIndexedNotNull { idx, ep ->
            ep.hrBpm?.let { idx.toDouble() to it }
        }
        if (validPairs.isEmpty()) return DoubleArray(epochs.size) { 60.0 }
        val med = SleepBiometricsSanitizer.medianOf(validPairs.map { it.second })
        if (validPairs.size < 6) return DoubleArray(epochs.size) { med }

        fun fitOls(pairs: List<Pair<Double, Double>>): Pair<Double, Double> {
            val meanX = pairs.map { it.first }.average()
            val meanY = pairs.map { it.second }.average()
            var cov = 0.0
            var varX = 0.0
            for ((x, y) in pairs) {
                val dx = x - meanX
                cov += dx * (y - meanY)
                varX += dx * dx
            }
            val slope = if (varX > 1e-6) (cov / varX) else 0.0
            val intercept = meanY - slope * meanX
            return intercept to slope
        }

        // Pass 1: initial fit across all valid samples
        val (a1, b1) = fitOls(validPairs)
        val absResids = validPairs.map { (x, y) -> abs(y - (a1 + b1 * x)) }
        val mad = SleepBiometricsSanitizer.medianOf(absResids).coerceAtLeast(1.5)
        val cutoff = max(7.5, 2.5 * mad)

        // Pass 2: refit excluding only transient residual outliers (e.g., AWAKE surges)
        val inliers = validPairs.filter { (x, y) -> abs(y - (a1 + b1 * x)) <= cutoff }
            .takeIf { it.size >= 4 } ?: validPairs
        val (a2, b2) = fitOls(inliers)

        return DoubleArray(epochs.size) { i ->
            val v = a2 + b2 * i
            if (v.isFinite()) v else med
        }
    }

    private fun computeCenteredTrimmedMean(
        series: List<Double?>,
        halfWindow: Int,
        trimFraction: Double
    ): Array<Double?> {
        val out = arrayOfNulls<Double>(series.size)
        for (i in series.indices) {
            val from = (i - halfWindow).coerceAtLeast(0)
            val to = (i + halfWindow).coerceAtMost(series.lastIndex)
            val window = (from..to).mapNotNull { series[it] }.sorted()
            if (window.isNotEmpty()) {
                val trim = (window.size * trimFraction).toInt().coerceAtMost((window.size - 1) / 2)
                val sub = window.subList(trim, window.size - trim)
                out[i] = sub.average()
            }
        }
        return out
    }

    private fun computeCenteredRollingMedian(
        series: List<Double?>,
        halfWindow: Int
    ): Array<Double?> {
        val out = arrayOfNulls<Double>(series.size)
        for (i in series.indices) {
            val from = (i - halfWindow).coerceAtLeast(0)
            val to = (i + halfWindow).coerceAtMost(series.lastIndex)
            val window = (from..to).mapNotNull { series[it] }
            if (window.isNotEmpty()) {
                out[i] = SleepBiometricsSanitizer.medianOf(window)
            }
        }
        return out
    }

    private fun computeCenteredRollingMean(
        series: List<Double?>,
        halfWindow: Int
    ): Array<Double?> {
        val out = arrayOfNulls<Double>(series.size)
        for (i in series.indices) {
            val from = (i - halfWindow).coerceAtLeast(0)
            val to = (i + halfWindow).coerceAtMost(series.lastIndex)
            val window = (from..to).mapNotNull { series[it] }
            if (window.isNotEmpty()) {
                out[i] = window.average()
            }
        }
        return out
    }

    private fun mergeEpochsToSegments(
        sleepStartEpochMs: Long,
        sleepEndEpochMs: Long,
        epochStages: List<SleepStage>
    ): List<SleepStageSegment> {
        if (epochStages.isEmpty()) return emptyList()
        val out = mutableListOf<SleepStageSegment>()
        var runStage = epochStages[0]
        var runStart = sleepStartEpochMs
        for (i in 1 until epochStages.size) {
            if (epochStages[i] != runStage) {
                val boundary = minOf(sleepEndEpochMs, sleepStartEpochMs + i * SleepBiometricsSanitizer.EPOCH_DURATION_MS)
                if (boundary > runStart) {
                    out += SleepStageSegment(runStage, runStart, boundary)
                }
                runStage = epochStages[i]
                runStart = boundary
            }
        }
        if (sleepEndEpochMs > runStart) {
            out += SleepStageSegment(runStage, runStart, sleepEndEpochMs)
        }
        return out
    }

    private fun logSoftmax(scores: DoubleArray): DoubleArray {
        val sanitized = DoubleArray(scores.size) { i -> if (scores[i].isFinite()) scores[i] else 0.0 }
        val maxVal = sanitized.maxOrNull() ?: 0.0
        var sumExp = 0.0
        for (s in sanitized) {
            sumExp += exp((s - maxVal).coerceIn(-60.0, 0.0))
        }
        val logZ = maxVal + ln(sumExp.coerceAtLeast(1e-12))
        return DoubleArray(sanitized.size) { i ->
            val v = sanitized[i] - logZ
            if (v.isFinite()) v else -ln(sanitized.size.toDouble())
        }
    }

    private fun computeTrimmedIqr(values: List<Double>): Double {
        if (values.size < 4) return 0.0
        val sorted = values.filter { it.isFinite() }.sorted()
        if (sorted.size < 4) return 0.0
        // Trim extreme 5% spikes before computing Q3 - Q1
        val trim = (sorted.size * 0.05).toInt().coerceAtMost((sorted.size - 4) / 2)
        val trimmed = sorted.subList(trim, sorted.size - trim)
        val q1 = trimmed[(trimmed.size * 0.25).toInt().coerceIn(0, trimmed.lastIndex)]
        val q3 = trimmed[(trimmed.size * 0.75).toInt().coerceIn(0, trimmed.lastIndex)]
        return (q3 - q1).coerceAtLeast(0.0)
    }

    private fun computeCenteredRollingStd(
        series: List<Double?>,
        halfWindow: Int
    ): Array<Double?> {
        val out = arrayOfNulls<Double>(series.size)
        for (i in series.indices) {
            val from = (i - halfWindow).coerceAtLeast(0)
            val to = (i + halfWindow).coerceAtMost(series.lastIndex)
            val window = (from..to).mapNotNull { series[it] }
            if (window.size >= 2) {
                val mean = window.average()
                val variance = window.sumOf { (it - mean) * (it - mean) } / window.size
                out[i] = sqrt(variance.coerceAtLeast(0.0))
            }
        }
        return out
    }
}
