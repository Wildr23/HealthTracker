package com.gymtracker.app.ui.health

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gymtracker.app.data.db.BodyPainLogEntity
import com.gymtracker.app.data.db.BodyWeightDao
import com.gymtracker.app.data.db.BodyWeightEntity
import com.gymtracker.app.data.db.BodyZone
import com.gymtracker.app.data.db.DailyVitalsEntity
import com.gymtracker.app.data.db.DataSource
import com.gymtracker.app.data.db.HealthEventEntity
import com.gymtracker.app.data.db.HealthEventType
import com.gymtracker.app.data.db.LabMarkerEntity
import com.gymtracker.app.data.db.LabReportEntity
import com.gymtracker.app.data.db.LabReportWithMarkers
import com.gymtracker.app.data.db.Muscle
import com.gymtracker.app.data.health.HealthDataSource
import com.gymtracker.app.data.prefs.UserPreferences
import com.gymtracker.app.data.prefs.UserPreferencesRepository
import com.gymtracker.app.data.repo.HealthJournalRepository
import com.gymtracker.app.data.repo.LabsRepository
import com.gymtracker.app.data.repo.SupplementRepository
import com.gymtracker.app.data.repo.VitalsRepository
import com.gymtracker.app.data.repo.WorkoutRepository
import com.gymtracker.app.data.scale.ScaleReadingSnapshot
import com.gymtracker.app.data.scale.ScaleReadingsRepository
import com.gymtracker.app.domain.BodyCompositionMetric
import com.gymtracker.app.domain.BodyMetricRange
import com.gymtracker.app.domain.BodyMetricSeries
import com.gymtracker.app.domain.BodyMetricSeriesResult
import com.gymtracker.app.domain.CheckupPlan
import com.gymtracker.app.domain.DailyReadinessSnapshot
import com.gymtracker.app.domain.ReadinessEngine
import com.gymtracker.app.domain.ReadinessStatus
import com.gymtracker.app.domain.SmartCheckupEngine
import com.gymtracker.app.domain.VitalsMetric
import com.gymtracker.app.domain.affectedMuscles
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import javax.inject.Inject

data class HealthUiState(
    val vitals: List<DailyVitalsEntity> = emptyList(),
    val readiness: DailyReadinessSnapshot = DailyReadinessSnapshot(
        score0To100 = 80,
        status = ReadinessStatus.GOOD,
        latestSleepMinutes = null,
        avgSleep7dMinutes = null,
        latestRhr = null,
        baselineRhr14d = null,
        latestHrvMs = null,
        baselineHrv14d = null,
        latestSpo2 = null,
        latestTempDeltaC = null,
        signals = emptyList()
    ),
    val selectedVitalsMetric: VitalsMetric = VitalsMetric.SLEEP_HOURS,
    val selectedVitalsDays: Int = 30,
    val isSyncingVitals: Boolean = false,
    val labReports: List<LabReportWithMarkers> = emptyList(),
    val checkupPlan: CheckupPlan = CheckupPlan(emptyList(), 0, emptyList(), emptyList(), "", ""),
    val healthEvents: List<HealthEventEntity> = emptyList(),
    val painLogs: List<BodyPainLogEntity> = emptyList(),
    val activePain72h: List<BodyPainLogEntity> = emptyList(),
    val painMuscleIntensity: Map<Muscle, Float> = emptyMap(),
    val bodyWeights: List<BodyWeightEntity> = emptyList(),
    val latestStats: BodyWeightEntity? = null,
    val heightCm: Int = 182,
    val birthYear: Int = 1993,
    val isMale: Boolean = true,
    val savedBannerVisible: Boolean = false,
    val scaleReadingsByDate: Map<LocalDate, ScaleReadingSnapshot> = emptyMap(),
    val latestScaleReading: ScaleReadingSnapshot? = null,
    val selectedMetric: BodyCompositionMetric = BodyCompositionMetric.WEIGHT_KG,
    val selectedRange: BodyMetricRange = BodyMetricRange.M3,
    val showWeightOverlay: Boolean = false,
    val metricSeries: BodyMetricSeriesResult = BodyMetricSeriesResult(
        metric = BodyCompositionMetric.WEIGHT_KG,
        points = emptyList(),
        latest = null,
        delta = null,
        min = null,
        max = null,
        average = null,
        isDeltaGood = null
    )
)

