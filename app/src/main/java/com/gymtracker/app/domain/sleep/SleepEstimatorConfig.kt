package com.gymtracker.app.domain.sleep

/**
 * Immutable hyperparameter and HMM configuration for PSG-calibrated PulseStages-style
 * heart-rate sleep stage estimation with bounded secondary RR / SpO2-gap refinement.
 */
data class SleepEstimatorConfig(
    val minValidHrEpochs: Int = 4,
    // Short local window for HR variability & transient AWAKE spike detection (7 epochs = 14 min; 15 epochs = 30 min)
    val rollingWindowHalfEpochs: Int = 3,
    val shortBaselineHalfEpochs: Int = 7, // 15 epochs = 30 min centered window for transient AWAKE baseline
    val macroBaselineHalfEpochs: Int = 27, // 55 epochs = 110 min centered window (90-120 min ultradian detrending)
    val onsetAwakeDampenerMinutes: Int = 25, // OHealth trims sleep-onset latency; dampen false initial AWAKE
    val onsetAwakeDampenerLogit: Double = -0.85,
    val minHrIqr: Double = 2.8,
    val maxHrIqr: Double = 10.5,
    val minRrIqr: Double = 0.8,

    // Smooth circadian priors across normalized sleep progression tNorm in [0.0, 1.0]
    val deepEarlyCutoffTNorm: Double = 0.55,
    val remLateCutoffTNorm: Double = 0.35,
    val deepEarlyBonus: Double = 0.95,
    val deepLatePenalty: Double = -1.35,
    val remEarlyPenalty: Double = -0.65,
    val remLateBonus: Double = 0.95,

    // Emission weights (calibrated HR core)
    val awakeHrZThreshold: Double = 1.05,
    val awakeHrDeltaBpm: Double = 7.5,
    val awakeShortDeltaBpm: Double = 7.0,
    val awakeSpo2GapBoost: Double = 0.95,
    val deepHrZThreshold: Double = -0.55,
    val deepMinDropBpm: Double = 1.8,
    val remHrZMin: Double = -0.30,
    val remHrZMax: Double = 0.85,

    // Bounded secondary RR refinement (clamped so RR sharpens DEEP/REM without overpowering HR)
    val maxRrLogitAdjustment: Double = 0.65,
    val awakeIrregularRrBoost: Double = 0.45,
    val deepRrBoost: Double = 0.60,
    val remRrBoost: Double = 0.65,

    // Initial state probabilities (AWAKE, LIGHT, DEEP, REM)
    // Lower AWAKE initial prior because OHealth already trims sleep-onset latency
    val initialProbs: DoubleArray = doubleArrayOf(0.28, 0.58, 0.12, 0.02),

    // Row-major 4x4 transition probabilities [from][to] in order: AWAKE(0), LIGHT(1), DEEP(2), REM(3)
    val transitionMatrix: Array<DoubleArray> = arrayOf(
        // From AWAKE: stays awake or enters light; strongly penalized against jumping straight to DEEP/REM
        doubleArrayOf(0.82, 0.165, 0.005, 0.010),
        // From LIGHT: high stay, smooth entry into DEEP or REM, moderate chance of awakening
        doubleArrayOf(0.055, 0.84, 0.055, 0.050),
        // From DEEP: high inertia; exits primarily via LIGHT, strong penalty for DEEP -> REM
        doubleArrayOf(0.02, 0.115, 0.86, 0.005),
        // From REM: high inertia; exits via LIGHT or brief awakening, strong penalty for REM -> DEEP
        doubleArrayOf(0.04, 0.085, 0.005, 0.87)
    )
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is SleepEstimatorConfig) return false
        return minValidHrEpochs == other.minValidHrEpochs &&
            rollingWindowHalfEpochs == other.rollingWindowHalfEpochs &&
            shortBaselineHalfEpochs == other.shortBaselineHalfEpochs &&
            macroBaselineHalfEpochs == other.macroBaselineHalfEpochs &&
            minHrIqr == other.minHrIqr &&
            maxHrIqr == other.maxHrIqr &&
            minRrIqr == other.minRrIqr &&
            initialProbs.contentEquals(other.initialProbs) &&
            transitionMatrix.contentDeepEquals(other.transitionMatrix)
    }

    override fun hashCode(): Int {
        var result = minValidHrEpochs
        result = 31 * result + rollingWindowHalfEpochs
        result = 31 * result + shortBaselineHalfEpochs
        result = 31 * result + macroBaselineHalfEpochs
        result = 31 * result + minHrIqr.hashCode()
        result = 31 * result + maxHrIqr.hashCode()
        result = 31 * result + minRrIqr.hashCode()
        result = 31 * result + initialProbs.contentHashCode()
        result = 31 * result + transitionMatrix.contentDeepHashCode()
        return result
    }
}
