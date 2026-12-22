package com.gymtracker.app.data.repo

import android.content.Context
import com.gymtracker.app.data.db.DailyVitalsDao
import com.gymtracker.app.data.db.DailyVitalsEntity
import com.gymtracker.app.data.db.SyncState
import com.gymtracker.app.data.health.HcHrSample
import com.gymtracker.app.data.health.HealthDataSource
import com.gymtracker.app.data.prefs.UserPreferencesRepository
import com.gymtracker.app.domain.sleep.OvernightSleepRawData
import com.gymtracker.app.domain.sleep.SanitizedSleepData
import com.gymtracker.app.domain.sleep.SleepBiometricsSanitizer
import com.gymtracker.app.domain.sleep.SleepInspectorMeta
import com.gymtracker.app.domain.sleep.SleepQualityAnalyzer
import com.gymtracker.app.domain.sleep.SleepQualityReport
import com.gymtracker.app.domain.sleep.SleepStageEstimator
import com.gymtracker.app.domain.sleep.SleepStageSegment
import com.gymtracker.app.domain.sleep.SleepStagesCodec
import com.gymtracker.app.domain.sleep.SleepStagesSource
import com.gymtracker.app.widget.WidgetRefresher
import com.gymtracker.app.work.CloudSyncWorker
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject
import javax.inject.Singleton

@Serializable
data class DailyHrCacheEntry(
    val dateIso: String,
    val avgBpm: Int,
    val minBpm: Int? = null,
    val maxBpm: Int? = null
)

@Serializable
data class TodayHrSampleCache(
    val epochSec: Long,
    val bpm: Int
)

@Serializable
data class WorkoutWindowCache(
    val startEpochSec: Long,
    val endEpochSec: Long
)

@Serializable
data class VitalsHrCachePayload(
    val cacheDateIso: String,
    val dailyHr: List<DailyHrCacheEntry> = emptyList(),
    val todaySamples: List<TodayHrSampleCache> = emptyList(),
    val todayWorkoutWindows: List<WorkoutWindowCache> = emptyList()
)

data class SleepNightAnalysisResult(
    val date: LocalDate,
    val raw: OvernightSleepRawData,
    val sanitized: SanitizedSleepData,
    val primarySegments: List<SleepStageSegment>,
    val estimatedSegments: List<SleepStageSegment>,
    val hasNativeStages: Boolean,
    val report: SleepQualityReport
)

