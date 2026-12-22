package com.gymtracker.app.data.scale

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.gymtracker.app.data.db.BodyWeightDao
import com.gymtracker.app.data.db.BodyWeightEntity
import com.gymtracker.app.data.db.DataSource
import com.gymtracker.app.data.db.SyncState
import com.gymtracker.app.data.health.HcBodyCompositionReading
import com.gymtracker.app.data.health.HcScaleWritePayload
import com.gymtracker.app.data.health.HealthDataSource
import com.gymtracker.app.data.prefs.ScaleSourceMode
import com.gymtracker.app.data.prefs.UserPreferencesRepository
import com.gymtracker.app.domain.DailyEnergyBalanceCalculator
import com.gymtracker.app.domain.ScaleBodyComposition
import com.gymtracker.app.domain.ScaleBodyType
import com.gymtracker.app.widget.WidgetRefresher
import com.gymtracker.app.work.CloudSyncWorker
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.time.Instant
import java.time.LocalDate
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.abs

private val Context.scaleReadingsStore: DataStore<Preferences> by preferencesDataStore(name = "xiaomi_scale_readings")

@Serializable
data class ScaleReadingSnapshot(
    val dateIso: String,
    val capturedAtEpochSec: Long,
    val weightKg: Double,
    val impedanceOhm: Int? = null,
    val bmi: Double,
    val idealWeightKg: Double,
    val bmrKcal: Int,
    val visceralFat: Int,
    val fatPercent: Double? = null,
    val leanBodyMassKg: Double? = null,
    val waterPercent: Double? = null,
    val muscleMassKg: Double? = null,
    val boneMassKg: Double? = null,
    val proteinPercent: Double? = null,
    val metabolicAge: Int? = null,
    val bodyTypeName: String? = null,
    val deviceName: String? = null,
    val macAddress: String? = null
) {
    fun bodyTypeOrNull(): ScaleBodyType? =
        bodyTypeName?.let { runCatching { ScaleBodyType.valueOf(it) }.getOrNull() }

    fun toHcPayload(): HcScaleWritePayload = HcScaleWritePayload(
        dateIso = dateIso,
        capturedAtEpochSec = capturedAtEpochSec,
        weightKg = weightKg,
        fatPercent = fatPercent,
        leanBodyMassKg = leanBodyMassKg,
        boneMassKg = boneMassKg,
        waterPercent = waterPercent,
        bmrKcal = bmrKcal,
        deviceName = deviceName
    )
}