@HiltViewModel
class HealthViewModel @Inject constructor(
    private val bodyWeightDao: BodyWeightDao,
    private val workoutRepository: WorkoutRepository,
    private val prefsRepo: UserPreferencesRepository,
    private val scaleReadingsRepository: ScaleReadingsRepository,
    private val vitalsRepository: VitalsRepository,
    private val labsRepository: LabsRepository,
    private val healthJournalRepository: HealthJournalRepository,
    private val supplementRepository: SupplementRepository,
    private val healthDataSource: HealthDataSource
) : ViewModel() {

    private val savedFlag = MutableStateFlow(false)
    private val selectedMetric = MutableStateFlow(BodyCompositionMetric.WEIGHT_KG)
    private val selectedRange = MutableStateFlow(BodyMetricRange.M3)
    private val weightOverlay = MutableStateFlow(false)
    private val selectedVitalsMetric = MutableStateFlow(VitalsMetric.SLEEP_HOURS)
    private val selectedVitalsDays = MutableStateFlow(30)
    private val syncingVitals = MutableStateFlow(false)

    private val uiControlsFlow = combine(
        savedFlag,
        selectedMetric,
        selectedRange,
        weightOverlay,
        combine(selectedVitalsMetric, selectedVitalsDays, syncingVitals) { vm, vd, sv -> Triple(vm, vd, sv) }
    ) { saved, metric, range, overlay, vTriple ->
        ControlsBundle(saved, metric, range, overlay, vTriple.first, vTriple.second, vTriple.third)
    }

    private val healthPlusFlow = combine(
        vitalsRepository.observeVitals(90),
        labsRepository.observeReportsWithMarkers(),
        healthJournalRepository.observeEvents(),
        healthJournalRepository.observeAllPainLogs(),
        supplementRepository.observeVisibleStack()
    ) { vitals, labs, events, pain, stack ->
        HealthPlusBundle(vitals, labs, events, pain, stack)
    }

    val uiState: StateFlow<HealthUiState> = combine(
        bodyWeightDao.observeAll(),
        prefsRepo.preferences,
        scaleReadingsRepository.readingsByDate,
        workoutRepository.observeCompletedWorkouts(),
        combine(uiControlsFlow, healthPlusFlow) { ctrl, hp -> ctrl to hp }
    ) { list, prefs, scaleMap, completedWorkouts, (ctrl, hp) ->
        val valid = list.firstOrNull { !it.flaggedOutlier } ?: list.firstOrNull()
        val latestScale = scaleMap.entries.maxByOrNull { it.key }?.value
        val series = BodyMetricSeries.buildSeries(
            metric = ctrl.metric,
            bodyWeights = list,
            scaleReadingsByDate = scaleMap,
            range = ctrl.range,
            heightCm = prefs.heightCm
        )

        val today = LocalDate.now()
        val hasActiveIllness = hp.events.any { ev ->
            ev.deletedAt == null &&
                ev.type == HealthEventType.ILLNESS &&
                (ev.endDate == null || !ev.endDate.isBefore(today))
        }
        val readiness = ReadinessEngine.computeReadiness(hp.vitals, hasActiveIllness)

        val currentWeightKg = valid?.kg ?: latestScale?.weightKg ?: prefs.defaultBodyWeightKg
        val lastWorkoutAt = completedWorkouts
            .firstOrNull { !it.workout.excludedFromStats && !it.workout.isInProgress }
            ?.workout?.startedAt
        val checkupPlan = SmartCheckupEngine.buildPlan(
            reports = hp.labs,
            stack = hp.stack,
            weightKg = currentWeightKg,
            readiness = readiness,
            lastWorkoutAt = lastWorkoutAt,
            today = today
        )

        val cutoff72h = Instant.now().minusSeconds(72 * 3600L)
        val activePain72h = hp.pain.filter { it.deletedAt == null && !it.loggedAt.isBefore(cutoff72h) }
        val painIntensity = mutableMapOf<Muscle, Float>()
        for (p in activePain72h) {
            val factor = (p.painLevel1To10 / 10f).coerceIn(0.2f, 1.0f)
            for (m in p.bodyZone.affectedMuscles()) {
                val prev = painIntensity[m] ?: 0f
                if (factor > prev) painIntensity[m] = factor
            }
        }

        HealthUiState(
            vitals = hp.vitals,
            readiness = readiness,
            selectedVitalsMetric = ctrl.vitalsMetric,
            selectedVitalsDays = ctrl.vitalsDays,
            isSyncingVitals = ctrl.syncingVitals,
            labReports = hp.labs,
            checkupPlan = checkupPlan,
            healthEvents = hp.events,
            painLogs = hp.pain,
            activePain72h = activePain72h,
            painMuscleIntensity = painIntensity,
            bodyWeights = list,
            latestStats = valid,
            heightCm = prefs.heightCm,
            birthYear = prefs.birthYear,
            isMale = prefs.isMale,
            savedBannerVisible = ctrl.saved,
            scaleReadingsByDate = scaleMap,
            latestScaleReading = latestScale,
            selectedMetric = ctrl.metric,
            selectedRange = ctrl.range,
            showWeightOverlay = ctrl.overlay,
            metricSeries = series
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), HealthUiState())

    init {
        syncVitalsFromWatch()
    }

    fun syncVitalsFromWatch() {
        viewModelScope.launch {
            syncingVitals.value = true
            runCatching {
                val p = healthDataSource.getPermissionState()
                if (p.coreReadGranted) {
                    vitalsRepository.syncFromHealthConnect(60)
                }
            }
            syncingVitals.value = false
        }
    }

    fun selectVitalsMetric(metric: VitalsMetric) {
        selectedVitalsMetric.value = metric
    }

    fun selectVitalsDays(days: Int) {
        selectedVitalsDays.value = days
    }

    fun saveLabReport(report: LabReportEntity, markers: List<LabMarkerEntity>) {
        viewModelScope.launch {
            labsRepository.saveReportWithMarkers(report, markers)
        }
    }

    fun deleteLabReport(reportId: Long) {
        viewModelScope.launch {
            labsRepository.deleteReport(reportId)
        }
    }

    fun saveHealthEvent(event: HealthEventEntity) {
        viewModelScope.launch {
            healthJournalRepository.saveEvent(event)
        }
    }

    fun closeHealthEvent(eventId: Long) {
        viewModelScope.launch {
            healthJournalRepository.closeEvent(eventId)
        }
    }

    fun deleteHealthEvent(eventId: Long) {
        viewModelScope.launch {
            healthJournalRepository.deleteEvent(eventId)
        }
    }

    fun logBodyPain(zone: BodyZone, level1To10: Int, note: String?) {
        viewModelScope.launch {
            healthJournalRepository.logPain(zone, level1To10, note)
        }
    }

    fun deletePainLog(id: Long) {
        viewModelScope.launch {
            healthJournalRepository.deletePainLog(id)
        }
    }

    fun selectMetric(metric: BodyCompositionMetric) {
        selectedMetric.value = metric
    }

    fun selectRange(range: BodyMetricRange) {
        selectedRange.value = range
    }

    fun toggleWeightOverlay() {
        weightOverlay.value = !weightOverlay.value
    }

    fun addBodyWeight(kg: Double, date: LocalDate = LocalDate.now()) {
        viewModelScope.launch {
            workoutRepository.addManualBodyWeight(date, kg)
        }
    }

    fun toggleOutlier(entry: BodyWeightEntity) {
        viewModelScope.launch {
            workoutRepository.toggleBodyWeightOutlier(entry)
        }
    }

    fun saveBodyStats(
        kg: Double,
        fatPercent: Double?,
        waistCm: Double?,
        chestCm: Double?,
        armsCm: Double?,
        forearmsCm: Double?,
        shouldersCm: Double?,
        hipsCm: Double?,
        thighsCm: Double?,
        calvesCm: Double?,
        neckCm: Double?,
        heightCm: Int
    ) {
        viewModelScope.launch {
            prefsRepo.setHeightCm(heightCm)
            val today = LocalDate.now()
            val existing = bodyWeightDao.findByDateAndSource(today, DataSource.APP)
            bodyWeightDao.upsert(
                BodyWeightEntity(
                    id = existing?.id ?: 0,
                    date = today,
                    kg = kg,
                    source = DataSource.APP,
                    fatPercent = fatPercent,
                    chestCm = chestCm,
                    armsCm = armsCm,
                    waistCm = waistCm,
                    hipsCm = hipsCm,
                    thighsCm = thighsCm,
                    calvesCm = calvesCm,
                    shouldersCm = shouldersCm,
                    neckCm = neckCm,
                    forearmsCm = forearmsCm,
                    flaggedOutlier = false,
                    remoteId = existing?.remoteId ?: java.util.UUID.randomUUID().toString(),
                    updatedAt = Instant.now()
                )
            )
            savedFlag.value = true
        }
    }

    fun clearSavedBanner() {
        savedFlag.value = false
    }

    private data class ControlsBundle(
        val saved: Boolean,
        val metric: BodyCompositionMetric,
        val range: BodyMetricRange,
        val overlay: Boolean,
        val vitalsMetric: VitalsMetric,
        val vitalsDays: Int,
        val syncingVitals: Boolean
    )

    private data class HealthPlusBundle(
        val vitals: List<DailyVitalsEntity>,
        val labs: List<LabReportWithMarkers>,
        val events: List<HealthEventEntity>,
        val pain: List<BodyPainLogEntity>,
        val stack: List<com.gymtracker.app.data.db.SupplementWithSchedules>
    )
}
