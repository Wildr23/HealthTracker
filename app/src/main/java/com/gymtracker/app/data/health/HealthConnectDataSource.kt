package com.gymtracker.app.data.health

import android.content.Context
import android.util.Log
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.HealthConnectFeatures
import androidx.health.connect.client.feature.ExperimentalMindfulnessSessionApi
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.ActiveCaloriesBurnedRecord
import androidx.health.connect.client.records.BasalMetabolicRateRecord
import androidx.health.connect.client.records.BloodGlucoseRecord
import androidx.health.connect.client.records.BloodPressureRecord
import androidx.health.connect.client.records.BodyFatRecord
import androidx.health.connect.client.records.BodyTemperatureRecord
import androidx.health.connect.client.records.BodyWaterMassRecord
import androidx.health.connect.client.records.BoneMassRecord
import androidx.health.connect.client.records.CyclingPedalingCadenceRecord
import androidx.health.connect.client.records.DistanceRecord
import androidx.health.connect.client.records.ElevationGainedRecord
import androidx.health.connect.client.records.ExerciseSessionRecord
import androidx.health.connect.client.records.FloorsClimbedRecord
import androidx.health.connect.client.records.HeartRateRecord
import androidx.health.connect.client.records.HeightRecord
import androidx.health.connect.client.records.HydrationRecord
import androidx.health.connect.client.records.LeanBodyMassRecord
import androidx.health.connect.client.records.MindfulnessSessionRecord
import androidx.health.connect.client.records.NutritionRecord
import androidx.health.connect.client.records.OxygenSaturationRecord
import androidx.health.connect.client.records.PowerRecord
import androidx.health.connect.client.records.Record
import androidx.health.connect.client.records.RespiratoryRateRecord
import androidx.health.connect.client.records.RestingHeartRateRecord
import androidx.health.connect.client.records.SkinTemperatureRecord
import androidx.health.connect.client.records.SleepSessionRecord
import androidx.health.connect.client.records.SpeedRecord
import androidx.health.connect.client.records.StepsCadenceRecord
import androidx.health.connect.client.records.StepsRecord
import androidx.health.connect.client.records.TotalCaloriesBurnedRecord
import androidx.health.connect.client.records.Vo2MaxRecord
import androidx.health.connect.client.records.WeightRecord
import androidx.health.connect.client.records.metadata.DataOrigin
import androidx.health.connect.client.records.metadata.Device
import androidx.health.connect.client.records.metadata.Metadata
import androidx.health.connect.client.request.AggregateGroupByPeriodRequest
import androidx.health.connect.client.request.AggregateRequest
import androidx.health.connect.client.request.ReadRecordsRequest
import androidx.health.connect.client.time.TimeRangeFilter
import androidx.health.connect.client.units.Mass
import androidx.health.connect.client.units.Percentage
import androidx.health.connect.client.units.Power
import com.gymtracker.app.data.db.CalorieKind
import com.gymtracker.app.domain.sleep.OvernightSleepRawData
import com.gymtracker.app.domain.sleep.SleepStage
import com.gymtracker.app.domain.sleep.SleepStageSegment
import com.gymtracker.app.domain.sleep.TimestampedValue
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.Period
import java.time.ZoneId
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.reflect.KClass

data class RawCalorieRecordInput(
    val startTime: Instant,
    val endTime: Instant,
    val kcal: Double,
    val originPackage: String
)

data class RawScaleWeightInput(
    val time: Instant,
    val weightKg: Double,
    val originPackage: String
)

data class RawScaleMetricInput(
    val time: Instant,
    val value: Double,
    val originPackage: String
)

