package com.gymtracker.app.data.health

import com.gymtracker.app.data.db.CalorieKind
import java.time.Instant
import java.time.LocalDate

enum class HcSdkAvailability {
    AVAILABLE,
    UPDATE_REQUIRED,
    UNAVAILABLE
}

data class HcPermissionState(
    val sdkAvailability: HcSdkAvailability,
    val coreReadGranted: Boolean,
    val historyGranted: Boolean,
    val historySupported: Boolean,
    val backgroundGranted: Boolean,
    val backgroundSupported: Boolean,
    val distanceReadGranted: Boolean = false,
    val skinTempReadGranted: Boolean = false,
    val bodyTempReadGranted: Boolean = false,
    val scaleWriteGranted: Boolean = false
)

data class HcScaleWritePayload(
    val dateIso: String,
    val capturedAtEpochSec: Long,
    val weightKg: Double,
    val fatPercent: Double? = null,
    val leanBodyMassKg: Double? = null,
    val boneMassKg: Double? = null,
    val waterPercent: Double? = null,
    val bmrKcal: Int? = null,
    val deviceName: String? = null
)

data class HcOriginInfo(
    val packageName: String,
    val sessionCount: Int,
    val hrRecordCount: Int,
    val isLikelyOHealth: Boolean
)

data class HcSession(
    val id: String,
    val startTime: Instant,
    val endTime: Instant,
    val title: String?,
    val exerciseTypeName: String,
    val originPackage: String
)

data class HcHrSample(
    val time: Instant,
    val bpm: Int
)

data class HcSpo2Sample(
    val time: Instant,
    val percent: Double
)

data class HcCalorieSlice(
    val startTime: Instant,
    val endTime: Instant,
    val kcal: Double,
    val kind: CalorieKind
)

data class HcTodaySummary(
    val date: LocalDate,
    val steps: Long?,
    val distanceKm: Double? = null,
    val activeKcal: Double?,
    val workoutMinutes: Long?,
    val sleepMinutes: Long?,
    val latestSpo2Percent: Double?,
    val latestRestingHr: Int?,
    val isRestingHrEstimated: Boolean = false,
    val dailyHrAvg: Int? = null,
    val dailyHrMin: Int? = null,
    val dailyHrMax: Int? = null,
    val latestWeightKg: Double?
)

data class HcDailyActivity(
    val date: LocalDate,
    val steps: Long,
    val distanceKm: Double,
    val activeKcal: Double,
    val workoutMinutes: Long
)

data class HcDailyVitals(
    val date: LocalDate,
    val sleepMinutes: Int?,
    val restingHr: Int?,
    val isRestingHrEstimated: Boolean = false,
    val spo2Avg: Double?,
    val wristTempDeltaC: Double?,
    val steps: Int?,
    val activeKcal: Double?
)

data class HcWatchActivity(
    val id: String,
    val startTime: Instant,
    val endTime: Instant,
    val durationSec: Long,
    val title: String?,
    val exerciseTypeName: String,
    val originPackage: String,
    val distanceKm: Double?,
    val activeKcal: Double?,
    val totalKcal: Double?,
    val avgHr: Int?,
    val minHr: Int? = null,
    val maxHr: Int?,
    val steps: Long?
)

interface HealthDataSource {
    suspend fun getPermissionState(): HcPermissionState
    fun requiredCorePermissions(): Set<String>
    fun optionalHistoryAndBgPermissions(state: HcPermissionState): Set<String>
    fun scaleWritePermissions(): Set<String>
    suspend fun discoverOrigins(daysBack: Long = 30): List<HcOriginInfo>
    suspend fun readExerciseSessions(start: Instant, end: Instant, originPackage: String?): List<HcSession>
    suspend fun readHeartRateSamples(start: Instant, end: Instant, originPackage: String?): List<HcHrSample>
    suspend fun readSpo2Samples(start: Instant, end: Instant, originPackage: String?): List<HcSpo2Sample> = emptyList()
    suspend fun readCalorieBuckets(start: Instant, end: Instant, originPackage: String?): List<HcCalorieSlice>
    suspend fun readTodaySummary(date: LocalDate, originPackage: String?): HcTodaySummary
    suspend fun readDailyActivityHistory(days: Int = 30, originPackage: String?): List<HcDailyActivity>
    suspend fun readDailyVitalsHistory(days: Int = 60, originPackage: String?): List<HcDailyVitals>
    suspend fun readWatchActivities(start: Instant, end: Instant, originPackage: String?): List<HcWatchActivity>
    suspend fun writeScaleReading(payload: HcScaleWritePayload): Int
}
