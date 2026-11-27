package com.gymtracker.app.data.repo

import com.gymtracker.app.data.db.DailyVitalsDao
import com.gymtracker.app.data.db.DailyVitalsEntity
import com.gymtracker.app.data.db.SyncState
import com.gymtracker.app.data.health.HealthDataSource
import com.gymtracker.app.data.prefs.UserPreferencesRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class VitalsRepository @Inject constructor(
    private val dailyVitalsDao: DailyVitalsDao,
    private val healthDataSource: HealthDataSource,
    private val prefsRepo: UserPreferencesRepository
) {
    private val _estimatedRhrDates = MutableStateFlow<Set<LocalDate>>(emptySet())
    val estimatedRhrDates: StateFlow<Set<LocalDate>> = _estimatedRhrDates.asStateFlow()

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
        var syncedCount = 0
        val now = Instant.now()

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
        syncedCount
    }
}