@Singleton
class HealthConnectDataSource @Inject constructor(
    @ApplicationContext private val context: Context
) : HealthDataSource {

    private fun clientOrNull(): HealthConnectClient? {
        return if (HealthConnectClient.getSdkStatus(context) == HealthConnectClient.SDK_AVAILABLE) {
            HealthConnectClient.getOrCreate(context)
        } else null
    }

    override fun requiredCorePermissions(): Set<String> = setOf(
        HealthPermission.getReadPermission(ExerciseSessionRecord::class),
        HealthPermission.getReadPermission(HeartRateRecord::class),
        HealthPermission.getReadPermission(RestingHeartRateRecord::class),
        HealthPermission.getReadPermission(TotalCaloriesBurnedRecord::class),
        HealthPermission.getReadPermission(ActiveCaloriesBurnedRecord::class),
        HealthPermission.getReadPermission(StepsRecord::class),
        HealthPermission.getReadPermission(DistanceRecord::class),
        HealthPermission.getReadPermission(SleepSessionRecord::class),
        HealthPermission.getReadPermission(OxygenSaturationRecord::class),
        HealthPermission.getReadPermission(RespiratoryRateRecord::class),
        HealthPermission.getReadPermission(SkinTemperatureRecord::class),
        HealthPermission.getReadPermission(BodyTemperatureRecord::class),
        HealthPermission.getReadPermission(WeightRecord::class),
        HealthPermission.getReadPermission(BodyFatRecord::class),
        HealthPermission.getReadPermission(LeanBodyMassRecord::class),
        HealthPermission.getReadPermission(BoneMassRecord::class),
        HealthPermission.getReadPermission(BodyWaterMassRecord::class),
        HealthPermission.getReadPermission(BasalMetabolicRateRecord::class)
    )

    override fun optionalHistoryAndBgPermissions(state: HcPermissionState): Set<String> = buildSet {
        if (state.historySupported) add(HealthPermission.PERMISSION_READ_HEALTH_DATA_HISTORY)
        if (state.backgroundSupported) add(HealthPermission.PERMISSION_READ_HEALTH_DATA_IN_BACKGROUND)
    }

    override fun scaleWritePermissions(): Set<String> = setOf(
        HealthPermission.getWritePermission(WeightRecord::class),
        HealthPermission.getWritePermission(BodyFatRecord::class),
        HealthPermission.getWritePermission(LeanBodyMassRecord::class),
        HealthPermission.getWritePermission(BoneMassRecord::class),
        HealthPermission.getWritePermission(BodyWaterMassRecord::class),
        HealthPermission.getWritePermission(BasalMetabolicRateRecord::class)
    )

    override fun sleepWritePermissions(): Set<String> = setOf(
        HealthPermission.getWritePermission(SleepSessionRecord::class)
    )

    override suspend fun readOvernightSleepTelemetry(
        targetWakeDate: LocalDate,
        originPackage: String?
    ): OvernightSleepRawData? =
        withContext(Dispatchers.IO) {
            val client = clientOrNull() ?: return@withContext null
            val granted = runCatching { client.permissionController.getGrantedPermissions() }.getOrDefault(emptySet())
            if (HealthPermission.getReadPermission(SleepSessionRecord::class) !in granted) {
                return@withContext null
            }

            val zone = ZoneId.systemDefault()
            val rawWinStart = targetWakeDate.minusDays(1).atTime(18, 0).atZone(zone).toInstant()
            val winEnd = targetWakeDate.atTime(14, 0).atZone(zone).toInstant()
            val hasHistory = HealthPermission.PERMISSION_READ_HEALTH_DATA_HISTORY in granted
            val historyFloor = Instant.now().minus(Duration.ofDays(29))
            if (!hasHistory && !winEnd.isAfter(historyFloor)) {
                return@withContext null
            }
            val winStart = if (hasHistory) rawWinStart else maxOf(rawWinStart, historyFloor)

            val allSessions = runCatching {
                readPaged(client, SleepSessionRecord::class, winStart, winEnd, emptySet())
                    .filter { rec ->
                        val pkg = rec.metadata.dataOrigin.packageName
                        val cid = rec.metadata.clientRecordId
                        !isIgnoredOrigin(pkg, context.packageName) &&
                            (cid == null || !cid.startsWith("ht_est_sleep_")) &&
                            rec.endTime.isAfter(rec.startTime)
                    }
            }.onFailure { Log.w(TAG, "readOvernightSleepTelemetry SleepSessionRecord failed", it) }
                .getOrDefault(emptyList())

            if (allSessions.isEmpty()) return@withContext null

            val byOrigin = allSessions.groupBy { it.metadata.dataOrigin.packageName }
            val originsWithNativeStages = byOrigin.filterValues { recs ->
                recs.any { it.stages.isNotEmpty() }
            }
            val selectedOrigin = when {
                !originPackage.isNullOrBlank() && byOrigin.containsKey(originPackage) -> originPackage
                originsWithNativeStages.isNotEmpty() -> originsWithNativeStages.maxByOrNull { (_, recs) ->
                    recs.sumOf { Duration.between(it.startTime, it.endTime).toMillis() }
                }?.key
                else -> byOrigin.keys.maxByOrNull { pkg ->
                    val dur = byOrigin[pkg].orEmpty().sumOf { Duration.between(it.startTime, it.endTime).toMillis() }
                    watchSourcePriority(pkg) * 1_000_000_000L + dur
                }
            } ?: return@withContext null

            val originSessions = byOrigin[selectedOrigin].orEmpty().sortedBy { it.startTime }
            if (originSessions.isEmpty()) return@withContext null

            // Cluster sessions separated by <= 90 minutes and pick the dominant nocturnal cluster
            val maxGapMs = 90 * 60_000L
            val clusters = mutableListOf<MutableList<SleepSessionRecord>>()
            var currentCluster = mutableListOf(originSessions.first())
            for (i in 1 until originSessions.size) {
                val prevEndMs = currentCluster.last().endTime.toEpochMilli()
                val nextStartMs = originSessions[i].startTime.toEpochMilli()
                if (nextStartMs - prevEndMs <= maxGapMs) {
                    currentCluster += originSessions[i]
                } else {
                    clusters += currentCluster
                    currentCluster = mutableListOf(originSessions[i])
                }
            }
            clusters += currentCluster

            val mainCluster = clusters.maxByOrNull { cluster ->
                cluster.sumOf { Duration.between(it.startTime, it.endTime).toMillis() }
            } ?: return@withContext null

            val sleepStart = mainCluster.first().startTime
            val sleepEnd = mainCluster.maxOf { it.endTime }
            val sleepStartMs = sleepStart.toEpochMilli()
            val sleepEndMs = sleepEnd.toEpochMilli()

            val interSessionGaps = mutableListOf<Pair<Long, Long>>()
            for (i in 1 until mainCluster.size) {
                val gStart = mainCluster[i - 1].endTime.toEpochMilli()
                val gEnd = mainCluster[i].startTime.toEpochMilli()
                if (gEnd > gStart) {
                    interSessionGaps += gStart to gEnd
                }
            }

            val nativeStages = mainCluster.flatMap { rec ->
                rec.stages.mapNotNull { st ->
                    val mapped = mapHcSleepStage(st.stage) ?: return@mapNotNull null
                    val sMs = maxOf(sleepStartMs, st.startTime.toEpochMilli())
                    val eMs = minOf(sleepEndMs, st.endTime.toEpochMilli())
                    if (eMs > sMs) SleepStageSegment(mapped, sMs, eMs) else null
                }
            }.sortedBy { it.startEpochMs }

            val queryStart = sleepStart.minus(Duration.ofMinutes(15))
            val queryEnd = sleepEnd.plus(Duration.ofMinutes(15))
            val effectiveQueryStart = if (hasHistory) queryStart else maxOf(queryStart, historyFloor)

            val hrSamples = runCatching {
                readPagedWithFallback(client, HeartRateRecord::class, effectiveQueryStart, queryEnd, setOf(DataOrigin(selectedOrigin)))
                    .flatMap { rec ->
                        rec.samples.map { s ->
                            TimestampedValue(s.time.toEpochMilli(), s.beatsPerMinute.toDouble())
                        }
                    }
                    .sortedBy { it.epochMs }
            }.onFailure { Log.w(TAG, "readOvernightSleepTelemetry HR failed", it) }
                .getOrDefault(emptyList())

            val rrSamples = runCatching {
                readPagedWithFallback(client, RespiratoryRateRecord::class, effectiveQueryStart, queryEnd, setOf(DataOrigin(selectedOrigin)))
                    .map { rec -> TimestampedValue(rec.time.toEpochMilli(), rec.rate) }
                    .sortedBy { it.epochMs }
            }.onFailure { Log.w(TAG, "readOvernightSleepTelemetry RR failed", it) }
                .getOrDefault(emptyList())

            val spo2Samples = runCatching {
                readPagedWithFallback(client, OxygenSaturationRecord::class, effectiveQueryStart, queryEnd, setOf(DataOrigin(selectedOrigin)))
                    .map { rec -> TimestampedValue(rec.time.toEpochMilli(), rec.percentage.value) }
                    .sortedBy { it.epochMs }
            }.onFailure { Log.w(TAG, "readOvernightSleepTelemetry SpO2 failed", it) }
                .getOrDefault(emptyList())

            OvernightSleepRawData(
                wakeDateIso = targetWakeDate.toString(),
                sleepStartEpochMs = sleepStartMs,
                sleepEndEpochMs = sleepEndMs,
                originPackage = selectedOrigin,
                fragmentCount = (mainCluster.size - 1).coerceAtLeast(0),
                interSessionAwakeGaps = interSessionGaps,
                nativeStages = nativeStages,
                hrSamples = hrSamples,
                rrSamples = rrSamples,
                spo2Samples = spo2Samples
            )
        }

    override suspend fun writeEstimatedSleepSession(
        sleepStartEpochMs: Long,
        sleepEndEpochMs: Long,
        segments: List<SleepStageSegment>
    ): Boolean = withContext(Dispatchers.IO) {
        val client = clientOrNull() ?: return@withContext false
        val granted = runCatching { client.permissionController.getGrantedPermissions() }.getOrDefault(emptySet())
        if (HealthPermission.getWritePermission(SleepSessionRecord::class) !in granted) {
            return@withContext false
        }
        val zone = ZoneId.systemDefault()
        val start = Instant.ofEpochMilli(sleepStartEpochMs)
        val end = Instant.ofEpochMilli(sleepEndEpochMs)
        val hcStages = segments.mapNotNull { seg ->
            if (seg.endEpochMs <= seg.startEpochMs) return@mapNotNull null
            val hcStage = when (seg.stage) {
                SleepStage.AWAKE -> SleepSessionRecord.STAGE_TYPE_AWAKE
                SleepStage.LIGHT -> SleepSessionRecord.STAGE_TYPE_LIGHT
                SleepStage.DEEP -> SleepSessionRecord.STAGE_TYPE_DEEP
                SleepStage.REM -> SleepSessionRecord.STAGE_TYPE_REM
            }
            SleepSessionRecord.Stage(
                startTime = Instant.ofEpochMilli(seg.startEpochMs),
                endTime = Instant.ofEpochMilli(seg.endEpochMs),
                stage = hcStage
            )
        }
        val record = SleepSessionRecord(
            startTime = start,
            startZoneOffset = zone.rules.getOffset(start),
            endTime = end,
            endZoneOffset = zone.rules.getOffset(end),
            title = "Sleep (Estimated)",
            stages = hcStages,
            metadata = Metadata.manualEntry(
                clientRecordId = "ht_est_sleep_${sleepStartEpochMs / 1000L}",
                clientRecordVersion = Instant.now().epochSecond
            )
        )
        runCatching {
            client.insertRecords(listOf(record))
            true
        }.getOrElse { err ->
            Log.w(TAG, "Failed writing estimated sleep stages to Health Connect", err)
            false
        }
    }

    private suspend fun historyGranted(client: HealthConnectClient): Boolean = runCatching {
        HealthPermission.PERMISSION_READ_HEALTH_DATA_HISTORY in client.permissionController.getGrantedPermissions()
    }.getOrDefault(false)

    override suspend fun getPermissionState(): HcPermissionState = withContext(Dispatchers.IO) {
        val status = when (HealthConnectClient.getSdkStatus(context)) {
            HealthConnectClient.SDK_AVAILABLE -> HcSdkAvailability.AVAILABLE
            HealthConnectClient.SDK_UNAVAILABLE_PROVIDER_UPDATE_REQUIRED -> HcSdkAvailability.UPDATE_REQUIRED
            else -> HcSdkAvailability.UNAVAILABLE
        }
        val client = if (status == HcSdkAvailability.AVAILABLE) HealthConnectClient.getOrCreate(context) else null
        if (client == null) {
            Log.w(TAG, "HealthConnect SDK unavailable: status=$status")
            return@withContext HcPermissionState(
                sdkAvailability = status,
                coreReadGranted = false,
                historyGranted = false,
                historySupported = false,
                backgroundGranted = false,
                backgroundSupported = false
            )
        }

        val granted = runCatching { client.permissionController.getGrantedPermissions() }
            .onFailure { Log.w(TAG, "getGrantedPermissions failed", it) }
            .getOrDefault(emptySet())
        Log.i(TAG, "HC granted permissions (${granted.size}): ${granted.sorted()}")
        val essential = setOf(
            HealthPermission.getReadPermission(ExerciseSessionRecord::class),
            HealthPermission.getReadPermission(HeartRateRecord::class),
            HealthPermission.getReadPermission(TotalCaloriesBurnedRecord::class)
        )
        val historySupported = runCatching {
            client.features.getFeatureStatus(HealthConnectFeatures.FEATURE_READ_HEALTH_DATA_HISTORY) ==
                HealthConnectFeatures.FEATURE_STATUS_AVAILABLE
        }.getOrDefault(false)
        val bgSupported = runCatching {
            client.features.getFeatureStatus(HealthConnectFeatures.FEATURE_READ_HEALTH_DATA_IN_BACKGROUND) ==
                HealthConnectFeatures.FEATURE_STATUS_AVAILABLE
        }.getOrDefault(false)

        HcPermissionState(
            sdkAvailability = status,
            coreReadGranted = granted.containsAll(essential),
            historyGranted = HealthPermission.PERMISSION_READ_HEALTH_DATA_HISTORY in granted,
            historySupported = historySupported,
            backgroundGranted = HealthPermission.PERMISSION_READ_HEALTH_DATA_IN_BACKGROUND in granted,
            backgroundSupported = bgSupported,
            distanceReadGranted = HealthPermission.getReadPermission(DistanceRecord::class) in granted,
            skinTempReadGranted = HealthPermission.getReadPermission(SkinTemperatureRecord::class) in granted,
            bodyTempReadGranted = HealthPermission.getReadPermission(BodyTemperatureRecord::class) in granted,
            respiratoryRateReadGranted = HealthPermission.getReadPermission(RespiratoryRateRecord::class) in granted,
            scaleReadGranted = HealthPermission.getReadPermission(WeightRecord::class) in granted,
            scaleWriteGranted = HealthPermission.getWritePermission(WeightRecord::class) in granted,
            sleepWriteGranted = HealthPermission.getWritePermission(SleepSessionRecord::class) in granted
        )
    }

    override suspend fun writeScaleReading(payload: HcScaleWritePayload): Int = withContext(Dispatchers.IO) {
        val client = clientOrNull() ?: return@withContext 0
        val granted = runCatching { client.permissionController.getGrantedPermissions() }.getOrDefault(emptySet())
        if (granted.isEmpty()) return@withContext 0

        val model = payload.deviceName?.takeIf { it.isNotBlank() } ?: "Mi Body Composition Scale 2"
        val device = Device(type = Device.TYPE_SCALE, manufacturer = "Xiaomi", model = model)
        val time = Instant.ofEpochSecond(payload.capturedAtEpochSec)
        val offset = ZoneId.systemDefault().rules.getOffset(time)

        fun meta(metric: String): Metadata = Metadata.autoRecorded(
            device = device,
            clientRecordId = "xiaomi_scale_${payload.dateIso}_$metric",
            clientRecordVersion = payload.capturedAtEpochSec
        )

        val records = mutableListOf<Record>()
        if (payload.weightKg in 2.0..250.0 &&
            HealthPermission.getWritePermission(WeightRecord::class) in granted
        ) {
            records += WeightRecord(
                time = time,
                zoneOffset = offset,
                weight = Mass.kilograms(payload.weightKg),
                metadata = meta("weight")
            )
        }
        payload.fatPercent?.takeIf { it in 1.0..95.0 }?.let { fat ->
            if (HealthPermission.getWritePermission(BodyFatRecord::class) in granted) {
                records += BodyFatRecord(
                    time = time,
                    zoneOffset = offset,
                    percentage = Percentage(fat),
                    metadata = meta("fat")
                )
            }
        }
        payload.leanBodyMassKg?.takeIf { it > 0.0 }?.let { lbm ->
            if (HealthPermission.getWritePermission(LeanBodyMassRecord::class) in granted) {
                records += LeanBodyMassRecord(
                    time = time,
                    zoneOffset = offset,
                    mass = Mass.kilograms(lbm),
                    metadata = meta("lbm")
                )
            }
        }
        payload.boneMassKg?.takeIf { it > 0.0 }?.let { bone ->
            if (HealthPermission.getWritePermission(BoneMassRecord::class) in granted) {
                records += BoneMassRecord(
                    time = time,
                    zoneOffset = offset,
                    mass = Mass.kilograms(bone),
                    metadata = meta("bone")
                )
            }
        }
        payload.waterPercent?.takeIf { it in 1.0..95.0 }?.let { water ->
            if (HealthPermission.getWritePermission(BodyWaterMassRecord::class) in granted) {
                records += BodyWaterMassRecord(
                    time = time,
                    zoneOffset = offset,
                    mass = Mass.kilograms(payload.weightKg * water / 100.0),
                    metadata = meta("water")
                )
            }
        }
        payload.bmrKcal?.takeIf { it > 200 }?.let { bmr ->
            if (HealthPermission.getWritePermission(BasalMetabolicRateRecord::class) in granted) {
                records += BasalMetabolicRateRecord(
                    time = time,
                    zoneOffset = offset,
                    basalMetabolicRate = Power.kilocaloriesPerDay(bmr.toDouble()),
                    metadata = meta("bmr")
                )
            }
        }

        if (records.isEmpty()) return@withContext 0
        runCatching {
            client.insertRecords(records)
            records.size
        }.getOrElse { err ->
            Log.w(TAG, "Failed writing scale reading to Health Connect", err)
            0
        }
    }

    override suspend fun readScaleBodyCompositionHistory(days: Int): List<HcBodyCompositionReading> =
        withContext(Dispatchers.IO) {
            val client = clientOrNull() ?: return@withContext emptyList()
            val granted = runCatching { client.permissionController.getGrantedPermissions() }.getOrDefault(emptySet())
            if (HealthPermission.getReadPermission(WeightRecord::class) !in granted) {
                return@withContext emptyList()
            }
            val hasHistory = HealthPermission.PERMISSION_READ_HEALTH_DATA_HISTORY in granted
            val safeDays = days.coerceIn(1, 365)
            val effectiveDays = if (hasHistory) safeDays else minOf(safeDays, 29)
            val zone = ZoneId.systemDefault()
            val end = Instant.now()
            val start = end.minus(Duration.ofDays(effectiveDays.toLong()))
            val selfPkg = context.packageName

            val weights = runCatching {
                readPaged(client, WeightRecord::class, start, end, emptySet())
                    .filter { !isIgnoredOrigin(it.metadata.dataOrigin.packageName, selfPkg) }
                    .map { RawScaleWeightInput(it.time, it.weight.inKilograms, it.metadata.dataOrigin.packageName) }
            }.onFailure { Log.w(TAG, "readScaleBodyCompositionHistory WeightRecord failed", it) }
                .getOrDefault(emptyList())

            if (weights.isEmpty()) return@withContext emptyList()

            val fats = if (HealthPermission.getReadPermission(BodyFatRecord::class) in granted) {
                runCatching {
                    readPaged(client, BodyFatRecord::class, start, end, emptySet())
                        .filter { !isIgnoredOrigin(it.metadata.dataOrigin.packageName, selfPkg) }
                        .map { RawScaleMetricInput(it.time, it.percentage.value, it.metadata.dataOrigin.packageName) }
                }.getOrDefault(emptyList())
            } else emptyList()

            val lbms = if (HealthPermission.getReadPermission(LeanBodyMassRecord::class) in granted) {
                runCatching {
                    readPaged(client, LeanBodyMassRecord::class, start, end, emptySet())
                        .filter { !isIgnoredOrigin(it.metadata.dataOrigin.packageName, selfPkg) }
                        .map { RawScaleMetricInput(it.time, it.mass.inKilograms, it.metadata.dataOrigin.packageName) }
                }.getOrDefault(emptyList())
            } else emptyList()

            val bones = if (HealthPermission.getReadPermission(BoneMassRecord::class) in granted) {
                runCatching {
                    readPaged(client, BoneMassRecord::class, start, end, emptySet())
                        .filter { !isIgnoredOrigin(it.metadata.dataOrigin.packageName, selfPkg) }
                        .map { RawScaleMetricInput(it.time, it.mass.inKilograms, it.metadata.dataOrigin.packageName) }
                }.getOrDefault(emptyList())
            } else emptyList()

            val waters = if (HealthPermission.getReadPermission(BodyWaterMassRecord::class) in granted) {
                runCatching {
                    readPaged(client, BodyWaterMassRecord::class, start, end, emptySet())
                        .filter { !isIgnoredOrigin(it.metadata.dataOrigin.packageName, selfPkg) }
                        .map { RawScaleMetricInput(it.time, it.mass.inKilograms, it.metadata.dataOrigin.packageName) }
                }.getOrDefault(emptyList())
            } else emptyList()

            val bmrs = if (HealthPermission.getReadPermission(BasalMetabolicRateRecord::class) in granted) {
                runCatching {
                    readPaged(client, BasalMetabolicRateRecord::class, start, end, emptySet())
                        .filter { !isIgnoredOrigin(it.metadata.dataOrigin.packageName, selfPkg) }
                        .map { RawScaleMetricInput(it.time, it.basalMetabolicRate.inKilocaloriesPerDay, it.metadata.dataOrigin.packageName) }
                }.getOrDefault(emptyList())
            } else emptyList()

            buildBodyCompositionReadings(
                weights = weights,
                fats = fats,
                leanBodyMasses = lbms,
                boneMasses = bones,
                waterMasses = waters,
                bmrs = bmrs,
                appPackageName = selfPkg,
                zone = zone
            )
        }

    override suspend fun discoverOrigins(daysBack: Long): List<HcOriginInfo> = withContext(Dispatchers.IO) {
        val client = clientOrNull() ?: return@withContext emptyList()
        val end = Instant.now()
        val start = end.minus(Duration.ofDays(daysBack))
        val sessionCounts = mutableMapOf<String, Int>()
        val hrCounts = mutableMapOf<String, Int>()

        runCatching {
            readPaged(client, ExerciseSessionRecord::class, start, end, null).forEach { r ->
                val pkg = r.metadata.dataOrigin.packageName
                if (!isIgnoredOrigin(pkg, context.packageName)) {
                    sessionCounts[pkg] = (sessionCounts[pkg] ?: 0) + 1
                }
            }
        }
        runCatching {
            readPaged(client, HeartRateRecord::class, start, end, null).forEach { r ->
                val pkg = r.metadata.dataOrigin.packageName
                if (!isIgnoredOrigin(pkg, context.packageName)) {
                    hrCounts[pkg] = (hrCounts[pkg] ?: 0) + 1
                }
            }
        }

        val allPkgs = (sessionCounts.keys + hrCounts.keys).distinct()
        allPkgs.map { pkg ->
            HcOriginInfo(
                packageName = pkg,
                sessionCount = sessionCounts[pkg] ?: 0,
                hrRecordCount = hrCounts[pkg] ?: 0,
                isLikelyOHealth = isLikelyOHealth(pkg),
                isKnownWatchSource = isKnownWatchSource(pkg)
            )
        }.sortedWith(
            compareByDescending<HcOriginInfo> { it.isKnownWatchSource }
                .thenByDescending { watchSourcePriority(it.packageName) }
                .thenByDescending { it.sessionCount + it.hrRecordCount }
        )
    }

    override suspend fun readExerciseSessions(
        start: Instant,
        end: Instant,
        originPackage: String?
    ): List<HcSession> = withContext(Dispatchers.IO) {
        val client = clientOrNull() ?: return@withContext emptyList()
        val filter = originPackage?.let { setOf(DataOrigin(it)) } ?: emptySet()
        runCatching {
            val raw = readPaged(client, ExerciseSessionRecord::class, start, end, filter)
                .filter { !isIgnoredOrigin(it.metadata.dataOrigin.packageName) }
            val resolved = if (raw.isNotEmpty() || filter.isEmpty()) raw else {
                readPaged(client, ExerciseSessionRecord::class, start, end, emptySet())
                    .filter { !isIgnoredOrigin(it.metadata.dataOrigin.packageName) }
            }
            Log.i(TAG, "readExerciseSessions: count=${resolved.size} (originFilter=${originPackage ?: "ALL"})")
            resolved.map { rec ->
                HcSession(
                    id = rec.metadata.id,
                    startTime = rec.startTime,
                    endTime = rec.endTime,
                    title = rec.title,
                    exerciseTypeName = exerciseTypeLabel(rec.exerciseType),
                    originPackage = rec.metadata.dataOrigin.packageName
                )
            }
        }.onFailure { Log.w(TAG, "readExerciseSessions failed", it) }.getOrDefault(emptyList())
    }

    override suspend fun readHeartRateSamples(
        start: Instant,
        end: Instant,
        originPackage: String?
    ): List<HcHrSample> = withContext(Dispatchers.IO) {
        val client = clientOrNull() ?: return@withContext emptyList()
        val filter = originPackage?.let { setOf(DataOrigin(it)) } ?: emptySet()
        runCatching {
            val raw = readPaged(client, HeartRateRecord::class, start, end, filter)
                .filter { !isIgnoredOrigin(it.metadata.dataOrigin.packageName) }
            val resolved = if (raw.isNotEmpty() || filter.isEmpty()) raw else {
                readPaged(client, HeartRateRecord::class, start, end, emptySet())
                    .filter { !isIgnoredOrigin(it.metadata.dataOrigin.packageName) }
            }
            val samples = resolved
                .flatMap { rec ->
                    rec.samples.map { s ->
                        HcHrSample(time = s.time, bpm = s.beatsPerMinute.toInt())
                    }
                }
                .filter { !it.time.isBefore(start) && !it.time.isAfter(end) }
                .sortedBy { it.time }
                .distinctBy { it.time }
            Log.i(TAG, "readHeartRateSamples: records=${resolved.size}, samples=${samples.size} (originFilter=${originPackage ?: "ALL"})")
            samples
        }.onFailure { Log.w(TAG, "readHeartRateSamples failed", it) }.getOrDefault(emptyList())
    }

    override suspend fun readSpo2Samples(
        start: Instant,
        end: Instant,
        originPackage: String?
    ): List<HcSpo2Sample> = withContext(Dispatchers.IO) {
        val client = clientOrNull() ?: return@withContext emptyList()
        val filter = originPackage?.let { setOf(DataOrigin(it)) } ?: emptySet()
        runCatching {
            val raw = readPaged(client, OxygenSaturationRecord::class, start, end, filter)
                .filter { !isIgnoredOrigin(it.metadata.dataOrigin.packageName) }
            val resolved = if (raw.isNotEmpty() || filter.isEmpty()) raw else {
                readPaged(client, OxygenSaturationRecord::class, start, end, emptySet())
                    .filter { !isIgnoredOrigin(it.metadata.dataOrigin.packageName) }
            }
            val samples = resolved
                .map { rec -> HcSpo2Sample(time = rec.time, percent = rec.percentage.value) }
                .filter { it.percent in 70.0..100.0 && !it.time.isBefore(start) && !it.time.isAfter(end) }
                .sortedBy { it.time }
                .distinctBy { it.time }
            Log.i(TAG, "readSpo2Samples: records=${resolved.size}, samples=${samples.size}")
            samples
        }.onFailure { Log.w(TAG, "readSpo2Samples failed", it) }.getOrDefault(emptyList())
    }

    override suspend fun readCalorieBuckets(
        start: Instant,
        end: Instant,
        originPackage: String?
    ): List<HcCalorieSlice> = withContext(Dispatchers.IO) {
        val client = clientOrNull() ?: return@withContext emptyList()
        val filter = originPackage?.let { setOf(DataOrigin(it)) } ?: emptySet()
        val result = mutableListOf<HcCalorieSlice>()
        runCatching {
            readPagedWithFallback(client, TotalCaloriesBurnedRecord::class, start, end, filter)
                .forEach { rec ->
                    result += HcCalorieSlice(
                        startTime = rec.startTime,
                        endTime = rec.endTime,
                        kcal = rec.energy.inKilocalories,
                        kind = CalorieKind.TOTAL
                    )
                }
        }.onFailure { Log.w(TAG, "readCalorieBuckets total failed", it) }
        runCatching {
            readPagedWithFallback(client, ActiveCaloriesBurnedRecord::class, start, end, filter)
                .forEach { rec ->
                    result += HcCalorieSlice(
                        startTime = rec.startTime,
                        endTime = rec.endTime,
                        kcal = rec.energy.inKilocalories,
                        kind = CalorieKind.ACTIVE
                    )
                }
        }.onFailure { Log.w(TAG, "readCalorieBuckets active failed", it) }
        result.sortedBy { it.startTime }
    }

    override suspend fun readTodaySummary(
        date: LocalDate,
        originPackage: String?
    ): HcTodaySummary = withContext(Dispatchers.IO) {
        val client = clientOrNull() ?: return@withContext HcTodaySummary(
            date = date,
            steps = null,
            activeKcal = null,
            workoutMinutes = null,
            sleepMinutes = null,
            latestSpo2Percent = null,
            latestRestingHr = null,
            latestWeightKg = null
        )
        val zone = ZoneId.systemDefault()
        val dayStart = date.atStartOfDay(zone).toInstant()
        val dayEnd = date.plusDays(1).atStartOfDay(zone).toInstant()
        val sleepStart = date.minusDays(1).atTime(18, 0).atZone(zone).toInstant()
        val hrReadStart = dayStart.minus(Duration.ofHours(6))
        val filter = originPackage?.let { setOf(DataOrigin(it)) } ?: emptySet()

        val rawAggDay = runCatching {
            client.aggregate(
                AggregateRequest(
                    metrics = setOf(
                        StepsRecord.COUNT_TOTAL,
                        DistanceRecord.DISTANCE_TOTAL,
                        ExerciseSessionRecord.EXERCISE_DURATION_TOTAL
                    ),
                    timeRangeFilter = TimeRangeFilter.between(dayStart, dayEnd),
                    dataOriginFilter = filter
                )
            )
        }.onFailure { Log.w(TAG, "readTodaySummary aggDay failed", it) }.getOrNull()

        // Dual-source isolation: if no explicit origin is set (or explicit origin has no steps),
        // avoid mixing watch steps/distance with com.android.healthconnect.phone when watch steps exist.
        val hasFilteredSteps = (rawAggDay?.get(StepsRecord.COUNT_TOTAL) ?: 0L) > 0L
        val watchStepOrigins = if (filter.isEmpty() || !hasFilteredSteps) {
            runCatching {
                readPaged(client, StepsRecord::class, dayStart, dayEnd, emptySet())
                    .map { it.metadata.dataOrigin.packageName }
                    .filter { !isIgnoredOrigin(it, context.packageName) && it != PHONE_HC_PACKAGE }
                    .distinct()
            }.getOrDefault(emptyList())
        } else emptyList()

        val aggStepsDist = if ((filter.isEmpty() || !hasFilteredSteps) && watchStepOrigins.isNotEmpty()) {
            val preferredOrigins = watchStepOrigins.filter(::isKnownWatchSource).ifEmpty { watchStepOrigins }
            runCatching {
                client.aggregate(
                    AggregateRequest(
                        metrics = setOf(StepsRecord.COUNT_TOTAL, DistanceRecord.DISTANCE_TOTAL),
                        timeRangeFilter = TimeRangeFilter.between(dayStart, dayEnd),
                        dataOriginFilter = preferredOrigins.map { DataOrigin(it) }.toSet()
                    )
                )
            }.getOrNull() ?: rawAggDay
        } else rawAggDay
        val aggDay = rawAggDay

        val sleepDurationMin = runCatching {
            val sleepRecs = readPagedWithFallback(client, SleepSessionRecord::class, sleepStart, dayEnd, filter)
                .filter { rec ->
                    !isSelfEstimatedSleepRecord(
                        originPackage = rec.metadata.dataOrigin.packageName,
                        clientRecordId = rec.metadata.clientRecordId,
                        appPackageName = context.packageName
                    )
                }
            val merged = mergeSleepIntervalsMinutes(sleepRecs.map { it.startTime to it.endTime })
            merged.takeIf { it > 0 }?.toLong()
        }.onFailure { Log.w(TAG, "readTodaySummary sleepRead failed", it) }.getOrNull()

        val latestSpo2 = runCatching {
            readPagedWithFallback(client, OxygenSaturationRecord::class, dayStart.minus(Duration.ofHours(12)), dayEnd, filter)
                .maxByOrNull { it.time }?.percentage?.value
        }.onFailure { Log.w(TAG, "readTodaySummary spo2 failed", it) }.getOrNull()

        // 3A: General HeartRateRecord aggregate + samples
        val hrRecords = runCatching {
            readPagedWithFallback(client, HeartRateRecord::class, hrReadStart, dayEnd, filter)
        }.onFailure { Log.w(TAG, "readTodaySummary HeartRateRecord read failed", it) }.getOrDefault(emptyList())
        val dayHrAgg = runCatching {
            val primaryAgg = client.aggregate(
                AggregateRequest(
                    metrics = setOf(HeartRateRecord.BPM_AVG, HeartRateRecord.BPM_MIN, HeartRateRecord.BPM_MAX),
                    timeRangeFilter = TimeRangeFilter.between(dayStart, dayEnd),
                    dataOriginFilter = filter
                )
            )
            if (primaryAgg[HeartRateRecord.BPM_AVG] != null || filter.isEmpty()) primaryAgg else {
                client.aggregate(
                    AggregateRequest(
                        metrics = setOf(HeartRateRecord.BPM_AVG, HeartRateRecord.BPM_MIN, HeartRateRecord.BPM_MAX),
                        timeRangeFilter = TimeRangeFilter.between(dayStart, dayEnd),
                        dataOriginFilter = emptySet()
                    )
                )
            }
        }.onFailure { Log.w(TAG, "readTodaySummary HR aggregate failed", it) }.getOrNull()
        val hrSamples = hrRecords.flatMap { rec ->
            rec.samples.map { s -> s.time to s.beatsPerMinute.toInt() }
        }
        val todayHrBpms = hrSamples
            .filter { (t, bpm) -> !t.isBefore(dayStart) && !t.isAfter(dayEnd) && bpm in 35..220 }
            .map { it.second }
        val dailyHrAvg = dayHrAgg?.get(HeartRateRecord.BPM_AVG)?.toInt()
            ?: todayHrBpms.takeIf { it.isNotEmpty() }?.average()?.toInt()
        val dailyHrMin = dayHrAgg?.get(HeartRateRecord.BPM_MIN)?.toInt()
            ?: todayHrBpms.minOrNull()
        val dailyHrMax = dayHrAgg?.get(HeartRateRecord.BPM_MAX)?.toInt()
            ?: todayHrBpms.maxOrNull()

        // 3B: RestingHeartRateRecord -> fallback to 5th percentile night/daily HeartRateRecord samples
        val rhrRecords = runCatching {
            val primary = readPaged(client, RestingHeartRateRecord::class, dayStart.minus(Duration.ofDays(3)), dayEnd, filter)
                .filter { !isIgnoredOrigin(it.metadata.dataOrigin.packageName) }
            if (primary.isNotEmpty() || filter.isEmpty()) primary else {
                readPaged(client, RestingHeartRateRecord::class, dayStart.minus(Duration.ofDays(3)), dayEnd, emptySet())
                    .filter { !isIgnoredOrigin(it.metadata.dataOrigin.packageName) }
            }
        }.onFailure { Log.w(TAG, "readTodaySummary RestingHeartRateRecord failed", it) }.getOrDefault(emptyList())

        val directRhr = rhrRecords.maxByOrNull { it.time }?.beatsPerMinute?.toInt()
        var isRhrEstimated = false
        var latestRhr = directRhr

        val todaySleepRecords = runCatching {
            readPaged(client, SleepSessionRecord::class, sleepStart, dayEnd, emptySet())
                .filter { !isIgnoredOrigin(it.metadata.dataOrigin.packageName) }
        }.onFailure { Log.w(TAG, "readTodaySummary SleepSessionRecord failed", it) }.getOrDefault(emptyList())
        val todaySessions = runCatching {
            readPaged(client, ExerciseSessionRecord::class, dayStart, dayEnd, emptySet())
                .filter { !isIgnoredOrigin(it.metadata.dataOrigin.packageName) }
        }.onFailure { Log.w(TAG, "readTodaySummary ExerciseSessionRecord failed", it) }.getOrDefault(emptyList())

        if (latestRhr == null) {
            val sleepWindows = todaySleepRecords.map { it.startTime to it.endTime }
            val fallbackRhr = computeRestingHrFallbackFromSamples(hrSamples, sleepWindows, zone)
                ?: deriveRestingHrFromDailyAgg(
                    sleepAvgBpm = null,
                    sleepMinBpm = null,
                    dailyMinBpm = dailyHrMin?.toLong(),
                    dailyAvgBpm = dailyHrAvg?.toLong()
                )
            if (fallbackRhr != null) {
                latestRhr = fallbackRhr
                isRhrEstimated = true
            }
        }

        Log.i(
            TAG,
            "readTodaySummary($date): HeartRateRecord=${hrRecords.size} (samples=${hrSamples.size}, todayAvg=$dailyHrAvg, min=$dailyHrMin, max=$dailyHrMax), RestingHeartRateRecord=${rhrRecords.size} (rhr=$latestRhr, estimated=$isRhrEstimated), ExerciseSessionRecord=${todaySessions.size}"
        )

        val latestWeight = runCatching {
            readPaged(client, WeightRecord::class, dayStart.minus(Duration.ofDays(30)), dayEnd, emptySet())
                .maxByOrNull { it.time }?.weight?.inKilograms
        }.getOrNull()

        val latestResp = runCatching {
            readPagedWithFallback(client, RespiratoryRateRecord::class, dayStart.minus(Duration.ofHours(18)), dayEnd, filter)
                .sortedByDescending { it.time }
                .firstNotNullOfOrNull { normalizeRespiratoryRate(it.rate) }
        }.onFailure { Log.w(TAG, "readTodaySummary RespiratoryRateRecord failed", it) }.getOrNull()

        // Resolve watch active calories using user-selected origin (OHealth uses TotalCaloriesBurnedRecord;
        // Garmin Connect / Health Sync / Samsung Health use ActiveCaloriesBurnedRecord with fallback).
        val watchActiveKcalToday = runCatching {
            val rawActiveRecords = readPagedWithFallback(
                client = client,
                recordType = ActiveCaloriesBurnedRecord::class,
                start = dayStart,
                end = dayEnd,
                originFilter = filter
            ).map { rec ->
                RawCalorieRecordInput(
                    startTime = rec.startTime,
                    endTime = rec.endTime,
                    kcal = rec.energy.inKilocalories,
                    originPackage = rec.metadata.dataOrigin.packageName
                )
            }
            val rawTotalRecords = readPagedWithFallback(
                client = client,
                recordType = TotalCaloriesBurnedRecord::class,
                start = dayStart,
                end = dayEnd,
                originFilter = filter
            ).map { rec ->
                RawCalorieRecordInput(
                    startTime = rec.startTime,
                    endTime = rec.endTime,
                    kcal = rec.energy.inKilocalories,
                    originPackage = rec.metadata.dataOrigin.packageName
                )
            }
            resolveWatchActiveCaloriesByDate(
                activeRecords = rawActiveRecords,
                totalRecords = rawTotalRecords,
                selectedOriginPackage = originPackage,
                appPackageName = context.packageName,
                zone = zone
            )[date]?.takeIf { it > 0.0 }
        }.onFailure { Log.w(TAG, "readTodaySummary watch calories failed", it) }.getOrNull()

        HcTodaySummary(
            date = date,
            steps = aggStepsDist?.get(StepsRecord.COUNT_TOTAL),
            distanceKm = aggStepsDist?.get(DistanceRecord.DISTANCE_TOTAL)?.inKilometers,
            activeKcal = watchActiveKcalToday,
            workoutMinutes = aggDay?.get(ExerciseSessionRecord.EXERCISE_DURATION_TOTAL)?.toMinutes(),
            sleepMinutes = sleepDurationMin,
            latestSpo2Percent = latestSpo2,
            latestRestingHr = latestRhr,
            isRestingHrEstimated = isRhrEstimated,
            dailyHrAvg = dailyHrAvg,
            dailyHrMin = dailyHrMin,
            dailyHrMax = dailyHrMax,
            latestRespiratoryRate = latestResp,
            latestWeightKg = latestWeight
        )
    }

    override suspend fun readDailyActivityHistory(
        days: Int,
        originPackage: String?
    ): List<HcDailyActivity> = withContext(Dispatchers.IO) {
        val client = clientOrNull() ?: return@withContext emptyList()
        val hasHistory = historyGranted(client)
        val safeDays = days.coerceIn(1, 90)
        val effectiveDays = if (hasHistory) safeDays else minOf(safeDays, 29)
        val today = LocalDate.now()
        val startDate = today.minusDays((effectiveDays - 1).toLong())
        val filter = originPackage?.let { setOf(DataOrigin(it)) } ?: emptySet()

        val zone = ZoneId.systemDefault()
        val bucketsByDate = runCatching {
            client.aggregateGroupByPeriod(
                AggregateGroupByPeriodRequest(
                    metrics = setOf(
                        StepsRecord.COUNT_TOTAL,
                        DistanceRecord.DISTANCE_TOTAL,
                        ExerciseSessionRecord.EXERCISE_DURATION_TOTAL
                    ),
                    timeRangeFilter = TimeRangeFilter.between(
                        startDate.atStartOfDay(),
                        today.plusDays(1).atStartOfDay()
                    ),
                    timeRangeSlicer = Period.ofDays(1),
                    dataOriginFilter = filter
                )
            ).associateBy { it.startTime.toLocalDate() }
        }.onFailure { Log.w(TAG, "readDailyActivityHistory failed", it) }.getOrDefault(emptyMap())

        // Resolve daily watch active calories for any watch source (Garmin Connect, Health Sync, OHealth, Samsung Health, etc.)
        val rangeStartInstant = startDate.atStartOfDay(zone).toInstant()
        val rangeEndInstant = today.plusDays(1).atStartOfDay(zone).toInstant()
        val watchActiveByDate = runCatching {
            val rawActiveRecords = readPagedWithFallback(
                client = client,
                recordType = ActiveCaloriesBurnedRecord::class,
                start = rangeStartInstant,
                end = rangeEndInstant,
                originFilter = filter
            ).map { rec ->
                RawCalorieRecordInput(
                    startTime = rec.startTime,
                    endTime = rec.endTime,
                    kcal = rec.energy.inKilocalories,
                    originPackage = rec.metadata.dataOrigin.packageName
                )
            }
            val rawTotalRecords = readPagedWithFallback(
                client = client,
                recordType = TotalCaloriesBurnedRecord::class,
                start = rangeStartInstant,
                end = rangeEndInstant,
                originFilter = filter
            ).map { rec ->
                RawCalorieRecordInput(
                    startTime = rec.startTime,
                    endTime = rec.endTime,
                    kcal = rec.energy.inKilocalories,
                    originPackage = rec.metadata.dataOrigin.packageName
                )
            }
            resolveWatchActiveCaloriesByDate(
                activeRecords = rawActiveRecords,
                totalRecords = rawTotalRecords,
                selectedOriginPackage = originPackage,
                appPackageName = context.packageName,
                zone = zone
            )
        }.onFailure { Log.w(TAG, "readDailyActivityHistory watch calories failed", it) }
            .getOrDefault(emptyMap())

        // Isolate watch steps/distance from com.android.healthconnect.phone when originPackage == null
        // or when the selected origin returned no steps across the window
        val hasAnyFilteredSteps = bucketsByDate.values.any { (it.result[StepsRecord.COUNT_TOTAL] ?: 0L) > 0L }
        val watchBucketsByDate = if (filter.isEmpty() || !hasAnyFilteredSteps) {
            val watchOrigins = runCatching {
                readPaged(
                    client,
                    StepsRecord::class,
                    rangeStartInstant,
                    rangeEndInstant,
                    emptySet()
                )
                    .map { it.metadata.dataOrigin.packageName }
                    .filter { !isIgnoredOrigin(it, context.packageName) && it != PHONE_HC_PACKAGE }
                    .distinct()
            }.getOrDefault(emptyList())
            val preferred = watchOrigins.filter(::isKnownWatchSource).ifEmpty { watchOrigins }
            if (preferred.isNotEmpty()) {
                runCatching {
                    client.aggregateGroupByPeriod(
                        AggregateGroupByPeriodRequest(
                            metrics = setOf(StepsRecord.COUNT_TOTAL, DistanceRecord.DISTANCE_TOTAL),
                            timeRangeFilter = TimeRangeFilter.between(
                                startDate.atStartOfDay(),
                                today.plusDays(1).atStartOfDay()
                            ),
                            timeRangeSlicer = Period.ofDays(1),
                            dataOriginFilter = preferred.map { DataOrigin(it) }.toSet()
                        )
                    ).associateBy { it.startTime.toLocalDate() }
                }.getOrDefault(emptyMap())
            } else emptyMap()
        } else emptyMap()

        (0 until effectiveDays).map { offset ->
            val d = startDate.plusDays(offset.toLong())
            val res = bucketsByDate[d]?.result
            val watchRes = watchBucketsByDate[d]?.result
            val activeKcal = watchActiveByDate[d] ?: 0.0
            val watchSteps = watchRes?.get(StepsRecord.COUNT_TOTAL)
            val watchDistKm = watchRes?.get(DistanceRecord.DISTANCE_TOTAL)?.inKilometers
            HcDailyActivity(
                date = d,
                steps = watchSteps?.takeIf { it > 0L } ?: res?.get(StepsRecord.COUNT_TOTAL) ?: 0L,
                distanceKm = watchDistKm?.takeIf { it > 0.0 } ?: res?.get(DistanceRecord.DISTANCE_TOTAL)?.inKilometers ?: 0.0,
                activeKcal = activeKcal,
                workoutMinutes = res?.get(ExerciseSessionRecord.EXERCISE_DURATION_TOTAL)?.toMinutes() ?: 0L
            )
        }
    }

    override suspend fun readDailyVitalsHistory(
        days: Int,
        originPackage: String?
    ): List<HcDailyVitals> = withContext(Dispatchers.IO) {
        val client = clientOrNull() ?: return@withContext emptyList()
        val granted = runCatching { client.permissionController.getGrantedPermissions() }.getOrDefault(emptySet())
        val hasHistory = HealthPermission.PERMISSION_READ_HEALTH_DATA_HISTORY in granted
        val safeDays = days.coerceIn(1, 90)
        val effectiveDays = if (hasHistory) safeDays else minOf(safeDays, 29)
        val zone = ZoneId.systemDefault()
        val today = LocalDate.now(zone)
        val startDate = today.minusDays((effectiveDays - 1).toLong())
        val rawRangeStart = startDate.minusDays(1).atTime(18, 0).atZone(zone).toInstant()
        val historyFloor = Instant.now().minus(Duration.ofDays(29))
        val rangeStart = if (hasHistory) rawRangeStart else maxOf(rawRangeStart, historyFloor)
        val rangeEnd = today.plusDays(1).atStartOfDay(zone).toInstant()

        val filter = originPackage?.let { setOf(DataOrigin(it)) } ?: emptySet()
        val sleepByDate = mutableMapOf<LocalDate, Int>()
        val sleepWindowsByDate = mutableMapOf<LocalDate, MutableList<Pair<Instant, Instant>>>()
        runCatching {
            readPagedWithFallback(client, SleepSessionRecord::class, rangeStart, rangeEnd, filter)
                .filter { rec ->
                    !isSelfEstimatedSleepRecord(
                        originPackage = rec.metadata.dataOrigin.packageName,
                        clientRecordId = rec.metadata.clientRecordId,
                        appPackageName = context.packageName
                    )
                }
                .forEach { rec ->
                    if (rec.endTime.isAfter(rec.startTime)) {
                        val d = rec.endTime.atZone(zone).toLocalDate()
                        sleepWindowsByDate.getOrPut(d) { mutableListOf() }.add(rec.startTime to rec.endTime)
                    }
                }
            sleepWindowsByDate.forEach { (d, windows) ->
                val mergedMins = mergeSleepIntervalsMinutes(windows)
                if (mergedMins > 0) {
                    sleepByDate[d] = mergedMins
                }
            }
        }.onFailure { Log.w(TAG, "readDailyVitalsHistory SleepSessionRecord failed", it) }

        val rhrRecords = runCatching {
            readPagedWithFallback(client, RestingHeartRateRecord::class, rangeStart, rangeEnd, filter)
        }.onFailure { Log.w(TAG, "readDailyVitalsHistory RestingHeartRateRecord failed", it) }.getOrDefault(emptyList())

        val rhrByDate = mutableMapOf<LocalDate, MutableList<Int>>()
        rhrRecords.forEach { rec ->
            val d = rec.time.atZone(zone).toLocalDate()
            rhrByDate.getOrPut(d) { mutableListOf() }.add(rec.beatsPerMinute.toInt())
        }

        // Read HeartRateRecord samples for fallback Resting HR + daily logging
        val hrRecords = runCatching {
            readPagedWithFallback(client, HeartRateRecord::class, rangeStart, rangeEnd, filter)
        }.onFailure { Log.w(TAG, "readDailyVitalsHistory HeartRateRecord failed", it) }.getOrDefault(emptyList())

        val hrSamplesByDate = mutableMapOf<LocalDate, MutableList<Pair<Instant, Int>>>()
        var totalHrSamples = 0
        hrRecords.forEach { rec ->
            rec.samples.forEach { s ->
                totalHrSamples++
                val d = s.time.atZone(zone).toLocalDate()
                hrSamplesByDate.getOrPut(d) { mutableListOf() }.add(s.time to s.beatsPerMinute.toInt())
            }
        }

        val sessionCount = runCatching {
            readPaged(client, ExerciseSessionRecord::class, rangeStart, rangeEnd, emptySet())
                .count { !isIgnoredOrigin(it.metadata.dataOrigin.packageName) }
        }.onFailure { Log.w(TAG, "readDailyVitalsHistory ExerciseSessionRecord count failed", it) }.getOrDefault(0)

        Log.i(
            TAG,
            "readDailyVitalsHistory($effectiveDays d, history=$hasHistory): permissions=${granted.sorted()}, HeartRateRecord=${hrRecords.size} (samples=$totalHrSamples), RestingHeartRateRecord=${rhrRecords.size}, ExerciseSessionRecord=$sessionCount"
        )

        val hrBucketsByDate = runCatching {
            client.aggregateGroupByPeriod(
                AggregateGroupByPeriodRequest(
                    metrics = setOf(
                        HeartRateRecord.BPM_AVG,
                        HeartRateRecord.BPM_MIN,
                        HeartRateRecord.BPM_MAX
                    ),
                    timeRangeFilter = TimeRangeFilter.between(
                        startDate.atStartOfDay(),
                        today.plusDays(1).atStartOfDay()
                    ),
                    timeRangeSlicer = Period.ofDays(1),
                    dataOriginFilter = emptySet()
                )
            ).associateBy { it.startTime.toLocalDate() }
        }.onFailure { Log.w(TAG, "readDailyVitalsHistory HR aggregate failed", it) }.getOrDefault(emptyMap())

        val estimatedDates = mutableSetOf<LocalDate>()
        val missingRhrDates = (0 until effectiveDays)
            .map { startDate.plusDays(it.toLong()) }
            .filter { rhrByDate[it].isNullOrEmpty() }
        if (missingRhrDates.isNotEmpty()) {
            for (d in missingRhrDates) {
                val prevEveCutoff = d.minusDays(1).atTime(22, 0).atZone(zone).toInstant()
                val prevEveSamples = hrSamplesByDate[d.minusDays(1)].orEmpty()
                    .filter { (t, _) -> !t.isBefore(prevEveCutoff) }
                val combinedSamples = prevEveSamples + hrSamplesByDate[d].orEmpty()
                val sleepWindows = sleepWindowsByDate[d].orEmpty()

                val sampleFallback = computeRestingHrFallbackFromSamples(combinedSamples, sleepWindows, zone)
                val derived = sampleFallback ?: run {
                    val dailyAgg = hrBucketsByDate[d]?.result
                    deriveRestingHrFromDailyAgg(
                        sleepAvgBpm = null,
                        sleepMinBpm = null,
                        dailyMinBpm = dailyAgg?.get(HeartRateRecord.BPM_MIN),
                        dailyAvgBpm = dailyAgg?.get(HeartRateRecord.BPM_AVG)
                    )
                }
                if (derived != null) {
                    rhrByDate.getOrPut(d) { mutableListOf() }.add(derived)
                    estimatedDates += d
                }
            }
        }

        val spo2ByDate = mutableMapOf<LocalDate, MutableList<Pair<Instant, Double>>>()
        runCatching {
            readPagedWithFallback(client, OxygenSaturationRecord::class, rangeStart, rangeEnd, filter)
                .forEach { rec ->
                    val d = rec.time.atZone(zone).toLocalDate()
                    val v = rec.percentage.value
                    if (v in 70.0..100.0) {
                        spo2ByDate.getOrPut(d) { mutableListOf() }.add(rec.time to v)
                    }
                }
        }.onFailure { Log.w(TAG, "readDailyVitalsHistory SpO2 failed", it) }

        val respRateByDate = mutableMapOf<LocalDate, MutableList<Double>>()
        runCatching {
            readPagedWithFallback(client, RespiratoryRateRecord::class, rangeStart, rangeEnd, filter)
                .forEach { rec ->
                    val normalized = normalizeRespiratoryRate(rec.rate)
                    if (normalized != null) {
                        val d = rec.time.atZone(zone).toLocalDate()
                        respRateByDate.getOrPut(d) { mutableListOf() }.add(normalized)
                    }
                }
        }.onFailure { Log.w(TAG, "readDailyVitalsHistory RespiratoryRateRecord failed", it) }

        val tempDeltaByDate = mutableMapOf<LocalDate, MutableList<Double>>()
        runCatching {
            readPagedWithFallback(client, SkinTemperatureRecord::class, rangeStart, rangeEnd, filter)
                .forEach { rec ->
                    val d = rec.endTime.atZone(zone).toLocalDate()
                    rec.deltas.forEach { delta ->
                        tempDeltaByDate.getOrPut(d) { mutableListOf() }.add(delta.delta.inCelsius)
                    }
                }
        }.onFailure { Log.w(TAG, "readDailyVitalsHistory SkinTemperature failed", it) }
        runCatching {
            val bodyTemps = readPagedWithFallback(client, BodyTemperatureRecord::class, rangeStart, rangeEnd, filter)
            if (bodyTemps.isNotEmpty()) {
                val sortedVals = bodyTemps.map { it.temperature.inCelsius }.sorted()
                val baseline = if (sortedVals.size >= 3) sortedVals[sortedVals.size / 2] else 36.6
                bodyTemps.groupBy { it.time.atZone(zone).toLocalDate() }
                    .forEach { (d, recs) ->
                        if (tempDeltaByDate[d].isNullOrEmpty()) {
                            val avgTemp = recs.map { it.temperature.inCelsius }.average()
                            tempDeltaByDate.getOrPut(d) { mutableListOf() }.add(avgTemp - baseline)
                        }
                    }
            }
        }.onFailure { Log.w(TAG, "readDailyVitalsHistory BodyTemperature failed", it) }

        val activityByDate = readDailyActivityHistory(effectiveDays, originPackage).associateBy { it.date }

        (0 until effectiveDays).map { offset ->
            val d = startDate.plusDays(offset.toLong())
            val act = activityByDate[d]
            val dayHrBpms = hrSamplesByDate[d].orEmpty().map { it.second }.filter { it in 35..220 }
            val dayHrAgg = hrBucketsByDate[d]?.result
            val dayHrAvg = dayHrBpms.takeIf { it.isNotEmpty() }?.average()?.toInt()
                ?: dayHrAgg?.get(HeartRateRecord.BPM_AVG)?.toInt()
            val dayHrMin = dayHrBpms.minOrNull() ?: dayHrAgg?.get(HeartRateRecord.BPM_MIN)?.toInt()
            val dayHrMax = dayHrBpms.maxOrNull() ?: dayHrAgg?.get(HeartRateRecord.BPM_MAX)?.toInt()

            val daySpo2Samples = spo2ByDate[d].orEmpty()
            val sleepWins = sleepWindowsByDate[d].orEmpty()
            val nightSpo2Min = if (sleepWins.isNotEmpty()) {
                val prevEveSamples = spo2ByDate[d.minusDays(1)].orEmpty()
                (prevEveSamples + daySpo2Samples)
                    .filter { (t, _) -> sleepWins.any { (ws, we) -> !t.isBefore(ws) && !t.isAfter(we) } }
                    .minOfOrNull { it.second }
            } else {
                daySpo2Samples
                    .filter { (t, _) ->
                        val h = t.atZone(zone).hour
                        h in 0..7 || h >= 23
                    }
                    .minOfOrNull { it.second }
            }

            HcDailyVitals(
                date = d,
                sleepMinutes = sleepByDate[d]?.coerceAtMost(1440),
                restingHr = rhrByDate[d]?.let { list -> list.average().toInt() },
                isRestingHrEstimated = d in estimatedDates,
                dailyHrAvg = dayHrAvg,
                dailyHrMin = dayHrMin,
                dailyHrMax = dayHrMax,
                spo2Avg = daySpo2Samples.takeIf { it.isNotEmpty() }?.map { it.second }?.average(),
                spo2MinNight = nightSpo2Min,
                respiratoryRateAvg = respRateByDate[d]?.takeIf { it.isNotEmpty() }?.average(),
                wristTempDeltaC = tempDeltaByDate[d]?.let { list -> list.average() },
                steps = act?.steps?.toInt()?.takeIf { it > 0 },
                activeKcal = act?.activeKcal?.takeIf { it > 0.0 }
            )
        }
    }

    override suspend fun readWatchActivities(
        start: Instant,
        end: Instant,
        originPackage: String?
    ): List<HcWatchActivity> = withContext(Dispatchers.IO) {
        val client = clientOrNull() ?: return@withContext emptyList()
        val hasHistory = historyGranted(client)
        val historyFloor = Instant.now().minus(Duration.ofDays(29))
        val effectiveStart = if (hasHistory) start else maxOf(start, historyFloor)
        val filter = originPackage?.let { setOf(DataOrigin(it)) } ?: emptySet()
        val sessions = runCatching {
            val primary = readPaged(client, ExerciseSessionRecord::class, effectiveStart, end, filter)
                .filter { !isIgnoredOrigin(it.metadata.dataOrigin.packageName) }
            if (primary.isNotEmpty() || filter.isEmpty()) primary else {
                readPaged(client, ExerciseSessionRecord::class, effectiveStart, end, emptySet())
                    .filter { !isIgnoredOrigin(it.metadata.dataOrigin.packageName) }
            }
        }.onFailure { Log.w(TAG, "readWatchActivities ExerciseSessionRecord failed", it) }.getOrDefault(emptyList())

        Log.i(TAG, "readWatchActivities: ExerciseSessionRecord=${sessions.size} (originFilter=${originPackage ?: "ALL"})")

        sessions.sortedByDescending { it.startTime }.map { rec ->
            val sessionRange = TimeRangeFilter.between(rec.startTime, rec.endTime)
            val agg = runCatching {
                client.aggregate(
                    AggregateRequest(
                        metrics = setOf(
                            DistanceRecord.DISTANCE_TOTAL,
                            ActiveCaloriesBurnedRecord.ACTIVE_CALORIES_TOTAL,
                            TotalCaloriesBurnedRecord.ENERGY_TOTAL,
                            StepsRecord.COUNT_TOTAL,
                            HeartRateRecord.BPM_AVG,
                            HeartRateRecord.BPM_MIN,
                            HeartRateRecord.BPM_MAX
                        ),
                        timeRangeFilter = sessionRange,
                        dataOriginFilter = setOf(rec.metadata.dataOrigin)
                    )
                )
            }.onFailure { Log.w(TAG, "readWatchActivities aggregate origin failed", it) }.getOrNull()

            var avgHr = agg?.get(HeartRateRecord.BPM_AVG)?.toInt()
            var minHr = agg?.get(HeartRateRecord.BPM_MIN)?.toInt()
            var maxHr = agg?.get(HeartRateRecord.BPM_MAX)?.toInt()

            // Fallback: aggregate HeartRateRecord across all origins or read raw HeartRateRecord samples in session window
            if (avgHr == null) {
                val allOriginsHr = runCatching {
                    client.aggregate(
                        AggregateRequest(
                            metrics = setOf(
                                HeartRateRecord.BPM_AVG,
                                HeartRateRecord.BPM_MIN,
                                HeartRateRecord.BPM_MAX
                            ),
                            timeRangeFilter = sessionRange,
                            dataOriginFilter = emptySet()
                        )
                    )
                }.getOrNull()
                avgHr = allOriginsHr?.get(HeartRateRecord.BPM_AVG)?.toInt()
                minHr = minHr ?: allOriginsHr?.get(HeartRateRecord.BPM_MIN)?.toInt()
                maxHr = maxHr ?: allOriginsHr?.get(HeartRateRecord.BPM_MAX)?.toInt()
            }
            if (avgHr == null) {
                val rawBpms = runCatching {
                    readPaged(client, HeartRateRecord::class, rec.startTime, rec.endTime, emptySet())
                        .filter { !isIgnoredOrigin(it.metadata.dataOrigin.packageName) }
                        .flatMap { it.samples }
                        .filter { s -> !s.time.isBefore(rec.startTime) && !s.time.isAfter(rec.endTime) }
                        .map { s -> s.beatsPerMinute.toInt() }
                }.getOrDefault(emptyList())
                if (rawBpms.isNotEmpty()) {
                    avgHr = rawBpms.average().toInt()
                    minHr = minHr ?: rawBpms.minOrNull()
                    maxHr = maxHr ?: rawBpms.maxOrNull()
                }
            }

            HcWatchActivity(
                id = rec.metadata.id,
                startTime = rec.startTime,
                endTime = rec.endTime,
                durationSec = Duration.between(rec.startTime, rec.endTime).seconds.coerceAtLeast(1L),
                title = rec.title,
                exerciseTypeName = exerciseTypeLabel(rec.exerciseType),
                originPackage = rec.metadata.dataOrigin.packageName,
                distanceKm = agg?.get(DistanceRecord.DISTANCE_TOTAL)?.inKilometers?.takeIf { it > 0.005 },
                activeKcal = agg?.get(ActiveCaloriesBurnedRecord.ACTIVE_CALORIES_TOTAL)?.inKilocalories?.takeIf { it > 0.5 },
                totalKcal = agg?.get(TotalCaloriesBurnedRecord.ENERGY_TOTAL)?.inKilocalories?.takeIf { it > 0.5 },
                avgHr = avgHr,
                minHr = minHr,
                maxHr = maxHr,
                steps = agg?.get(StepsRecord.COUNT_TOTAL)?.takeIf { it > 0L }
            )
        }
    }

    @OptIn(ExperimentalMindfulnessSessionApi::class)
    override fun auditReadPermissions(): Set<String> = requiredCorePermissions() + setOf(
        HealthPermission.getReadPermission(RespiratoryRateRecord::class),
        HealthPermission.getReadPermission(Vo2MaxRecord::class),
        HealthPermission.getReadPermission(FloorsClimbedRecord::class),
        HealthPermission.getReadPermission(ElevationGainedRecord::class),
        HealthPermission.getReadPermission(SpeedRecord::class),
        HealthPermission.getReadPermission(HydrationRecord::class),
        HealthPermission.getReadPermission(NutritionRecord::class),
        HealthPermission.getReadPermission(BloodPressureRecord::class),
        HealthPermission.getReadPermission(BloodGlucoseRecord::class),
        HealthPermission.getReadPermission(BodyFatRecord::class),
        HealthPermission.getReadPermission(LeanBodyMassRecord::class),
        HealthPermission.getReadPermission(BoneMassRecord::class),
        HealthPermission.getReadPermission(BodyWaterMassRecord::class),
        HealthPermission.getReadPermission(BasalMetabolicRateRecord::class),
        HealthPermission.getReadPermission(HeightRecord::class),
        HealthPermission.getReadPermission(PowerRecord::class),
        HealthPermission.getReadPermission(MindfulnessSessionRecord::class)
    )

    @OptIn(ExperimentalMindfulnessSessionApi::class)
    override suspend fun runFullHealthConnectAudit(days: Int): HcAuditReport = withContext(Dispatchers.IO) {
        val now = Instant.now()
        val client = clientOrNull() ?: return@withContext HcAuditReport(now, days, false, 0, emptyList())
        val granted = runCatching { client.permissionController.getGrantedPermissions() }.getOrDefault(emptySet())
        val hasHistory = HealthPermission.PERMISSION_READ_HEALTH_DATA_HISTORY in granted
        val safeDays = days.coerceIn(1, 90)
        val effectiveDays = if (hasHistory) safeDays else minOf(safeDays, 29)
        val start = now.minus(Duration.ofDays(effectiveDays.toLong()))

        suspend fun <T : Record> probe(
            label: String,
            perm: String,
            klass: KClass<T>,
            sampleCounter: (List<T>) -> Int = { it.size },
            timeOf: (T) -> Instant?,
            previewOf: (List<T>) -> String?
        ): HcAuditItem {
            if (perm !in granted) {
                return HcAuditItem(label, granted = false, recordCount = 0, sampleCount = 0, origins = emptyList(), latestTimestamp = null, preview = null)
            }
            val recs = runCatching {
                readPaged(client, klass, start, now, emptySet())
                    .filter { !isIgnoredOrigin(it.metadata.dataOrigin.packageName) }
            }.getOrDefault(emptyList())
            val origins = recs.map { it.metadata.dataOrigin.packageName }.distinct().sorted()
            val latest = recs.mapNotNull(timeOf).maxOrNull()
            val prev = if (recs.isNotEmpty()) runCatching { previewOf(recs) }.getOrNull() else null
            return HcAuditItem(
                recordType = label,
                granted = true,
                recordCount = recs.size,
                sampleCount = sampleCounter(recs),
                origins = origins,
                latestTimestamp = latest,
                preview = prev
            )
        }

        val items = listOf(
            probe(
                label = "ExerciseSessionRecord",
                perm = HealthPermission.getReadPermission(ExerciseSessionRecord::class),
                klass = ExerciseSessionRecord::class,
                timeOf = { it.endTime },
                previewOf = { recs ->
                    val types = recs.groupingBy { exerciseTypeLabel(it.exerciseType) }.eachCount()
                        .entries.sortedByDescending { it.value }.take(4)
                        .joinToString(", ") { "${it.key}×${it.value}" }
                    types
                }
            ),
            probe(
                label = "HeartRateRecord",
                perm = HealthPermission.getReadPermission(HeartRateRecord::class),
                klass = HeartRateRecord::class,
                sampleCounter = { recs -> recs.sumOf { it.samples.size } },
                timeOf = { r -> r.samples.maxOfOrNull { it.time } ?: r.endTime },
                previewOf = { recs ->
                    val latest = recs.flatMap { it.samples }.maxByOrNull { it.time }
                    latest?.let { "latest=${it.beatsPerMinute} bpm" }
                }
            ),
            probe(
                label = "RestingHeartRateRecord",
                perm = HealthPermission.getReadPermission(RestingHeartRateRecord::class),
                klass = RestingHeartRateRecord::class,
                timeOf = { it.time },
                previewOf = { recs -> recs.maxByOrNull { it.time }?.let { "latest=${it.beatsPerMinute} bpm" } }
            ),
            probe(
                label = "SleepSessionRecord",
                perm = HealthPermission.getReadPermission(SleepSessionRecord::class),
                klass = SleepSessionRecord::class,
                sampleCounter = { recs -> recs.sumOf { it.stages.size.coerceAtLeast(1) } },
                timeOf = { it.endTime },
                previewOf = { recs ->
                    val stages = recs.flatMap { it.stages }
                    val deepMin = stages.filter { it.stage == SleepSessionRecord.STAGE_TYPE_DEEP }
                        .sumOf { Duration.between(it.startTime, it.endTime).toMinutes() }
                    val remMin = stages.filter { it.stage == SleepSessionRecord.STAGE_TYPE_REM }
                        .sumOf { Duration.between(it.startTime, it.endTime).toMinutes() }
                    val lightMin = stages.filter { it.stage == SleepSessionRecord.STAGE_TYPE_LIGHT }
                        .sumOf { Duration.between(it.startTime, it.endTime).toMinutes() }
                    "stages=${stages.size} (deep=${deepMin}m, rem=${remMin}m, light=${lightMin}m)"
                }
            ),
            probe(
                label = "OxygenSaturationRecord",
                perm = HealthPermission.getReadPermission(OxygenSaturationRecord::class),
                klass = OxygenSaturationRecord::class,
                timeOf = { it.time },
                previewOf = { recs -> recs.maxByOrNull { it.time }?.let { String.format(Locale.US, "latest=%.1f%%", it.percentage.value) } }
            ),
            probe(
                label = "StepsRecord",
                perm = HealthPermission.getReadPermission(StepsRecord::class),
                klass = StepsRecord::class,
                timeOf = { it.endTime },
                previewOf = { recs -> "sum=${recs.sumOf { it.count }}" }
            ),
            probe(
                label = "StepsCadenceRecord",
                perm = HealthPermission.getReadPermission(StepsRecord::class),
                klass = StepsCadenceRecord::class,
                sampleCounter = { recs -> recs.sumOf { it.samples.size } },
                timeOf = { it.endTime },
                previewOf = { recs -> "samples=${recs.sumOf { it.samples.size }}" }
            ),
            probe(
                label = "DistanceRecord",
                perm = HealthPermission.getReadPermission(DistanceRecord::class),
                klass = DistanceRecord::class,
                timeOf = { it.endTime },
                previewOf = { recs -> String.format(Locale.US, "total=%.1f km", recs.sumOf { it.distance.inKilometers }) }
            ),
            probe(
                label = "ActiveCaloriesBurnedRecord",
                perm = HealthPermission.getReadPermission(ActiveCaloriesBurnedRecord::class),
                klass = ActiveCaloriesBurnedRecord::class,
                timeOf = { it.endTime },
                previewOf = { recs -> "total=${recs.sumOf { it.energy.inKilocalories }.toInt()} kcal" }
            ),
            probe(
                label = "TotalCaloriesBurnedRecord",
                perm = HealthPermission.getReadPermission(TotalCaloriesBurnedRecord::class),
                klass = TotalCaloriesBurnedRecord::class,
                timeOf = { it.endTime },
                previewOf = { recs -> "total=${recs.sumOf { it.energy.inKilocalories }.toInt()} kcal" }
            ),
            probe(
                label = "SpeedRecord",
                perm = HealthPermission.getReadPermission(SpeedRecord::class),
                klass = SpeedRecord::class,
                sampleCounter = { recs -> recs.sumOf { it.samples.size } },
                timeOf = { it.endTime },
                previewOf = { recs -> "samples=${recs.sumOf { it.samples.size }}" }
            ),
            probe(
                label = "CyclingPedalingCadenceRecord",
                perm = HealthPermission.getReadPermission(ExerciseSessionRecord::class),
                klass = CyclingPedalingCadenceRecord::class,
                sampleCounter = { recs -> recs.sumOf { it.samples.size } },
                timeOf = { it.endTime },
                previewOf = { recs -> "samples=${recs.sumOf { it.samples.size }}" }
            ),
            probe(
                label = "PowerRecord",
                perm = HealthPermission.getReadPermission(PowerRecord::class),
                klass = PowerRecord::class,
                sampleCounter = { recs -> recs.sumOf { it.samples.size } },
                timeOf = { it.endTime },
                previewOf = { recs -> "samples=${recs.sumOf { it.samples.size }}" }
            ),
            probe(
                label = "ElevationGainedRecord",
                perm = HealthPermission.getReadPermission(ElevationGainedRecord::class),
                klass = ElevationGainedRecord::class,
                timeOf = { it.endTime },
                previewOf = { recs -> String.format(Locale.US, "total=%.0f m", recs.sumOf { it.elevation.inMeters }) }
            ),
            probe(
                label = "FloorsClimbedRecord",
                perm = HealthPermission.getReadPermission(FloorsClimbedRecord::class),
                klass = FloorsClimbedRecord::class,
                timeOf = { it.endTime },
                previewOf = { recs -> String.format(Locale.US, "total=%.0f", recs.sumOf { it.floors }) }
            ),
            probe(
                label = "SkinTemperatureRecord",
                perm = HealthPermission.getReadPermission(SkinTemperatureRecord::class),
                klass = SkinTemperatureRecord::class,
                sampleCounter = { recs -> recs.sumOf { it.deltas.size } },
                timeOf = { it.endTime },
                previewOf = { recs -> "deltas=${recs.sumOf { it.deltas.size }}" }
            ),
            probe(
                label = "BodyTemperatureRecord",
                perm = HealthPermission.getReadPermission(BodyTemperatureRecord::class),
                klass = BodyTemperatureRecord::class,
                timeOf = { it.time },
                previewOf = { recs -> recs.maxByOrNull { it.time }?.let { String.format(Locale.US, "latest=%.1f°C", it.temperature.inCelsius) } }
            ),
            probe(
                label = "RespiratoryRateRecord",
                perm = HealthPermission.getReadPermission(RespiratoryRateRecord::class),
                klass = RespiratoryRateRecord::class,
                timeOf = { it.time },
                previewOf = { recs ->
                    recs.maxByOrNull { it.time }?.let { rec ->
                        val norm = normalizeRespiratoryRate(rec.rate)
                        if (norm != null && rec.rate > 50.0) {
                            String.format(Locale.US, "latest=%.1f br/min (raw=%.1f)", norm, rec.rate)
                        } else {
                            String.format(Locale.US, "latest=%.1f br/min", norm ?: rec.rate)
                        }
                    }
                }
            ),
            probe(
                label = "Vo2MaxRecord",
                perm = HealthPermission.getReadPermission(Vo2MaxRecord::class),
                klass = Vo2MaxRecord::class,
                timeOf = { it.time },
                previewOf = { recs -> recs.maxByOrNull { it.time }?.let { String.format(Locale.US, "latest=%.1f", it.vo2MillilitersPerMinuteKilogram) } }
            ),
            probe(
                label = "BloodPressureRecord",
                perm = HealthPermission.getReadPermission(BloodPressureRecord::class),
                klass = BloodPressureRecord::class,
                timeOf = { it.time },
                previewOf = { recs -> recs.maxByOrNull { it.time }?.let { "${it.systolic.inMillimetersOfMercury.toInt()}/${it.diastolic.inMillimetersOfMercury.toInt()}" } }
            ),
            probe(
                label = "BloodGlucoseRecord",
                perm = HealthPermission.getReadPermission(BloodGlucoseRecord::class),
                klass = BloodGlucoseRecord::class,
                timeOf = { it.time },
                previewOf = { recs -> recs.maxByOrNull { it.time }?.let { String.format(Locale.US, "latest=%.1f mmol/L", it.level.inMillimolesPerLiter) } }
            ),
            probe(
                label = "HydrationRecord",
                perm = HealthPermission.getReadPermission(HydrationRecord::class),
                klass = HydrationRecord::class,
                timeOf = { it.endTime },
                previewOf = { recs -> "total=${recs.sumOf { it.volume.inMilliliters }.toInt()} ml" }
            ),
            probe(
                label = "NutritionRecord",
                perm = HealthPermission.getReadPermission(NutritionRecord::class),
                klass = NutritionRecord::class,
                timeOf = { it.endTime },
                previewOf = { recs -> "${recs.size} meals" }
            ),
            probe(
                label = "WeightRecord",
                perm = HealthPermission.getReadPermission(WeightRecord::class),
                klass = WeightRecord::class,
                timeOf = { it.time },
                previewOf = { recs -> recs.maxByOrNull { it.time }?.let { String.format(Locale.US, "latest=%.1f kg", it.weight.inKilograms) } }
            ),
            probe(
                label = "BodyFatRecord",
                perm = HealthPermission.getReadPermission(BodyFatRecord::class),
                klass = BodyFatRecord::class,
                timeOf = { it.time },
                previewOf = { recs -> recs.maxByOrNull { it.time }?.let { String.format(Locale.US, "latest=%.1f%%", it.percentage.value) } }
            ),
            probe(
                label = "LeanBodyMassRecord",
                perm = HealthPermission.getReadPermission(LeanBodyMassRecord::class),
                klass = LeanBodyMassRecord::class,
                timeOf = { it.time },
                previewOf = { recs -> recs.maxByOrNull { it.time }?.let { String.format(Locale.US, "latest=%.1f kg", it.mass.inKilograms) } }
            ),
            probe(
                label = "BoneMassRecord",
                perm = HealthPermission.getReadPermission(BoneMassRecord::class),
                klass = BoneMassRecord::class,
                timeOf = { it.time },
                previewOf = { recs -> recs.maxByOrNull { it.time }?.let { String.format(Locale.US, "latest=%.2f kg", it.mass.inKilograms) } }
            ),
            probe(
                label = "BodyWaterMassRecord",
                perm = HealthPermission.getReadPermission(BodyWaterMassRecord::class),
                klass = BodyWaterMassRecord::class,
                timeOf = { it.time },
                previewOf = { recs -> recs.maxByOrNull { it.time }?.let { String.format(Locale.US, "latest=%.1f kg", it.mass.inKilograms) } }
            ),
            probe(
                label = "BasalMetabolicRateRecord",
                perm = HealthPermission.getReadPermission(BasalMetabolicRateRecord::class),
                klass = BasalMetabolicRateRecord::class,
                timeOf = { it.time },
                previewOf = { recs -> recs.maxByOrNull { it.time }?.let { "${it.basalMetabolicRate.inKilocaloriesPerDay.toInt()} kcal/d" } }
            ),
            probe(
                label = "HeightRecord",
                perm = HealthPermission.getReadPermission(HeightRecord::class),
                klass = HeightRecord::class,
                timeOf = { it.time },
                previewOf = { recs -> recs.maxByOrNull { it.time }?.let { String.format(Locale.US, "%.2f m", it.height.inMeters) } }
            ),
            probe(
                label = "MindfulnessSessionRecord",
                perm = HealthPermission.getReadPermission(MindfulnessSessionRecord::class),
                klass = MindfulnessSessionRecord::class,
                timeOf = { it.endTime },
                previewOf = { recs -> "${recs.size} sessions" }
            )
        )

        val report = HcAuditReport(
            generatedAt = now,
            daysScanned = effectiveDays,
            historyGranted = hasHistory,
            grantedPermissionsCount = granted.size,
            items = items
        )
        Log.i("HC_AUDIT", report.toShareableText(false))
        report
    }

    private suspend fun <T : Record> readPagedWithFallback(
        client: HealthConnectClient,
        recordType: KClass<T>,
        start: Instant,
        end: Instant,
        originFilter: Set<DataOrigin>
    ): List<T> {
        val selfPkg = context.packageName
        val primary = readPaged(client, recordType, start, end, originFilter)
            .filter { !isIgnoredOrigin(it.metadata.dataOrigin.packageName, selfPkg) }
        if (primary.isNotEmpty() || originFilter.isEmpty()) return primary
        return readPaged(client, recordType, start, end, emptySet())
            .filter { !isIgnoredOrigin(it.metadata.dataOrigin.packageName, selfPkg) }
    }

    private suspend fun <T : Record> readPaged(
        client: HealthConnectClient,
        recordType: KClass<T>,
        start: Instant,
        end: Instant,
        originFilter: Set<DataOrigin>?
    ): List<T> {
        val all = mutableListOf<T>()
        var token: String? = null
        do {
            val response = client.readRecords(
                ReadRecordsRequest(
                    recordType = recordType,
                    timeRangeFilter = TimeRangeFilter.between(start, end),
                    dataOriginFilter = originFilter ?: emptySet(),
                    pageToken = token
                )
            )
            all += response.records
            token = response.pageToken
        } while (token != null)
        return all
    }

    companion object {
        private const val TAG = "HealthConnectDataSource"

        /**
         * Returns true if a SleepSessionRecord was written by Health Tracker itself
         * (matching [appPackageName] or `ht_est_sleep_*` clientRecordId) so it is never
         * re-ingested and double-counted on top of native watch sleep.
         */
        fun isSelfEstimatedSleepRecord(
            originPackage: String?,
            clientRecordId: String?,
            appPackageName: String
        ): Boolean {
            if (!originPackage.isNullOrBlank() && originPackage.equals(appPackageName, ignoreCase = true)) {
                return true
            }
            if (clientRecordId?.startsWith("ht_est_sleep_", ignoreCase = true) == true) {
                return true
            }
            return false
        }

        /**
         * Merges overlapping or adjacent `[start, end]` sleep intervals and returns total
         * deduplicated sleep duration in minutes.
         */
        fun mergeSleepIntervalsMinutes(intervals: List<Pair<Instant, Instant>>): Int {
            val valid = intervals
                .filter { (s, e) -> e.isAfter(s) }
                .sortedBy { it.first }
            if (valid.isEmpty()) return 0
            var totalSec = 0L
            var curStart = valid.first().first
            var curEnd = valid.first().second
            for (i in 1 until valid.size) {
                val (s, e) = valid[i]
                if (!s.isAfter(curEnd)) {
                    if (e.isAfter(curEnd)) curEnd = e
                } else {
                    totalSec += Duration.between(curStart, curEnd).seconds
                    curStart = s
                    curEnd = e
                }
            }
            totalSec += Duration.between(curStart, curEnd).seconds
            return (totalSec / 60L).toInt().coerceAtLeast(0)
        }
        const val PHONE_HC_PACKAGE = "com.android.healthconnect.phone"
        const val OHEALTH_PACKAGE = "com.heytap.health.international"
        const val GARMIN_CONNECT_PACKAGE = "com.garmin.android.apps.connectmobile"
        const val HEALTH_SYNC_PACKAGE = "nl.appyhapps.healthsync"
        const val SAMSUNG_HEALTH_PACKAGE = "com.sec.android.app.shealth"

        /**
         * Filters raw TotalCaloriesBurnedRecord entries strictly to OHealth (`com.heytap.health.international`),
         * ignoring phone-origin records (`com.android.healthconnect.phone.*`) and other packages,
         * and sums positive kilocalories per local calendar day.
         */
        fun sumOHealthActiveCaloriesByDate(
            records: List<RawCalorieRecordInput>,
            zone: ZoneId = ZoneId.systemDefault()
        ): Map<LocalDate, Double> {
            val sums = mutableMapOf<LocalDate, Double>()
            for (rec in records) {
                if (rec.originPackage != OHEALTH_PACKAGE) continue
                if (!rec.kcal.isFinite() || rec.kcal <= 0.0) continue
                val date = rec.startTime.atZone(zone).toLocalDate()
                sums[date] = (sums[date] ?: 0.0) + rec.kcal
            }
            return sums
        }

        /**
         * Multi-vendor active calorie resolver:
         * - Ignores `je.fit` / `jefit`, [appPackageName], and noisy phone HC records (`com.android.healthconnect.phone*`).
         * - When [selectedOriginPackage] is OHealth, preserves OHealth's `TotalCaloriesBurnedRecord` active-kcal behavior
         *   with fallback to `ActiveCaloriesBurnedRecord` and other watch origins if empty.
         * - When [selectedOriginPackage] is another watch source (e.g., Garmin Connect, Health Sync, Samsung Health),
         *   prefers `ActiveCaloriesBurnedRecord` from that origin, falling back to `TotalCaloriesBurnedRecord` from that
         *   origin, and finally to all non-ignored non-phone watch origins if empty.
         * - When [selectedOriginPackage] is null, prefers `ActiveCaloriesBurnedRecord` from non-ignored non-phone origins
         *   (or OHealth `TotalCaloriesBurnedRecord` if OHealth is the only watch source).
         */
        fun resolveWatchActiveCaloriesByDate(
            activeRecords: List<RawCalorieRecordInput>,
            totalRecords: List<RawCalorieRecordInput>,
            selectedOriginPackage: String?,
            appPackageName: String = "com.gymtracker.app",
            zone: ZoneId = ZoneId.systemDefault()
        ): Map<LocalDate, Double> {
            fun validNonPhone(list: List<RawCalorieRecordInput>): List<RawCalorieRecordInput> =
                list.filter { rec ->
                    val pkg = rec.originPackage
                    rec.kcal.isFinite() &&
                        rec.kcal > 0.0 &&
                        !isIgnoredOrigin(pkg, appPackageName) &&
                        !pkg.startsWith(PHONE_HC_PACKAGE, ignoreCase = true)
                }

            fun sumByDate(list: List<RawCalorieRecordInput>): Map<LocalDate, Double> {
                val sums = mutableMapOf<LocalDate, Double>()
                for (rec in list) {
                    val d = rec.startTime.atZone(zone).toLocalDate()
                    sums[d] = (sums[d] ?: 0.0) + rec.kcal
                }
                return sums
            }

            val cleanActive = validNonPhone(activeRecords)
            val cleanTotal = validNonPhone(totalRecords)

            if (!selectedOriginPackage.isNullOrBlank()) {
                val selActive = cleanActive.filter { it.originPackage.equals(selectedOriginPackage, ignoreCase = true) }
                val selTotal = cleanTotal.filter { it.originPackage.equals(selectedOriginPackage, ignoreCase = true) }
                if (isLikelyOHealth(selectedOriginPackage)) {
                    if (selTotal.isNotEmpty()) return sumByDate(selTotal)
                    if (selActive.isNotEmpty()) return sumByDate(selActive)
                } else {
                    if (selActive.isNotEmpty()) return sumByDate(selActive)
                    if (selTotal.isNotEmpty()) return sumByDate(selTotal)
                }
            }

            // Fallback across all non-ignored, non-phone origins
            val knownActive = cleanActive.filter { isKnownWatchSource(it.originPackage) }
            if (knownActive.isNotEmpty()) return sumByDate(knownActive)
            if (cleanActive.isNotEmpty()) return sumByDate(cleanActive)

            val knownTotal = cleanTotal.filter { isKnownWatchSource(it.originPackage) }
            if (knownTotal.isNotEmpty()) return sumByDate(knownTotal)
            return sumByDate(cleanTotal)
        }

        /**
         * Combines raw Health Connect body composition records into per-date [HcBodyCompositionReading]
         * snapshots, strictly excluding [appPackageName] and ignored origins so own writes never loop back.
         */
        fun buildBodyCompositionReadings(
            weights: List<RawScaleWeightInput>,
            fats: List<RawScaleMetricInput> = emptyList(),
            leanBodyMasses: List<RawScaleMetricInput> = emptyList(),
            boneMasses: List<RawScaleMetricInput> = emptyList(),
            waterMasses: List<RawScaleMetricInput> = emptyList(),
            bmrs: List<RawScaleMetricInput> = emptyList(),
            appPackageName: String = "com.gymtracker.app",
            zone: ZoneId = ZoneId.systemDefault()
        ): List<HcBodyCompositionReading> {
            val validWeights = weights.filter {
                it.weightKg in 20.0..250.0 &&
                    it.weightKg.isFinite() &&
                    !isIgnoredOrigin(it.originPackage, appPackageName)
            }
            if (validWeights.isEmpty()) return emptyList()

            fun groupClean(list: List<RawScaleMetricInput>): Map<LocalDate, List<RawScaleMetricInput>> =
                list.filter { it.value.isFinite() && !isIgnoredOrigin(it.originPackage, appPackageName) }
                    .groupBy { it.time.atZone(zone).toLocalDate() }

            fun pickMetric(
                dayItems: List<RawScaleMetricInput>?,
                anchorTime: Instant,
                anchorOrigin: String,
                range: ClosedFloatingPointRange<Double>
            ): Double? {
                val candidates = dayItems?.filter { it.value in range }.orEmpty()
                if (candidates.isEmpty()) return null
                val sameOrigin = candidates.filter { it.originPackage.equals(anchorOrigin, ignoreCase = true) }
                val pool = sameOrigin.ifEmpty { candidates }
                return pool.minByOrNull { kotlin.math.abs(Duration.between(it.time, anchorTime).seconds) }?.value
            }

            val fatsByDay = groupClean(fats)
            val lbmByDay = groupClean(leanBodyMasses)
            val boneByDay = groupClean(boneMasses)
            val waterByDay = groupClean(waterMasses)
            val bmrByDay = groupClean(bmrs)

            return validWeights
                .groupBy { it.time.atZone(zone).toLocalDate() }
                .mapNotNull { (date, dayWeights) ->
                    val anchor = dayWeights.maxByOrNull { it.time } ?: return@mapNotNull null
                    val fatPct = pickMetric(fatsByDay[date], anchor.time, anchor.originPackage, 2.0..75.0)
                    val lbmKg = pickMetric(lbmByDay[date], anchor.time, anchor.originPackage, 15.0..180.0)
                    val boneKg = pickMetric(boneByDay[date], anchor.time, anchor.originPackage, 0.5..10.0)
                    val waterMassKg = pickMetric(waterByDay[date], anchor.time, anchor.originPackage, 5.0..150.0)
                    val waterPct = waterMassKg?.let { (it / anchor.weightKg) * 100.0 }?.takeIf { it in 20.0..85.0 }
                    val bmr = pickMetric(bmrByDay[date], anchor.time, anchor.originPackage, 500.0..6000.0)?.toInt()

                    HcBodyCompositionReading(
                        date = date,
                        capturedAtEpochSec = anchor.time.epochSecond,
                        weightKg = anchor.weightKg,
                        fatPercent = fatPct,
                        leanBodyMassKg = lbmKg,
                        boneMassKg = boneKg,
                        waterPercent = waterPct,
                        bmrKcal = bmr,
                        originPackage = anchor.originPackage
                    )
                }
                .sortedBy { it.date }
        }

        /**
         * Guards against the known OHealth bug where RespiratoryRateRecord values are written x10
         * (e.g., 175.0 instead of 17.5 breaths/min).
         */
        fun normalizeRespiratoryRate(rawRate: Double): Double? {
            if (!rawRate.isFinite()) return null
            val scaled = if (rawRate > 50.0) rawRate / 10.0 else rawRate
            return scaled.takeIf { it in 6.0..40.0 }
        }

        fun mapHcSleepStage(stage: Int): SleepStage? = when (stage) {
            SleepSessionRecord.STAGE_TYPE_AWAKE,
            SleepSessionRecord.STAGE_TYPE_OUT_OF_BED,
            SleepSessionRecord.STAGE_TYPE_AWAKE_IN_BED -> SleepStage.AWAKE
            SleepSessionRecord.STAGE_TYPE_LIGHT,
            SleepSessionRecord.STAGE_TYPE_SLEEPING -> SleepStage.LIGHT
            SleepSessionRecord.STAGE_TYPE_DEEP -> SleepStage.DEEP
            SleepSessionRecord.STAGE_TYPE_REM -> SleepStage.REM
            else -> null
        }

        fun deriveRestingHrFromDailyAgg(
            sleepAvgBpm: Long?,
            sleepMinBpm: Long?,
            dailyMinBpm: Long?,
            dailyAvgBpm: Long?
        ): Int? =
            sleepAvgBpm?.toInt()?.takeIf { it in 35..120 }
                ?: sleepMinBpm?.toInt()?.takeIf { it in 35..115 }
                ?: dailyMinBpm?.toInt()?.takeIf { it in 38..115 }
                ?: dailyAvgBpm?.toInt()?.takeIf { it in 40..120 }

        fun computeRestingHrFallbackFromSamples(
            samples: List<Pair<Instant, Int>>,
            nightWindows: List<Pair<Instant, Instant>>,
            zone: ZoneId
        ): Int? {
            val valid = samples.filter { it.second in 35..220 }
            if (valid.isEmpty()) return null
            val nightSamples = valid.filter { (t, _) ->
                val inSleep = nightWindows.any { (s, e) -> !t.isBefore(s) && !t.isAfter(e) }
                val h = t.atZone(zone).hour
                inSleep || h >= 22 || h < 8
            }
            val pool = (if (nightSamples.size >= 3) nightSamples else valid)
                .map { it.second }
                .sorted()
            val idx = ((pool.size - 1) * 0.05).toInt().coerceIn(0, pool.lastIndex)
            return pool[idx].takeIf { it in 35..130 }
        }

        fun isIgnoredOrigin(pkg: String, appPackageName: String? = null): Boolean {
            val lower = pkg.lowercase()
            if (!appPackageName.isNullOrBlank() && pkg.equals(appPackageName, ignoreCase = true)) {
                return true
            }
            return lower.contains("jefit") || lower == "je.fit"
        }

        fun isLikelyOHealth(pkg: String): Boolean {
            val lower = pkg.lowercase()
            return lower.contains("heytap") ||
                lower.contains("oplus") ||
                lower.contains("oneplus") ||
                lower.contains("ohealth")
        }

        fun isKnownWatchSource(pkg: String): Boolean {
            val lower = pkg.lowercase()
            return lower == GARMIN_CONNECT_PACKAGE ||
                lower.contains("garmin") ||
                lower == HEALTH_SYNC_PACKAGE ||
                lower.contains("healthsync") ||
                isLikelyOHealth(lower) ||
                lower == SAMSUNG_HEALTH_PACKAGE ||
                lower.contains("shealth")
        }

        fun watchSourcePriority(pkg: String): Int {
            val lower = pkg.lowercase()
            return when {
                lower == GARMIN_CONNECT_PACKAGE || lower.contains("garmin") -> 40
                lower == HEALTH_SYNC_PACKAGE || lower.contains("healthsync") -> 35
                isLikelyOHealth(lower) -> 30
                lower == SAMSUNG_HEALTH_PACKAGE || lower.contains("shealth") -> 20
                lower.startsWith(PHONE_HC_PACKAGE) -> 0
                else -> 10
            }
        }

        fun watchSourceDisplayName(pkg: String?): String? {
            if (pkg.isNullOrBlank()) return null
            val lower = pkg.lowercase()
            return when {
                lower == GARMIN_CONNECT_PACKAGE || lower.contains("garmin") -> "Garmin Connect"
                lower == HEALTH_SYNC_PACKAGE || lower.contains("healthsync") -> "Health Sync"
                isLikelyOHealth(lower) -> "OHealth"
                lower == SAMSUNG_HEALTH_PACKAGE || lower.contains("shealth") -> "Samsung Health"
                else -> null
            }
        }

        fun exerciseTypeLabel(type: Int): String = when (type) {
            ExerciseSessionRecord.EXERCISE_TYPE_STRENGTH_TRAINING -> "STRENGTH_TRAINING"
            ExerciseSessionRecord.EXERCISE_TYPE_WEIGHTLIFTING -> "WEIGHTLIFTING"
            ExerciseSessionRecord.EXERCISE_TYPE_CALISTHENICS -> "CALISTHENICS"
            ExerciseSessionRecord.EXERCISE_TYPE_RUNNING -> "RUNNING"
            ExerciseSessionRecord.EXERCISE_TYPE_RUNNING_TREADMILL -> "RUNNING_TREADMILL"
            ExerciseSessionRecord.EXERCISE_TYPE_WALKING -> "WALKING"
            ExerciseSessionRecord.EXERCISE_TYPE_HIKING -> "HIKING"
            ExerciseSessionRecord.EXERCISE_TYPE_BIKING -> "BIKING"
            ExerciseSessionRecord.EXERCISE_TYPE_BIKING_STATIONARY -> "BIKING_STATIONARY"
            ExerciseSessionRecord.EXERCISE_TYPE_ROWING_MACHINE -> "ROWING_MACHINE"
            ExerciseSessionRecord.EXERCISE_TYPE_ELLIPTICAL -> "ELLIPTICAL"
            ExerciseSessionRecord.EXERCISE_TYPE_SWIMMING_POOL -> "SWIMMING_POOL"
            ExerciseSessionRecord.EXERCISE_TYPE_SWIMMING_OPEN_WATER -> "SWIMMING_OPEN_WATER"
            ExerciseSessionRecord.EXERCISE_TYPE_STAIR_CLIMBING -> "STAIR_CLIMBING"
            ExerciseSessionRecord.EXERCISE_TYPE_STAIR_CLIMBING_MACHINE -> "STAIR_CLIMBING"
            ExerciseSessionRecord.EXERCISE_TYPE_HIGH_INTENSITY_INTERVAL_TRAINING -> "HIIT"
            ExerciseSessionRecord.EXERCISE_TYPE_YOGA -> "YOGA"
            ExerciseSessionRecord.EXERCISE_TYPE_BADMINTON -> "BADMINTON"
            ExerciseSessionRecord.EXERCISE_TYPE_SOCCER -> "SOCCER"
            ExerciseSessionRecord.EXERCISE_TYPE_TENNIS -> "TENNIS"
            ExerciseSessionRecord.EXERCISE_TYPE_SKIING -> "SKIING"
            ExerciseSessionRecord.EXERCISE_TYPE_OTHER_WORKOUT -> "WORKOUT"
            else -> "TYPE_$type"
        }
    }
}