@Singleton
class VitalsRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val dailyVitalsDao: DailyVitalsDao,
    private val healthDataSource: HealthDataSource,
    private val prefsRepo: UserPreferencesRepository
) {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val cacheFile = File(context.filesDir, "vitals_hr_cache.json")

    private val _estimatedRhrDates = MutableStateFlow<Set<LocalDate>>(emptySet())
    val estimatedRhrDates: StateFlow<Set<LocalDate>> = _estimatedRhrDates.asStateFlow()

    private val _dailyHrByDate = MutableStateFlow<Map<LocalDate, DailyHrCacheEntry>>(emptyMap())
    val dailyHrByDate: StateFlow<Map<LocalDate, DailyHrCacheEntry>> = _dailyHrByDate.asStateFlow()

    private val _todayHrSamples = MutableStateFlow<List<HcHrSample>>(emptyList())
    val todayHrSamples: StateFlow<List<HcHrSample>> = _todayHrSamples.asStateFlow()

    private val _todayHcWorkoutWindows = MutableStateFlow<List<Pair<Instant, Instant>>>(emptyList())
    val todayHcWorkoutWindows: StateFlow<List<Pair<Instant, Instant>>> = _todayHcWorkoutWindows.asStateFlow()

    private val cacheScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    init {
        cacheScope.launch {
            loadCache()
        }
    }

    private fun loadCache() {
        runCatching {
            if (!cacheFile.exists()) return
            val payload = json.decodeFromString<VitalsHrCachePayload>(cacheFile.readText())
            _dailyHrByDate.value = payload.dailyHr.mapNotNull { entry ->
                runCatching { LocalDate.parse(entry.dateIso) to entry }.getOrNull()
            }.toMap()
            val todayIso = LocalDate.now().toString()
            if (payload.cacheDateIso == todayIso) {
                _todayHrSamples.value = payload.todaySamples.map {
                    HcHrSample(time = Instant.ofEpochSecond(it.epochSec), bpm = it.bpm)
                }
                _todayHcWorkoutWindows.value = payload.todayWorkoutWindows.map {
                    Instant.ofEpochSecond(it.startEpochSec) to Instant.ofEpochSecond(it.endEpochSec)
                }
            }
        }
    }

    private fun saveCache(
        dailyHr: Map<LocalDate, DailyHrCacheEntry>,
        todaySamples: List<HcHrSample>,
        workoutWindows: List<Pair<Instant, Instant>>
    ) {
        runCatching {
            val payload = VitalsHrCachePayload(
                cacheDateIso = LocalDate.now().toString(),
                dailyHr = dailyHr.values.sortedBy { it.dateIso },
                todaySamples = todaySamples.map { TodayHrSampleCache(it.time.epochSecond, it.bpm) },
                todayWorkoutWindows = workoutWindows.map {
                    WorkoutWindowCache(it.first.epochSecond, it.second.epochSecond)
                }
            )
            cacheFile.writeText(json.encodeToString(payload))
        }
    }

    fun observeVitals(days: Int = 90): Flow<List<DailyVitalsEntity>> {
        val fromDate = LocalDate.now().minusDays((days - 1).coerceAtLeast(0).toLong())
        return dailyVitalsDao.observeSince(fromDate)
    }

    fun observeVitalsForDate(date: LocalDate): Flow<DailyVitalsEntity?> =
        dailyVitalsDao.observeByDate(date)

    suspend fun getRecentVitalsUpTo(toDate: LocalDate, limit: Int = 14): List<DailyVitalsEntity> =
        withContext(Dispatchers.IO) {
            dailyVitalsDao.getRecentUpTo(toDate, limit)
        }

    suspend fun getVitalsOnce(): List<DailyVitalsEntity> = withContext(Dispatchers.IO) {
        dailyVitalsDao.getAllOnce().filter { it.deletedAt == null }
    }

    suspend fun analyzeAndPersistSleepNight(
        targetWakeDate: LocalDate,
        persistToRoom: Boolean = true
    ): SleepNightAnalysisResult? = withContext(Dispatchers.IO) {
        val watchOrigin = prefsRepo.getOnce().watchSourcePackage
        val raw = healthDataSource.readOvernightSleepTelemetry(targetWakeDate, watchOrigin) ?: return@withContext null
        val sanitized = SleepBiometricsSanitizer.sanitize(raw)
        val estimated = SleepStageEstimator.estimate(sanitized)
        val hasNative = raw.nativeStages.isNotEmpty()
        val primarySource = if (hasNative) SleepStagesSource.NATIVE_HC else estimated.source
        val primarySegments = if (hasNative) raw.nativeStages else estimated.segments
        val altSegments = if (hasNative) estimated.segments else emptyList()

        val zone = ZoneId.systemDefault()
        val historyRows = dailyVitalsDao.getRecentUpTo(targetWakeDate.minusDays(1), 14)
        val histBedtimes = historyRows.mapNotNull { row ->
            row.sleepStartEpochMs?.let { ms ->
                val lt = Instant.ofEpochMilli(ms).atZone(zone).toLocalTime()
                lt.hour * 60 + lt.minute
            }
        }
        val histWakes = historyRows.mapNotNull { row ->
            row.sleepEndEpochMs?.let { ms ->
                val lt = Instant.ofEpochMilli(ms).atZone(zone).toLocalTime()
                lt.hour * 60 + lt.minute
            }
        }
        val curBedtime = Instant.ofEpochMilli(sanitized.sleepStartEpochMs).atZone(zone).toLocalTime()
            .let { it.hour * 60 + it.minute }
        val curWake = Instant.ofEpochMilli(sanitized.sleepEndEpochMs).atZone(zone).toLocalTime()
            .let { it.hour * 60 + it.minute }

        val report = SleepQualityAnalyzer.analyze(
            raw = raw,
            sanitized = sanitized,
            segments = primarySegments,
            source = primarySource,
            historicalBedtimesMinOfDay = histBedtimes,
            historicalWakeTimesMinOfDay = histWakes,
            currentBedtimeMinOfDay = curBedtime,
            currentWakeTimeMinOfDay = curWake
        )

        if (persistToRoom) {
            val meta = SleepInspectorMeta(
                pkg = raw.originPackage,
                hrN = sanitized.hrInSleepCount,
                rrN = sanitized.rrInSleepCount,
                spN = sanitized.spo2InSleepCount,
                hrInt = sanitized.hrMedianIntervalMin,
                rrInt = sanitized.rrMedianIntervalMin,
                spInt = sanitized.spo2MedianIntervalMin,
                rrAct = sanitized.isRrTimeSeriesUsable,
                rrFix = sanitized.wasRrScaledDown,
                spGap = sanitized.isSpo2GapProxyUsable
            )
            val encodedJson = SleepStagesCodec.encode(
                sleepStartEpochMs = sanitized.sleepStartEpochMs,
                segments = primarySegments,
                altSegments = altSegments,
                meta = meta
            )
            val existing = dailyVitalsDao.findByDate(targetWakeDate)
            val now = Instant.now()
            val currentSleepMin = report.actualSleepMin.takeIf { it > 0 } ?: report.timeInBedMin
            val prior2Sleep = historyRows
                .filter { !it.date.isBefore(targetWakeDate.minusDays(2)) && it.date.isBefore(targetWakeDate) }
                .mapNotNull { it.sleepMinutes?.takeIf { m -> m > 0 } }
            val debt3d = SleepQualityAnalyzer.computeRollingSleepDebt3dMinutes(
                recentNightSleepMinutes = listOf(currentSleepMin) + prior2Sleep
            )
            val updated = (existing ?: DailyVitalsEntity(date = targetWakeDate)).copy(
                sleepMinutes = currentSleepMin,
                spo2Avg = report.spo2Avg ?: existing?.spo2Avg,
                spo2MinNight = report.spo2Min ?: existing?.spo2MinNight,
                respiratoryRateAvg = report.rrAvg ?: existing?.respiratoryRateAvg,
                sleepStartEpochMs = report.sleepStartEpochMs,
                sleepEndEpochMs = report.sleepEndEpochMs,
                sleepAwakeMinutes = report.awakeMin,
                sleepLightMinutes = report.lightMin,
                sleepDeepMinutes = report.deepMin,
                sleepRemMinutes = report.remMin,
                sleepEfficiencyPct = report.sleepEfficiencyPct,
                sleepStagesSource = primarySource.name,
                sleepStagesJson = encodedJson,
                sleepFragmentCount = report.fragmentCount,
                spo2Odi3 = report.odi3,
                spo2Odi4 = report.odi4,
                spo2DesatRemCount = report.desatRemCount,
                spo2MedianNight = report.spo2Median,
                sleepHrNadirPct = report.sleepHrNadirPct ?: existing?.sleepHrNadirPct,
                sleepHrMinNight = report.sleepHrMinNight ?: existing?.sleepHrMinNight,
                sleepDebt3dMinutes = debt3d ?: existing?.sleepDebt3dMinutes,
                deletedAt = null,
                updatedAt = now,
                syncState = SyncState.PENDING_UPLOAD
            )
            if (existing == null) {
                dailyVitalsDao.insert(updated)
            } else {
                dailyVitalsDao.update(updated)
            }
            WidgetRefresher.refreshAll(context)
            CloudSyncWorker.enqueueDebouncedIncremental(context)
        }

        SleepNightAnalysisResult(
            date = targetWakeDate,
            raw = raw,
            sanitized = sanitized,
            primarySegments = primarySegments,
            estimatedSegments = estimated.segments,
            hasNativeStages = hasNative,
            report = report
        )
    }

    suspend fun writeEstimatedSleepToHealthConnect(
        sleepStartEpochMs: Long,
        sleepEndEpochMs: Long,
        segments: List<SleepStageSegment>
    ): Boolean = withContext(Dispatchers.IO) {
        healthDataSource.writeEstimatedSleepSession(sleepStartEpochMs, sleepEndEpochMs, segments)
    }

    suspend fun syncFromHealthConnect(days: Int = 60): Int = withContext(Dispatchers.IO) {
        val prefs = prefsRepo.getOnce()
        val resolvedOrigin = prefs.watchSourcePackage ?: runCatching {
            val origins = healthDataSource.discoverOrigins(30)
            val best = origins.firstOrNull { it.isKnownWatchSource } ?: origins.firstOrNull()
            if (best != null) prefsRepo.setWatchSourcePackage(best.packageName)
            best?.packageName
        }.getOrNull()
        val records = healthDataSource.readDailyVitalsHistory(days, resolvedOrigin)
        _estimatedRhrDates.value = records
            .filter { it.isRestingHrEstimated && it.restingHr != null }
            .map { it.date }
            .toSet()

        val updatedDailyHr = _dailyHrByDate.value.toMutableMap()
        records.forEach { item ->
            val avg = item.dailyHrAvg ?: return@forEach
            updatedDailyHr[item.date] = DailyHrCacheEntry(
                dateIso = item.date.toString(),
                avgBpm = avg,
                minBpm = item.dailyHrMin,
                maxBpm = item.dailyHrMax
            )
        }
        _dailyHrByDate.value = updatedDailyHr

        val zone = ZoneId.systemDefault()
        val now = Instant.now()
        val todayStart = LocalDate.now(zone).atStartOfDay(zone).toInstant()
        val todaySamples = runCatching {
            healthDataSource.readHeartRateSamples(todayStart, now, originPackage = resolvedOrigin)
        }.getOrDefault(_todayHrSamples.value)
        val todayWindows = runCatching {
            healthDataSource.readExerciseSessions(todayStart, now, originPackage = resolvedOrigin)
                .map { it.startTime to it.endTime }
        }.getOrDefault(_todayHcWorkoutWindows.value)

        _todayHrSamples.value = todaySamples
        _todayHcWorkoutWindows.value = todayWindows
        saveCache(updatedDailyHr, todaySamples, todayWindows)

        var syncedCount = 0

        for (item in records) {
            val hasAnyData = item.sleepMinutes != null ||
                item.restingHr != null ||
                item.spo2Avg != null ||
                item.spo2MinNight != null ||
                item.respiratoryRateAvg != null ||
                item.wristTempDeltaC != null ||
                (item.steps ?: 0) > 0 ||
                (item.activeKcal ?: 0.0) > 0.0
            if (!hasAnyData) continue

            val before = dailyVitalsDao.findByDate(item.date)
            val debt3d = item.sleepMinutes?.takeIf { it > 0 }?.let { curSleep ->
                val prior2 = dailyVitalsDao.getRecentUpTo(item.date.minusDays(1), 2)
                    .filter { !it.date.isBefore(item.date.minusDays(2)) }
                    .mapNotNull { it.sleepMinutes?.takeIf { m -> m > 0 } }
                SleepQualityAnalyzer.computeRollingSleepDebt3dMinutes(listOf(curSleep) + prior2)
            }
            val incoming = DailyVitalsEntity(
                date = item.date,
                sleepMinutes = item.sleepMinutes,
                restingHr = item.restingHr,
                spo2Avg = item.spo2Avg,
                spo2MinNight = item.spo2MinNight,
                respiratoryRateAvg = item.respiratoryRateAvg,
                wristTempDeltaC = item.wristTempDeltaC,
                steps = item.steps?.takeIf { it > 0 },
                activeKcal = item.activeKcal?.takeIf { it > 0.0 },
                sleepDebt3dMinutes = debt3d,
                updatedAt = now,
                syncState = SyncState.PENDING_UPLOAD
            )
            dailyVitalsDao.upsertMerged(incoming)
            val after = dailyVitalsDao.findByDate(item.date)
            if (before == null || after != before) {
                syncedCount++
            }
        }

        // Compute sleep stages for recent nights with sleep data (today + yesterday, plus up to 5 missing recent nights)
        val todayDate = LocalDate.now(zone)
        val candidateSleepDates = records
            .filter { it.sleepMinutes != null && it.sleepMinutes > 0 }
            .map { it.date }
            .sortedDescending()
            .filter { d ->
                d >= todayDate.minusDays(1) || dailyVitalsDao.findByDate(d)?.sleepStagesJson == null
            }
            .take(7)
        for (d in candidateSleepDates) {
            runCatching { analyzeAndPersistSleepNight(d, persistToRoom = true) }
        }

        if (syncedCount > 0) {
            WidgetRefresher.refreshAll(context)
            CloudSyncWorker.enqueueDebouncedIncremental(context)
        }
        syncedCount
    }
}