@Singleton
class ScaleReadingsRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val bodyWeightDao: BodyWeightDao,
    private val healthDataSource: HealthDataSource,
    private val prefsRepo: UserPreferencesRepository
) {
    private object Keys {
        val SNAPSHOTS_JSON = stringPreferencesKey("snapshots_by_date_json")
    }

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    val readingsByDate: Flow<Map<LocalDate, ScaleReadingSnapshot>> =
        context.scaleReadingsStore.data.map { prefs ->
            val raw = prefs[Keys.SNAPSHOTS_JSON] ?: return@map emptyMap()
            val decoded = runCatching { json.decodeFromString<Map<String, ScaleReadingSnapshot>>(raw) }
                .getOrDefault(emptyMap())
            decoded.mapNotNull { (k, v) ->
                runCatching { LocalDate.parse(k) to v }.getOrNull()
            }.toMap()
        }

    val latestReading: Flow<ScaleReadingSnapshot?> = readingsByDate.map { byDate ->
        byDate.entries.maxByOrNull { it.key }?.value
    }

    suspend fun saveWeighIn(
        date: LocalDate,
        composition: ScaleBodyComposition,
        deviceName: String?,
        macAddress: String?
    ) {
        val existingBw = bodyWeightDao.findByDateAndSource(date, DataSource.APP)
        val now = Instant.now()
        bodyWeightDao.upsert(
            BodyWeightEntity(
                id = existingBw?.id ?: 0,
                date = date,
                kg = composition.weightKg,
                source = DataSource.APP,
                fatPercent = composition.fatPercent ?: existingBw?.fatPercent,
                chestCm = existingBw?.chestCm,
                armsCm = existingBw?.armsCm,
                waistCm = existingBw?.waistCm,
                hipsCm = existingBw?.hipsCm,
                thighsCm = existingBw?.thighsCm,
                calvesCm = existingBw?.calvesCm,
                shouldersCm = existingBw?.shouldersCm,
                neckCm = existingBw?.neckCm,
                forearmsCm = existingBw?.forearmsCm,
                flaggedOutlier = false,
                remoteId = existingBw?.remoteId ?: UUID.randomUUID().toString(),
                updatedAt = now,
                deletedAt = null,
                syncState = SyncState.PENDING_UPLOAD
            )
        )

        val dateIso = date.toString()
        val nowEpoch = now.epochSecond
        var savedSnapshot: ScaleReadingSnapshot? = null
        context.scaleReadingsStore.edit { prefs ->
            val current = prefs[Keys.SNAPSHOTS_JSON]?.let { raw ->
                runCatching { json.decodeFromString<Map<String, ScaleReadingSnapshot>>(raw) }.getOrNull()
            }?.toMutableMap() ?: mutableMapOf()

            val prevSameDay = current[dateIso]
            val keepExistingImpedance = composition.impedanceOhm == null &&
                prevSameDay != null &&
                prevSameDay.impedanceOhm != null &&
                (nowEpoch - prevSameDay.capturedAtEpochSec) in 0L..300L &&
                abs(prevSameDay.weightKg - composition.weightKg) < 0.3

            if (!keepExistingImpedance) {
                val snap = ScaleReadingSnapshot(
                    dateIso = dateIso,
                    capturedAtEpochSec = nowEpoch,
                    weightKg = composition.weightKg,
                    impedanceOhm = composition.impedanceOhm,
                    bmi = composition.bmi,
                    idealWeightKg = composition.idealWeightKg,
                    bmrKcal = composition.bmrKcal,
                    visceralFat = composition.visceralFat,
                    fatPercent = composition.fatPercent,
                    leanBodyMassKg = composition.leanBodyMassKg,
                    waterPercent = composition.waterPercent,
                    muscleMassKg = composition.muscleMassKg,
                    boneMassKg = composition.boneMassKg,
                    proteinPercent = composition.proteinPercent,
                    metabolicAge = composition.metabolicAge,
                    bodyTypeName = composition.bodyType?.name,
                    deviceName = deviceName,
                    macAddress = macAddress?.uppercase()
                )
                current[dateIso] = snap
                savedSnapshot = snap
                prefs[Keys.SNAPSHOTS_JSON] = json.encodeToString(current)
            }
        }
        val scaleMode = prefsRepo.getOnce().scaleSourceMode
        if (scaleMode == ScaleSourceMode.XIAOMI_BLE) {
            savedSnapshot?.let { snap ->
                runCatching { healthDataSource.writeScaleReading(snap.toHcPayload()) }
            }
        }
        WidgetRefresher.refreshAll(context)
        CloudSyncWorker.enqueueDebouncedIncremental(context)
    }

    /**
     * Imports body composition readings from Health Connect (e.g., Tefal Goodvibes or any HC-capable scale)
     * when [ScaleSourceMode.HEALTH_CONNECT] is active:
     * - Ignores our own app package so writes never loop back.
     * - Computes BMI from user height if absent, honors `flaggedOutlier`, and never overwrites manual tape measurements.
     * - Merges snapshots into [ScaleReadingSnapshot] store without writing back to Health Connect.
     */
    suspend fun importFromHealthConnect(days: Int = 90): Int {
        val prefs = prefsRepo.getOnce()
        if (prefs.scaleSourceMode != ScaleSourceMode.HEALTH_CONNECT) return 0

        val selfPkg = context.packageName
        val readings = healthDataSource.readScaleBodyCompositionHistory(days)
            .filter { !it.originPackage.equals(selfPkg, ignoreCase = true) }
        if (readings.isEmpty()) return 0

        val now = Instant.now()
        val heightM = (prefs.heightCm.coerceIn(100, 240)) / 100.0
        val idealWeightKg = (22.0 * heightM * heightM).coerceIn(35.0, 120.0)
        val snapshotsToUpsert = mutableListOf<ScaleReadingSnapshot>()
        var importedCount = 0

        for (reading in readings) {
            if (!reading.weightKg.isFinite() || reading.weightKg !in 20.0..250.0) continue

            val existingHc = bodyWeightDao.findByDateAndSource(reading.date, DataSource.HEALTH_CONNECT)
            // Honor user-flagged outlier on this date
            if (existingHc != null && existingHc.flaggedOutlier) continue

            val existingApp = bodyWeightDao.findByDateAndSource(reading.date, DataSource.APP)
            // Preserve any existing tape measurements on the HC row (and never touch APP row's tape measurements)
            val updatedRow = BodyWeightEntity(
                id = existingHc?.id ?: 0L,
                date = reading.date,
                kg = reading.weightKg,
                source = DataSource.HEALTH_CONNECT,
                fatPercent = reading.fatPercent ?: existingHc?.fatPercent,
                chestCm = existingHc?.chestCm,
                armsCm = existingHc?.armsCm,
                waistCm = existingHc?.waistCm,
                hipsCm = existingHc?.hipsCm,
                thighsCm = existingHc?.thighsCm,
                calvesCm = existingHc?.calvesCm,
                shouldersCm = existingHc?.shouldersCm,
                neckCm = existingHc?.neckCm,
                forearmsCm = existingHc?.forearmsCm,
                flaggedOutlier = false,
                remoteId = existingHc?.remoteId ?: UUID.randomUUID().toString(),
                updatedAt = now,
                deletedAt = null,
                syncState = SyncState.PENDING_UPLOAD
            )
            val changed = existingHc == null ||
                existingHc.deletedAt != null ||
                abs(existingHc.kg - updatedRow.kg) > 0.01 ||
                existingHc.fatPercent != updatedRow.fatPercent
            if (changed) {
                bodyWeightDao.upsert(updatedRow)
                importedCount++
            }

            // Don't overwrite a newer same-day Xiaomi/manual snapshot with an older HC reading
            val bmi = reading.weightKg / (heightM * heightM)
            val age = (reading.date.year - prefs.birthYear).coerceIn(14, 100)
            val fallbackBmr = DailyEnergyBalanceCalculator.estimateMifflinStJeorBmrKcal(
                weightKg = reading.weightKg,
                heightCm = prefs.heightCm,
                ageYears = age,
                isMale = prefs.isMale
            )
            val lbm = reading.leanBodyMassKg ?: reading.fatPercent?.let { fat ->
                reading.weightKg * (1.0 - fat / 100.0)
            }
            val muscleMass = if (lbm != null && reading.boneMassKg != null) {
                (lbm - reading.boneMassKg).coerceAtLeast(0.0)
            } else null

            snapshotsToUpsert += ScaleReadingSnapshot(
                dateIso = reading.date.toString(),
                capturedAtEpochSec = reading.capturedAtEpochSec,
                weightKg = reading.weightKg,
                impedanceOhm = null,
                bmi = bmi,
                idealWeightKg = idealWeightKg,
                bmrKcal = reading.bmrKcal ?: fallbackBmr,
                visceralFat = 0,
                fatPercent = reading.fatPercent ?: existingApp?.fatPercent,
                leanBodyMassKg = lbm,
                waterPercent = reading.waterPercent,
                muscleMassKg = muscleMass,
                boneMassKg = reading.boneMassKg,
                proteinPercent = null,
                metabolicAge = null,
                bodyTypeName = null,
                deviceName = reading.originPackage,
                macAddress = null
            )
        }

        if (snapshotsToUpsert.isNotEmpty()) {
            upsertSnapshots(snapshotsToUpsert)
        }
        if (importedCount > 0) {
            WidgetRefresher.refreshAll(context)
            CloudSyncWorker.enqueueDebouncedIncremental(context)
        }
        return importedCount
    }

    /**
     * Deletes a weigh-in cleanly:
     * 1. Soft-deletes the `body_weights` row (`deletedAt = now, syncState = PENDING_UPLOAD`).
     * 2. Removes any matching Xiaomi [ScaleReadingSnapshot] for that date from DataStore.
     * 3. Refreshes home-screen widgets and enqueues debounced Supabase sync.
     */
    suspend fun deleteWeighIn(entry: BodyWeightEntity) {
        val now = Instant.now()
        bodyWeightDao.softDelete(entry.id, now)
        deleteReadingForDate(entry.date)
        WidgetRefresher.refreshAll(context)
        CloudSyncWorker.enqueueDebouncedIncremental(context)
    }

    /**
     * Removes a single date's [ScaleReadingSnapshot] from DataStore so dashboard composition
     * metrics immediately recompute from the next most recent reading.
     */
    suspend fun deleteReadingForDate(date: LocalDate) {
        val dateIso = date.toString()
        context.scaleReadingsStore.edit { prefs ->
            val current = prefs[Keys.SNAPSHOTS_JSON]?.let { raw ->
                runCatching { json.decodeFromString<Map<String, ScaleReadingSnapshot>>(raw) }.getOrNull()
            }?.toMutableMap() ?: return@edit
            if (current.remove(dateIso) != null) {
                prefs[Keys.SNAPSHOTS_JSON] = json.encodeToString(current)
            }
        }
    }

    suspend fun exportHistoryToHealthConnect(maxDays: Int = 90): Pair<Int, Int> {
        if (prefsRepo.getOnce().scaleSourceMode == ScaleSourceMode.HEALTH_CONNECT) {
            return 0 to 0
        }
        val sorted = readingsByDate.first()
            .entries
            .sortedByDescending { it.key }
            .take(maxDays.coerceAtLeast(1))
        var daysExported = 0
        var recordsWritten = 0
        for ((_, snap) in sorted) {
            val written = runCatching { healthDataSource.writeScaleReading(snap.toHcPayload()) }.getOrDefault(0)
            if (written > 0) {
                daysExported++
                recordsWritten += written
            }
        }
        return daysExported to recordsWritten
    }

    suspend fun upsertSnapshots(snapshots: List<ScaleReadingSnapshot>) {
        if (snapshots.isEmpty()) return
        context.scaleReadingsStore.edit { prefs ->
            val current = prefs[Keys.SNAPSHOTS_JSON]?.let { raw ->
                runCatching { json.decodeFromString<Map<String, ScaleReadingSnapshot>>(raw) }.getOrNull()
            }?.toMutableMap() ?: mutableMapOf()

            snapshots.forEach { snap ->
                val existing = current[snap.dateIso]
                if (existing == null || snap.capturedAtEpochSec >= existing.capturedAtEpochSec) {
                    current[snap.dateIso] = snap
                }
            }
            prefs[Keys.SNAPSHOTS_JSON] = json.encodeToString(current)
        }
    }
}
