package com.gymtracker.app.data.health

import android.content.Context
import android.util.Log
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.HealthConnectFeatures
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.ActiveCaloriesBurnedRecord
import androidx.health.connect.client.records.BasalMetabolicRateRecord
import androidx.health.connect.client.records.BodyFatRecord
import androidx.health.connect.client.records.BodyTemperatureRecord
import androidx.health.connect.client.records.BodyWaterMassRecord
import androidx.health.connect.client.records.BoneMassRecord
import androidx.health.connect.client.records.DistanceRecord
import androidx.health.connect.client.records.ExerciseSessionRecord
import androidx.health.connect.client.records.HeartRateRecord
import androidx.health.connect.client.records.HeartRateVariabilityRmssdRecord
import androidx.health.connect.client.records.LeanBodyMassRecord
import androidx.health.connect.client.records.OxygenSaturationRecord
import androidx.health.connect.client.records.Record
import androidx.health.connect.client.records.RestingHeartRateRecord
import androidx.health.connect.client.records.SkinTemperatureRecord
import androidx.health.connect.client.records.SleepSessionRecord
import androidx.health.connect.client.records.StepsRecord
import androidx.health.connect.client.records.TotalCaloriesBurnedRecord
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
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.Period
import java.time.ZoneId
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.reflect.KClass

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
        HealthPermission.getReadPermission(HeartRateVariabilityRmssdRecord::class),
        HealthPermission.getReadPermission(TotalCaloriesBurnedRecord::class),
        HealthPermission.getReadPermission(ActiveCaloriesBurnedRecord::class),
        HealthPermission.getReadPermission(StepsRecord::class),
        HealthPermission.getReadPermission(DistanceRecord::class),
        HealthPermission.getReadPermission(SleepSessionRecord::class),
        HealthPermission.getReadPermission(OxygenSaturationRecord::class),
        HealthPermission.getReadPermission(SkinTemperatureRecord::class),
        HealthPermission.getReadPermission(BodyTemperatureRecord::class),
        HealthPermission.getReadPermission(WeightRecord::class)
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
            return@withContext HcPermissionState(
                sdkAvailability = status,
                coreReadGranted = false,
                historyGranted = false,
                historySupported = false,
                backgroundGranted = false,
                backgroundSupported = false
            )
        }

        val granted = runCatching { client.permissionController.getGrantedPermissions() }.getOrDefault(emptySet())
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
            hrvReadGranted = HealthPermission.getReadPermission(HeartRateVariabilityRmssdRecord::class) in granted,
            skinTempReadGranted = HealthPermission.getReadPermission(SkinTemperatureRecord::class) in granted,
            bodyTempReadGranted = HealthPermission.getReadPermission(BodyTemperatureRecord::class) in granted,
            scaleWriteGranted = HealthPermission.getWritePermission(WeightRecord::class) in granted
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

    override suspend fun discoverOrigins(daysBack: Long): List<HcOriginInfo> = withContext(Dispatchers.IO) {
        val client = clientOrNull() ?: return@withContext emptyList()
        val end = Instant.now()
        val start = end.minus(Duration.ofDays(daysBack))
        val sessionCounts = mutableMapOf<String, Int>()
        val hrCounts = mutableMapOf<String, Int>()

        runCatching {
            readPaged(client, ExerciseSessionRecord::class, start, end, null).forEach { r ->
                val pkg = r.metadata.dataOrigin.packageName
                if (!isIgnoredOrigin(pkg)) {
                    sessionCounts[pkg] = (sessionCounts[pkg] ?: 0) + 1
                }
            }
        }
        runCatching {
            readPaged(client, HeartRateRecord::class, start, end, null).forEach { r ->
                val pkg = r.metadata.dataOrigin.packageName
                if (!isIgnoredOrigin(pkg)) {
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
                isLikelyOHealth = isLikelyOHealth(pkg)
            )
        }.sortedWith(
            compareByDescending<HcOriginInfo> { it.isLikelyOHealth }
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
            readPaged(client, ExerciseSessionRecord::class, start, end, filter)
                .filter { !isIgnoredOrigin(it.metadata.dataOrigin.packageName) }
                .map { rec ->
                    HcSession(
                        id = rec.metadata.id,
                        startTime = rec.startTime,
                        endTime = rec.endTime,
                        title = rec.title,
                        exerciseTypeName = exerciseTypeLabel(rec.exerciseType),
                        originPackage = rec.metadata.dataOrigin.packageName
                    )
                }
        }.getOrDefault(emptyList())
    }

    override suspend fun readHeartRateSamples(
        start: Instant,
        end: Instant,
        originPackage: String?
    ): List<HcHrSample> = withContext(Dispatchers.IO) {
        val client = clientOrNull() ?: return@withContext emptyList()
        val filter = originPackage?.let { setOf(DataOrigin(it)) } ?: emptySet()
        runCatching {
            readPaged(client, HeartRateRecord::class, start, end, filter)
                .filter { !isIgnoredOrigin(it.metadata.dataOrigin.packageName) }
                .flatMap { rec ->
                    rec.samples.map { s ->
                        HcHrSample(time = s.time, bpm = s.beatsPerMinute.toInt())
                    }
                }
                .filter { !it.time.isBefore(start) && !it.time.isAfter(end) }
                .sortedBy { it.time }
                .distinctBy { it.time }
        }.getOrDefault(emptyList())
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
            readPaged(client, TotalCaloriesBurnedRecord::class, start, end, filter)
                .filter { !isIgnoredOrigin(it.metadata.dataOrigin.packageName) }
                .forEach { rec ->
                    result += HcCalorieSlice(
                        startTime = rec.startTime,
                        endTime = rec.endTime,
                        kcal = rec.energy.inKilocalories,
                        kind = CalorieKind.TOTAL
                    )
                }
        }
        runCatching {
            readPaged(client, ActiveCaloriesBurnedRecord::class, start, end, filter)
                .filter { !isIgnoredOrigin(it.metadata.dataOrigin.packageName) }
                .forEach { rec ->
                    result += HcCalorieSlice(
                        startTime = rec.startTime,
                        endTime = rec.endTime,
                        kcal = rec.energy.inKilocalories,
                        kind = CalorieKind.ACTIVE
                    )
                }
        }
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
        val filter = originPackage?.let { setOf(DataOrigin(it)) } ?: emptySet()

        val aggDay = runCatching {
            client.aggregate(
                AggregateRequest(
                    metrics = setOf(
                        StepsRecord.COUNT_TOTAL,
                        DistanceRecord.DISTANCE_TOTAL,
                        ActiveCaloriesBurnedRecord.ACTIVE_CALORIES_TOTAL,
                        ExerciseSessionRecord.EXERCISE_DURATION_TOTAL
                    ),
                    timeRangeFilter = TimeRangeFilter.between(dayStart, dayEnd),
                    dataOriginFilter = filter
                )
            )
        }.getOrNull()

        val sleepDurationMin = runCatching {
            val sleepAgg = client.aggregate(
                AggregateRequest(
                    metrics = setOf(SleepSessionRecord.SLEEP_DURATION_TOTAL),
                    timeRangeFilter = TimeRangeFilter.between(sleepStart, dayEnd),
                    dataOriginFilter = filter
                )
            )
            sleepAgg[SleepSessionRecord.SLEEP_DURATION_TOTAL]?.toMinutes()
        }.getOrNull()

        val latestSpo2 = runCatching {
            readPaged(client, OxygenSaturationRecord::class, dayStart.minus(Duration.ofHours(12)), dayEnd, filter)
                .filter { !isIgnoredOrigin(it.metadata.dataOrigin.packageName) }
                .maxByOrNull { it.time }?.percentage?.value
                ?: if (filter.isNotEmpty()) {
                    readPaged(client, OxygenSaturationRecord::class, dayStart.minus(Duration.ofHours(12)), dayEnd, emptySet())
                        .filter { !isIgnoredOrigin(it.metadata.dataOrigin.packageName) }
                        .maxByOrNull { it.time }?.percentage?.value
                } else null
        }.getOrNull()

        var latestRhr = runCatching {
            readPaged(client, RestingHeartRateRecord::class, dayStart.minus(Duration.ofDays(3)), dayEnd, filter)
                .filter { !isIgnoredOrigin(it.metadata.dataOrigin.packageName) }
                .maxByOrNull { it.time }?.beatsPerMinute?.toInt()
                ?: if (filter.isNotEmpty()) {
                    readPaged(client, RestingHeartRateRecord::class, dayStart.minus(Duration.ofDays(3)), dayEnd, emptySet())
                        .filter { !isIgnoredOrigin(it.metadata.dataOrigin.packageName) }
                        .maxByOrNull { it.time }?.beatsPerMinute?.toInt()
                } else null
        }.getOrNull()

        if (latestRhr == null) {
            val todaySleep = runCatching {
                readPaged(client, SleepSessionRecord::class, sleepStart, dayEnd, emptySet())
                    .filter { !isIgnoredOrigin(it.metadata.dataOrigin.packageName) }
                    .maxByOrNull { Duration.between(it.startTime, it.endTime).seconds }
            }.getOrNull()
            val sleepAgg = todaySleep?.let { s ->
                runCatching {
                    client.aggregate(
                        AggregateRequest(
                            metrics = setOf(HeartRateRecord.BPM_AVG, HeartRateRecord.BPM_MIN),
                            timeRangeFilter = TimeRangeFilter.between(s.startTime, s.endTime),
                            dataOriginFilter = emptySet()
                        )
                    )
                }.getOrNull()
            }
            val dayAgg = runCatching {
                client.aggregate(
                    AggregateRequest(
                        metrics = setOf(HeartRateRecord.BPM_MIN, HeartRateRecord.BPM_AVG),
                        timeRangeFilter = TimeRangeFilter.between(dayStart.minus(Duration.ofHours(12)), dayEnd),
                        dataOriginFilter = emptySet()
                    )
                )
            }.getOrNull()
            latestRhr = deriveRestingHrFromDailyAgg(
                sleepAvgBpm = sleepAgg?.get(HeartRateRecord.BPM_AVG),
                sleepMinBpm = sleepAgg?.get(HeartRateRecord.BPM_MIN),
                dailyMinBpm = dayAgg?.get(HeartRateRecord.BPM_MIN),
                dailyAvgBpm = dayAgg?.get(HeartRateRecord.BPM_AVG)
            ) ?: runCatching {
                readPaged(client, HeartRateRecord::class, dayStart.minus(Duration.ofHours(12)), dayEnd, emptySet())
                    .filter { !isIgnoredOrigin(it.metadata.dataOrigin.packageName) }
                    .flatMap { it.samples }
                    .maxByOrNull { it.time }
                    ?.beatsPerMinute
                    ?.toInt()
                    ?.takeIf { it in 35..130 }
            }.getOrNull()
        }

        val latestWeight = runCatching {
            readPaged(client, WeightRecord::class, dayStart.minus(Duration.ofDays(30)), dayEnd, emptySet())
                .maxByOrNull { it.time }?.weight?.inKilograms
        }.getOrNull()

        HcTodaySummary(
            date = date,
            steps = aggDay?.get(StepsRecord.COUNT_TOTAL),
            distanceKm = aggDay?.get(DistanceRecord.DISTANCE_TOTAL)?.inKilometers,
            activeKcal = aggDay?.get(ActiveCaloriesBurnedRecord.ACTIVE_CALORIES_TOTAL)?.inKilocalories,
            workoutMinutes = aggDay?.get(ExerciseSessionRecord.EXERCISE_DURATION_TOTAL)?.toMinutes(),
            sleepMinutes = sleepDurationMin,
            latestSpo2Percent = latestSpo2,
            latestRestingHr = latestRhr,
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

        val bucketsByDate = runCatching {
            client.aggregateGroupByPeriod(
                AggregateGroupByPeriodRequest(
                    metrics = setOf(
                        StepsRecord.COUNT_TOTAL,
                        DistanceRecord.DISTANCE_TOTAL,
                        ActiveCaloriesBurnedRecord.ACTIVE_CALORIES_TOTAL,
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
        }.getOrDefault(emptyMap())

        (0 until effectiveDays).map { offset ->
            val d = startDate.plusDays(offset.toLong())
            val res = bucketsByDate[d]?.result
            HcDailyActivity(
                date = d,
                steps = res?.get(StepsRecord.COUNT_TOTAL) ?: 0L,
                distanceKm = res?.get(DistanceRecord.DISTANCE_TOTAL)?.inKilometers ?: 0.0,
                activeKcal = res?.get(ActiveCaloriesBurnedRecord.ACTIVE_CALORIES_TOTAL)?.inKilocalories ?: 0.0,
                workoutMinutes = res?.get(ExerciseSessionRecord.EXERCISE_DURATION_TOTAL)?.toMinutes() ?: 0L
            )
        }
    }

    override suspend fun readDailyVitalsHistory(
        days: Int,
        originPackage: String?
    ): List<HcDailyVitals> = withContext(Dispatchers.IO) {
        val client = clientOrNull() ?: return@withContext emptyList()
        val hasHistory = historyGranted(client)
        val safeDays = days.coerceIn(1, 90)
        val effectiveDays = if (hasHistory) safeDays else minOf(safeDays, 29)
        val zone = ZoneId.systemDefault()
        val today = LocalDate.now(zone)
        val startDate = today.minusDays((effectiveDays - 1).toLong())
        val rawRangeStart = startDate.minusDays(1).atTime(18, 0).atZone(zone).toInstant()
        val historyFloor = Instant.now().minus(Duration.ofDays(29))
        val rangeStart = if (hasHistory) rawRangeStart else maxOf(rawRangeStart, historyFloor)
        val rangeEnd = today.plusDays(1).atStartOfDay(zone).toInstant()

        val sleepByDate = mutableMapOf<LocalDate, Int>()
        val sleepWindowsByDate = mutableMapOf<LocalDate, MutableList<Pair<Instant, Instant>>>()
        runCatching {
            readPaged(client, SleepSessionRecord::class, rangeStart, rangeEnd, emptySet())
                .filter { !isIgnoredOrigin(it.metadata.dataOrigin.packageName) }
                .forEach { rec ->
                    val d = rec.endTime.atZone(zone).toLocalDate()
                    val mins = Duration.between(rec.startTime, rec.endTime).toMinutes().toInt()
                    if (mins > 0) {
                        sleepByDate[d] = (sleepByDate[d] ?: 0) + mins
                        sleepWindowsByDate.getOrPut(d) { mutableListOf() }.add(rec.startTime to rec.endTime)
                    }
                }
        }

        val rhrByDate = mutableMapOf<LocalDate, MutableList<Int>>()
        runCatching {
            readPaged(client, RestingHeartRateRecord::class, rangeStart, rangeEnd, emptySet())
                .filter { !isIgnoredOrigin(it.metadata.dataOrigin.packageName) }
                .forEach { rec ->
                    val d = rec.time.atZone(zone).toLocalDate()
                    rhrByDate.getOrPut(d) { mutableListOf() }.add(rec.beatsPerMinute.toInt())
                }
        }

        val missingRhrDates = (0 until effectiveDays)
            .map { startDate.plusDays(it.toLong()) }
            .filter { rhrByDate[it].isNullOrEmpty() }
        if (missingRhrDates.isNotEmpty()) {
            val hrBucketsByDate = runCatching {
                client.aggregateGroupByPeriod(
                    AggregateGroupByPeriodRequest(
                        metrics = setOf(HeartRateRecord.BPM_MIN, HeartRateRecord.BPM_AVG),
                        timeRangeFilter = TimeRangeFilter.between(
                            startDate.atStartOfDay(),
                            today.plusDays(1).atStartOfDay()
                        ),
                        timeRangeSlicer = Period.ofDays(1),
                        dataOriginFilter = emptySet()
                    )
                ).associateBy { it.startTime.toLocalDate() }
            }.getOrDefault(emptyMap())

            for (d in missingRhrDates) {
                val longestSleep = sleepWindowsByDate[d]
                    ?.maxByOrNull { (s, e) -> Duration.between(s, e).seconds }
                val sleepAgg = longestSleep?.let { (sStart, sEnd) ->
                    runCatching {
                        client.aggregate(
                            AggregateRequest(
                                metrics = setOf(HeartRateRecord.BPM_AVG, HeartRateRecord.BPM_MIN),
                                timeRangeFilter = TimeRangeFilter.between(sStart, sEnd),
                                dataOriginFilter = emptySet()
                            )
                        )
                    }.getOrNull()
                }
                val dailyAgg = hrBucketsByDate[d]?.result
                deriveRestingHrFromDailyAgg(
                    sleepAvgBpm = sleepAgg?.get(HeartRateRecord.BPM_AVG),
                    sleepMinBpm = sleepAgg?.get(HeartRateRecord.BPM_MIN),
                    dailyMinBpm = dailyAgg?.get(HeartRateRecord.BPM_MIN),
                    dailyAvgBpm = dailyAgg?.get(HeartRateRecord.BPM_AVG)
                )?.let { derived ->
                    rhrByDate.getOrPut(d) { mutableListOf() }.add(derived)
                }
            }
        }

        val hrvByDate = mutableMapOf<LocalDate, MutableList<Double>>()
        runCatching {
            readPaged(client, HeartRateVariabilityRmssdRecord::class, rangeStart, rangeEnd, emptySet())
                .filter { !isIgnoredOrigin(it.metadata.dataOrigin.packageName) }
                .forEach { rec ->
                    val d = rec.time.atZone(zone).toLocalDate()
                    hrvByDate.getOrPut(d) { mutableListOf() }.add(rec.heartRateVariabilityMillis)
                }
        }

        val spo2ByDate = mutableMapOf<LocalDate, MutableList<Double>>()
        runCatching {
            readPaged(client, OxygenSaturationRecord::class, rangeStart, rangeEnd, emptySet())
                .filter { !isIgnoredOrigin(it.metadata.dataOrigin.packageName) }
                .forEach { rec ->
                    val d = rec.time.atZone(zone).toLocalDate()
                    spo2ByDate.getOrPut(d) { mutableListOf() }.add(rec.percentage.value)
                }
        }

        val tempDeltaByDate = mutableMapOf<LocalDate, MutableList<Double>>()
        runCatching {
            readPaged(client, SkinTemperatureRecord::class, rangeStart, rangeEnd, emptySet())
                .filter { !isIgnoredOrigin(it.metadata.dataOrigin.packageName) }
                .forEach { rec ->
                    val d = rec.endTime.atZone(zone).toLocalDate()
                    rec.deltas.forEach { delta ->
                        tempDeltaByDate.getOrPut(d) { mutableListOf() }.add(delta.delta.inCelsius)
                    }
                }
        }
        runCatching {
            val bodyTemps = readPaged(client, BodyTemperatureRecord::class, rangeStart, rangeEnd, emptySet())
                .filter { !isIgnoredOrigin(it.metadata.dataOrigin.packageName) }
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
        }

        val activityByDate = readDailyActivityHistory(effectiveDays, originPackage).associateBy { it.date }

        (0 until effectiveDays).map { offset ->
            val d = startDate.plusDays(offset.toLong())
            val act = activityByDate[d]
            HcDailyVitals(
                date = d,
                sleepMinutes = sleepByDate[d]?.coerceAtMost(1440),
                restingHr = rhrByDate[d]?.let { list -> list.average().toInt() },
                hrvMs = hrvByDate[d]?.let { list -> list.average() },
                spo2Avg = spo2ByDate[d]?.let { list -> list.average() },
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
        val filter = originPackage?.let { setOf(DataOrigin(it)) } ?: emptySet()
        val sessions = runCatching {
            readPaged(client, ExerciseSessionRecord::class, start, end, filter)
                .filter { !isIgnoredOrigin(it.metadata.dataOrigin.packageName) }
        }.getOrDefault(emptyList())

        sessions.sortedByDescending { it.startTime }.map { rec ->
            val agg = runCatching {
                client.aggregate(
                    AggregateRequest(
                        metrics = setOf(
                            DistanceRecord.DISTANCE_TOTAL,
                            ActiveCaloriesBurnedRecord.ACTIVE_CALORIES_TOTAL,
                            TotalCaloriesBurnedRecord.ENERGY_TOTAL,
                            StepsRecord.COUNT_TOTAL,
                            HeartRateRecord.BPM_AVG,
                            HeartRateRecord.BPM_MAX
                        ),
                        timeRangeFilter = TimeRangeFilter.between(rec.startTime, rec.endTime),
                        dataOriginFilter = setOf(rec.metadata.dataOrigin)
                    )
                )
            }.getOrNull()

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
                avgHr = agg?.get(HeartRateRecord.BPM_AVG)?.toInt(),
                maxHr = agg?.get(HeartRateRecord.BPM_MAX)?.toInt(),
                steps = agg?.get(StepsRecord.COUNT_TOTAL)?.takeIf { it > 0L }
            )
        }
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

        fun isIgnoredOrigin(pkg: String): Boolean {
            val lower = pkg.lowercase()
            return lower.contains("jefit") || lower == "je.fit"
        }

        fun isLikelyOHealth(pkg: String): Boolean {
            val lower = pkg.lowercase()
            return lower.contains("heytap") ||
                lower.contains("oplus") ||
                lower.contains("oneplus") ||
                lower.contains("ohealth")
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
