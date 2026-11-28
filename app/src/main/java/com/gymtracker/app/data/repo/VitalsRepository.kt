package com.gymtracker.app.data.repo

import android.content.Context
import com.gymtracker.app.data.db.DailyVitalsDao
import com.gymtracker.app.data.db.DailyVitalsEntity
import com.gymtracker.app.data.db.SyncState
import com.gymtracker.app.data.health.HcHrSample
import com.gymtracker.app.data.health.HealthDataSource
import com.gymtracker.app.data.prefs.UserPreferencesRepository
import com.gymtracker.app.widget.WidgetRefresher
import com.gymtracker.app.work.CloudSyncWorker
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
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

    init {
        loadCache()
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

    suspend fun getVitalsOnce(): List<DailyVitalsEntity> = withContext(Dispatchers.IO) {
        dailyVitalsDao.getAllOnce().filter { it.deletedAt == null }
    }

    suspend fun syncFromHealthConnect(days: Int = 60): Int = withContext(Dispatchers.IO) {
        val prefs = prefsRepo.getOnce()
        val records = healthDataSource.readDailyVitalsHistory(days, prefs.watchSourcePackage)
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
            healthDataSource.readHeartRateSamples(todayStart, now, originPackage = null)
        }.getOrDefault(_todayHrSamples.value)
        val todayWindows = runCatching {
            healthDataSource.readExerciseSessions(todayStart, now, originPackage = null)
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
                item.wristTempDeltaC != null ||
                (item.steps ?: 0) > 0 ||
                (item.activeKcal ?: 0.0) > 0.0
            if (!hasAnyData) continue

            val existing = dailyVitalsDao.findByDate(item.date)
            if (existing == null) {
                dailyVitalsDao.insert(
                    DailyVitalsEntity(
                        date = item.date,
                        sleepMinutes = item.sleepMinutes,
                        restingHr = item.restingHr,
                        spo2Avg = item.spo2Avg,
                        wristTempDeltaC = item.wristTempDeltaC,
                        steps = item.steps,
                        activeKcal = item.activeKcal,
                        updatedAt = now,
                        syncState = SyncState.PENDING_UPLOAD
                    )
                )
                syncedCount++
            } else {
                val mergedSleep = item.sleepMinutes ?: existing.sleepMinutes
                val mergedRhr = item.restingHr ?: existing.restingHr
                val mergedSpo2 = item.spo2Avg ?: existing.spo2Avg
                val mergedTemp = item.wristTempDeltaC ?: existing.wristTempDeltaC
                val mergedSteps = item.steps?.takeIf { it > 0 } ?: existing.steps
                val mergedKcal = item.activeKcal?.takeIf { it > 0.0 } ?: existing.activeKcal

                val changed = mergedSleep != existing.sleepMinutes ||
                    mergedRhr != existing.restingHr ||
                    mergedSpo2 != existing.spo2Avg ||
                    mergedTemp != existing.wristTempDeltaC ||
                    mergedSteps != existing.steps ||
                    mergedKcal != existing.activeKcal ||
                    existing.deletedAt != null

                if (changed) {
                    dailyVitalsDao.update(
                        existing.copy(
                            sleepMinutes = mergedSleep,
                            restingHr = mergedRhr,
                            spo2Avg = mergedSpo2,
                            wristTempDeltaC = mergedTemp,
                            steps = mergedSteps,
                            activeKcal = mergedKcal,
                            deletedAt = null,
                            updatedAt = now,
                            syncState = SyncState.PENDING_UPLOAD
                        )
                    )
                    syncedCount++
                }
            }
        }
        if (syncedCount > 0) {
            WidgetRefresher.refreshAll(context)
            CloudSyncWorker.enqueueDebouncedIncremental(context)
        }
        syncedCount
    }
}
