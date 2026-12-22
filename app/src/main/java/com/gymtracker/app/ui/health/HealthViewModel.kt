package com.gymtracker.app.ui.health

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gymtracker.app.data.db.AllergyRecordEntity
import com.gymtracker.app.data.db.BodyPainLogEntity
import com.gymtracker.app.data.db.BodyWeightDao
import com.gymtracker.app.data.db.BodyWeightEntity
import com.gymtracker.app.data.db.BodyZone
import com.gymtracker.app.data.db.DailyVitalsEntity
import com.gymtracker.app.data.db.DataSource
import com.gymtracker.app.data.db.DoctorVisitEntity
import com.gymtracker.app.data.db.HealthEventEntity
import com.gymtracker.app.data.db.HealthEventType
import com.gymtracker.app.data.db.LabMarkerEntity
import com.gymtracker.app.data.db.LabReportEntity
import com.gymtracker.app.data.db.LabReportWithMarkers
import com.gymtracker.app.data.db.MedicalCaseEntity
import com.gymtracker.app.data.db.MedicalCaseStatus
import com.gymtracker.app.data.db.MedicalPrescriptionEntity
import com.gymtracker.app.data.db.Muscle
import com.gymtracker.app.data.db.SupplementWithSchedules
import com.gymtracker.app.data.health.EmrAttachmentStorage
import com.gymtracker.app.data.health.HcHrSample
import com.gymtracker.app.data.health.HcPermissionState
import com.gymtracker.app.data.health.HealthDataSource
import com.gymtracker.app.data.health.MedicalDocumentOcrEngine
import com.gymtracker.app.data.prefs.ScaleSourceMode
import com.gymtracker.app.data.prefs.UserPreferences
import com.gymtracker.app.data.prefs.UserPreferencesRepository
import com.gymtracker.app.data.repo.AiCoachRepository
import com.gymtracker.app.data.repo.DailyHrCacheEntry
import com.gymtracker.app.data.repo.HealthJournalRepository
import com.gymtracker.app.data.repo.LabsRepository
import com.gymtracker.app.data.repo.MedicalRecordsRepository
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
import com.gymtracker.app.domain.DoctorBriefGenerator
import com.gymtracker.app.domain.LabDocumentTextParser
import com.gymtracker.app.domain.LabReferenceCatalog
import com.gymtracker.app.domain.LiveDaytimeHrContext
import com.gymtracker.app.domain.LiveDaytimeHrSample
import com.gymtracker.app.domain.MedicalDocumentType
import com.gymtracker.app.domain.MedicalSafetyAlert
import com.gymtracker.app.domain.MedicalSafetyEngine
import com.gymtracker.app.domain.ParsedLabReportDraft
import com.gymtracker.app.domain.ParsedVisitDraft
import com.gymtracker.app.domain.PrescriptionTextParser
import com.gymtracker.app.domain.ReadinessEngine
import com.gymtracker.app.domain.ReadinessStatus
import com.gymtracker.app.domain.SmartCheckupEngine
import com.gymtracker.app.domain.VitalsMetric
import com.gymtracker.app.domain.affectedMuscles
import com.gymtracker.app.ui.common.PrivateCameraCapture
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.File
import java.time.Instant
import java.time.LocalDate
import javax.inject.Inject

data class HealthUiState(
    val vitals: List<DailyVitalsEntity> = emptyList(),
    val todayHrSamples: List<HcHrSample> = emptyList(),
    val dailyHrByDate: Map<LocalDate, DailyHrCacheEntry> = emptyMap(),
    val hrMax: Int = 185,
    val readiness: DailyReadinessSnapshot = DailyReadinessSnapshot(
        score0To100 = null,
        status = ReadinessStatus.UNAVAILABLE,
        latestSleepMinutes = null,
        avgSleep7dMinutes = null,
        latestRhr = null,
        baselineRhr14d = null,
        latestSpo2 = null,
        latestTempDeltaC = null,
        signals = emptyList()
    ),
    val isRhrEstimated: Boolean = false,
    val selectedVitalsMetric: VitalsMetric = VitalsMetric.SLEEP_HOURS,
    val selectedVitalsDays: Int = 30,
    val isSyncingVitals: Boolean = false,
    val watchSourcePackage: String? = null,
    val scaleSourceMode: ScaleSourceMode = ScaleSourceMode.XIAOMI_BLE,
    val hcPermState: HcPermissionState? = null,
    val labReports: List<LabReportWithMarkers> = emptyList(),
    val checkupPlan: CheckupPlan = CheckupPlan(emptyList(), 0, emptyList(), emptyList(), "", ""),
    val healthEvents: List<HealthEventEntity> = emptyList(),
    val painLogs: List<BodyPainLogEntity> = emptyList(),
    val activePain72h: List<BodyPainLogEntity> = emptyList(),
    val painMuscleIntensity: Map<Muscle, Float> = emptyMap(),
    val medicalCases: List<MedicalCaseEntity> = emptyList(),
    val doctorVisits: List<DoctorVisitEntity> = emptyList(),
    val prescriptions: List<MedicalPrescriptionEntity> = emptyList(),
    val allergies: List<AllergyRecordEntity> = emptyList(),
    val activeStack: List<SupplementWithSchedules> = emptyList(),
    val rxSafetyAlerts: Map<Long, List<MedicalSafetyAlert>> = emptyMap(),
    val emrBiometricLockEnabled: Boolean = false,
    val emrSessionUnlocked: Boolean = false,
    val isOcrScanning: Boolean = false,
    val hasGeminiApiKey: Boolean = false,
    val pendingOcrDraft: ParsedVisitDraft? = null,
    val pendingOcrAttachmentPath: String? = null,
    val pendingOcrError: String? = null,
    val pendingLabDraft: ParsedLabReportDraft? = null,
    val pendingLabAttachmentPath: String? = null,
    val pendingLabArchiveDrafts: List<ParsedLabReportDraft> = emptyList(),
    val pendingOcrRouteTab: Int? = null,
    val labImportMessage: String? = null,
    val rxAddedBannerVisible: Boolean = false,
    val isRunningDeepMedicalAi: Boolean = false,
    val deepMedicalAnalysisMarkdown: String? = null,
    val deepMedicalAnalysisModel: String? = null,
    val deepMedicalAnalysisError: String? = null,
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
    @dagger.hilt.android.qualifiers.ApplicationContext private val appContext: android.content.Context,
    private val bodyWeightDao: BodyWeightDao,
    private val workoutRepository: WorkoutRepository,
    private val prefsRepo: UserPreferencesRepository,
    private val scaleReadingsRepository: ScaleReadingsRepository,
    private val vitalsRepository: VitalsRepository,
    private val labsRepository: LabsRepository,
    private val healthJournalRepository: HealthJournalRepository,
    private val supplementRepository: SupplementRepository,
    private val medicalRecordsRepository: MedicalRecordsRepository,
    private val emrAttachmentStorage: EmrAttachmentStorage,
    private val medicalDocumentOcrEngine: MedicalDocumentOcrEngine,
    private val healthDataSource: HealthDataSource,
    private val aiCoachRepository: AiCoachRepository
) : ViewModel() {

    private val savedFlag = MutableStateFlow(false)
    private val selectedMetric = MutableStateFlow(BodyCompositionMetric.WEIGHT_KG)
    private val selectedRange = MutableStateFlow(BodyMetricRange.M3)
    private val weightOverlay = MutableStateFlow(false)
    private val selectedVitalsMetric = MutableStateFlow(VitalsMetric.SLEEP_HOURS)
    private val selectedVitalsDays = MutableStateFlow(30)
    private val syncingVitals = MutableStateFlow(false)
    private val hcPermStateFlow = MutableStateFlow<HcPermissionState?>(null)
    private var lastVitalsSyncFinishedMs: Long = 0L

    private val emrUnlockedFlow = MutableStateFlow(false)
    private var lastEmrStoppedMs: Long = 0L

    private val ocrScanning = MutableStateFlow(false)
    private val pendingOcrDraftFlow = MutableStateFlow<ParsedVisitDraft?>(null)
    private val pendingOcrPathFlow = MutableStateFlow<String?>(null)
    private val pendingOcrErrFlow = MutableStateFlow<String?>(null)
    private val pendingLabDraftFlow = MutableStateFlow<ParsedLabReportDraft?>(null)
    private val pendingLabPathFlow = MutableStateFlow<String?>(null)
    private val pendingLabArchiveFlow = MutableStateFlow<List<ParsedLabReportDraft>>(emptyList())
    private val pendingOcrRouteTabFlow = MutableStateFlow<Int?>(null)
    private val labImportMsgFlow = MutableStateFlow<String?>(null)
    private val rxAddedFlag = MutableStateFlow(false)
    private val deepMedicalAiFlow = MutableStateFlow(DeepMedicalAiBundle())

    private val labOcrFlow = combine(
        pendingLabDraftFlow,
        pendingLabPathFlow,
        pendingLabArchiveFlow,
        pendingOcrRouteTabFlow,
        labImportMsgFlow
    ) { labDraft, labPath, archiveDrafts, routeTab, importMsg ->
        LabOcrBundle(labDraft, labPath, archiveDrafts, routeTab, importMsg)
    }

    private val ocrStateFlow = combine(
        ocrScanning,
        pendingOcrDraftFlow,
        pendingOcrPathFlow,
        pendingOcrErrFlow,
        combine(rxAddedFlag, labOcrFlow, emrUnlockedFlow, deepMedicalAiFlow) { added, labOcr, unlocked, deepAi ->
            OcrExtraQuad(added, labOcr, unlocked, deepAi)
        }
    ) { scanning, draft, path, err, quad ->
        OcrUiBundle(scanning, draft, path, err, quad.added, quad.labOcr, quad.unlocked, quad.deepAi)
    }

    private val vitalsLiveHrFlow = combine(
        vitalsRepository.todayHrSamples,
        vitalsRepository.dailyHrByDate,
        vitalsRepository.todayHcWorkoutWindows
    ) { samples, dailyMap, hcWindows ->
        Triple(samples, dailyMap, hcWindows)
    }

    private val vitalsBaseCtrlFlow = combine(
        selectedVitalsMetric,
        selectedVitalsDays,
        syncingVitals,
        hcPermStateFlow,
        vitalsRepository.estimatedRhrDates
    ) { vm, vd, sv, hc, estDates ->
        VitalsUiBundle(vm, vd, sv, hc, estDates)
    }

    private val uiControlsFlow = combine(
        savedFlag,
        selectedMetric,
        selectedRange,
        weightOverlay,
        combine(vitalsBaseCtrlFlow, vitalsLiveHrFlow) { vc, live -> vc to live }
    ) { saved, metric, range, overlay, (vitalsCtrl, liveHrTriple) ->
        ControlsBundle(saved, metric, range, overlay, vitalsCtrl, liveHrTriple)
    }

    private val emrFlow = combine(
        medicalRecordsRepository.observeCases(),
        medicalRecordsRepository.observeVisits(),
        medicalRecordsRepository.observePrescriptions(),
        medicalRecordsRepository.observeAllergies()
    ) { cases, visits, rxs, allergies ->
        EmrBundle(cases, visits, rxs, allergies)
    }

    private val healthPlusFlow = combine(
        vitalsRepository.observeVitals(90),
        labsRepository.observeReportsWithMarkers(),
        healthJournalRepository.observeEvents(),
        healthJournalRepository.observeAllPainLogs(),
        combine(supplementRepository.observeVisibleStack(), emrFlow, ocrStateFlow) { stack, emr, ocr ->
            Triple(stack, emr, ocr)
        }
    ) { vitals, labs, events, pain, (stack, emr, ocr) ->
        HealthPlusBundle(vitals, labs, events, pain, stack, emr, ocr)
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
        val zone = java.time.ZoneId.systemDefault()
        val (todayHrList, dailyHrMap, hcWorkoutWindows) = ctrl.liveHrTriple
        val readiness = ReadinessEngine.computeUnifiedReadiness(
            vitalsAsc = hp.vitals,
            healthEvents = hp.events,
            completedWorkouts = completedWorkouts,
            todayHrSamples = todayHrList.map { LiveDaytimeHrSample(it.time, it.bpm) },
            dailyHrAvgByDate = dailyHrMap.mapValues { it.value.avgBpm },
            hcWorkoutWindowsToday = hcWorkoutWindows,
            today = today,
            zoneId = zone
        )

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
            today = today,
            followUpVisits = hp.emr.visits,
            cases = hp.emr.cases,
            isMale = prefs.isMale
        )

        val rxAlerts = hp.emr.prescriptions.associate { rx ->
            rx.id to MedicalSafetyEngine.evaluatePrescription(rx, hp.emr.allergies, hp.stack)
        }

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
            todayHrSamples = todayHrList,
            dailyHrByDate = dailyHrMap,
            hrMax = prefs.hrMax,
            readiness = readiness,
            isRhrEstimated = hp.vitals.any { it.restingHr != null && it.date in ctrl.vitals.estRhrDates },
            selectedVitalsMetric = ctrl.vitals.vitalsMetric,
            selectedVitalsDays = ctrl.vitals.vitalsDays,
            isSyncingVitals = ctrl.vitals.syncingVitals,
            watchSourcePackage = prefs.watchSourcePackage,
            scaleSourceMode = prefs.scaleSourceMode,
            hcPermState = ctrl.vitals.hcPermState,
            labReports = hp.labs,
            checkupPlan = checkupPlan,
            healthEvents = hp.events,
            painLogs = hp.pain,
            activePain72h = activePain72h,
            painMuscleIntensity = painIntensity,
            medicalCases = hp.emr.cases,
            doctorVisits = hp.emr.visits,
            prescriptions = hp.emr.prescriptions,
            allergies = hp.emr.allergies,
            activeStack = hp.stack,
            rxSafetyAlerts = rxAlerts,
            emrBiometricLockEnabled = prefs.emrBiometricLockEnabled,
            emrSessionUnlocked = hp.ocr.emrUnlocked,
            isOcrScanning = hp.ocr.scanning,
            hasGeminiApiKey = !prefs.geminiApiKey.isNullOrBlank(),
            pendingOcrDraft = hp.ocr.draft,
            pendingOcrAttachmentPath = hp.ocr.attachmentPath,
            pendingOcrError = hp.ocr.error,
            pendingLabDraft = hp.ocr.labOcr.draft,
            pendingLabAttachmentPath = hp.ocr.labOcr.attachmentPath,
            pendingLabArchiveDrafts = hp.ocr.labOcr.archiveDrafts,
            pendingOcrRouteTab = hp.ocr.labOcr.routeTab,
            labImportMessage = hp.ocr.labOcr.importMsg,
            rxAddedBannerVisible = hp.ocr.rxAdded,
            isRunningDeepMedicalAi = hp.ocr.deepMedicalAi.isRunning,
            deepMedicalAnalysisMarkdown = hp.ocr.deepMedicalAi.markdown,
            deepMedicalAnalysisModel = hp.ocr.deepMedicalAi.modelUsed,
            deepMedicalAnalysisError = hp.ocr.deepMedicalAi.error,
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
    }.flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), HealthUiState())

    init {
        syncVitalsFromWatch()
    }

    fun syncVitalsFromWatch() {
        if (syncingVitals.value) return
        viewModelScope.launch {
            syncingVitals.value = true
            runCatching {
                val p = healthDataSource.getPermissionState()
                hcPermStateFlow.value = p
                if (p.coreReadGranted) {
                    vitalsRepository.syncFromHealthConnect(60)
                }
                if (p.scaleReadGranted && prefsRepo.getOnce().scaleSourceMode == ScaleSourceMode.HEALTH_CONNECT) {
                    scaleReadingsRepository.importFromHealthConnect(90)
                }
            }
            lastVitalsSyncFinishedMs = System.currentTimeMillis()
            syncingVitals.value = false
        }
    }

    fun refreshHcPermissionsAndSync() {
        syncVitalsFromWatch()
    }

    fun syncScaleFromHealthConnect() {
        if (syncingVitals.value) return
        viewModelScope.launch {
            syncingVitals.value = true
            runCatching {
                val p = healthDataSource.getPermissionState()
                hcPermStateFlow.value = p
                if (p.scaleReadGranted) {
                    scaleReadingsRepository.importFromHealthConnect(90)
                }
            }
            syncingVitals.value = false
        }
    }

    fun permissionsToRequest(): Set<String> {
        val st = hcPermStateFlow.value
        val scaleWrite = if (uiState.value.scaleSourceMode == ScaleSourceMode.XIAOMI_BLE) {
            healthDataSource.scaleWritePermissions()
        } else {
            emptySet()
        }
        val core = healthDataSource.requiredCorePermissions() + scaleWrite
        return if (st != null) core + healthDataSource.optionalHistoryAndBgPermissions(st) else core
    }

    fun syncVitalsOnResume() {
        if (syncingVitals.value || System.currentTimeMillis() - lastVitalsSyncFinishedMs < AUTO_RESUME_SYNC_DEBOUNCE_MS) return
        syncVitalsFromWatch()
    }

    fun unlockEmrSession() {
        emrUnlockedFlow.value = true
    }

    fun onHealthStopped() {
        lastEmrStoppedMs = System.currentTimeMillis()
    }

    fun onHealthResumed() {
        if (lastEmrStoppedMs > 0L && System.currentTimeMillis() - lastEmrStoppedMs > 30_000L) {
            emrUnlockedFlow.value = false
        }
        syncVitalsOnResume()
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

    fun deleteBodyWeight(entry: BodyWeightEntity) {
        viewModelScope.launch {
            scaleReadingsRepository.deleteWeighIn(entry)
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
                    updatedAt = Instant.now(),
                    deletedAt = null,
                    syncState = com.gymtracker.app.data.db.SyncState.PENDING_UPLOAD
                )
            )
            com.gymtracker.app.widget.WidgetRefresher.refreshAll(appContext)
            com.gymtracker.app.work.CloudSyncWorker.enqueueDebouncedIncremental(appContext)
            savedFlag.value = true
        }
    }

    fun clearSavedBanner() {
        savedFlag.value = false
    }

    fun clearRxAddedBanner() {
        rxAddedFlag.value = false
    }

    fun saveMedicalCase(entity: MedicalCaseEntity) {
        viewModelScope.launch { medicalRecordsRepository.saveCase(entity) }
    }

    fun updateMedicalCaseStatus(caseId: Long, status: MedicalCaseStatus) {
        viewModelScope.launch { medicalRecordsRepository.updateCaseStatus(caseId, status) }
    }

    fun deleteMedicalCase(caseId: Long) {
        viewModelScope.launch { medicalRecordsRepository.deleteCase(caseId) }
    }

    fun saveVisitWithPrescriptions(
        visit: DoctorVisitEntity,
        prescriptions: List<MedicalPrescriptionEntity>,
        createCaseTitleIfMissing: String? = null
    ) {
        viewModelScope.launch {
            medicalRecordsRepository.saveVisitWithPrescriptions(visit, prescriptions, createCaseTitleIfMissing)
        }
    }

    fun deleteVisit(visitId: Long) {
        viewModelScope.launch { medicalRecordsRepository.deleteVisit(visitId) }
    }

    fun deletePrescription(rxId: Long) {
        viewModelScope.launch { medicalRecordsRepository.deletePrescription(rxId) }
    }

    fun saveAllergy(entity: AllergyRecordEntity) {
        viewModelScope.launch { medicalRecordsRepository.saveAllergy(entity) }
    }

    fun deleteAllergy(id: Long) {
        viewModelScope.launch { medicalRecordsRepository.deleteAllergy(id) }
    }

    fun importPrescriptionToStack(rxId: Long) {
        viewModelScope.launch {
            val id = medicalRecordsRepository.importPrescriptionToStack(rxId)
            if (id != null) rxAddedFlag.value = true
        }
    }

    fun scanPickedUri(uri: Uri, tempCaptureFile: File? = null) {
        viewModelScope.launch {
            ocrScanning.value = true
            pendingOcrErrFlow.value = null
            val path = try {
                emrAttachmentStorage.importUriToVault(uri)
            } finally {
                PrivateCameraCapture.cleanupTempCapture(tempCaptureFile)
            }
            if (path == null) {
                ocrScanning.value = false
                pendingOcrErrFlow.value = "Не вдалося імпортувати файл"
                return@launch
            }
            runOcrOnVaultFile(path)
        }
    }

    fun scanVaultFile(path: String) {
        viewModelScope.launch {
            ocrScanning.value = true
            pendingOcrErrFlow.value = null
            runOcrAutoClassifiedOnVaultFile(path)
        }
    }

    fun scanLabUri(uri: Uri, tempCaptureFile: File? = null) {
        viewModelScope.launch {
            ocrScanning.value = true
            pendingOcrErrFlow.value = null
            val path = try {
                emrAttachmentStorage.importUriToVault(uri)
            } finally {
                PrivateCameraCapture.cleanupTempCapture(tempCaptureFile)
            }
            if (path == null) {
                ocrScanning.value = false
                pendingOcrErrFlow.value = "Не вдалося імпортувати файл"
                return@launch
            }
            val result = medicalDocumentOcrEngine.extractText(path)
            var extractedText = result.text
            var errMsg = if (extractedText.isBlank()) result.errorMessage ?: "Empty OCR result" else null
            if (path.endsWith(".md", ignoreCase = true) || path.endsWith(".txt", ignoreCase = true)) {
                val multi = LabDocumentTextParser.parseMultiReportMarkdown(extractedText)
                if (multi.size >= 2) {
                    pendingOcrErrFlow.value = errMsg
                    pendingLabArchiveFlow.value = multi
                    ocrScanning.value = false
                    return@launch
                }
            }
            var draft = LabDocumentTextParser.parseSingleReport(extractedText)
            if ((extractedText.isBlank() || draft.markers.isEmpty()) &&
                !prefsRepo.getOnce().geminiApiKey.isNullOrBlank() &&
                !path.endsWith(".md", ignoreCase = true) && !path.endsWith(".txt", ignoreCase = true)
            ) {
                aiCoachRepository.extractTextWithGeminiVision(path).onSuccess { visionText ->
                    if (visionText.isNotBlank()) {
                        extractedText = visionText
                        errMsg = null
                        draft = LabDocumentTextParser.parseSingleReport(visionText)
                    }
                }
            }
            pendingOcrErrFlow.value = errMsg
            pendingLabPathFlow.value = path
            pendingLabDraftFlow.value = draft
            ocrScanning.value = false
        }
    }

    fun enhanceLabDraftWithGeminiVision(pathOverride: String? = null) {
        val path = pathOverride?.takeIf { it.isNotBlank() } ?: pendingLabPathFlow.value ?: return
        viewModelScope.launch {
            ocrScanning.value = true
            pendingOcrErrFlow.value = null
            aiCoachRepository.extractTextWithGeminiVision(path, useFlagship = true)
                .onSuccess { visionText ->
                    pendingLabPathFlow.value = path
                    pendingLabDraftFlow.value = LabDocumentTextParser.parseSingleReport(visionText)
                }
                .onFailure { err ->
                    pendingOcrErrFlow.value = err.message ?: "Gemini Vision failed"
                }
            ocrScanning.value = false
        }
    }

    fun enhanceVisitDraftWithGeminiVision(pathOverride: String? = null) {
        val path = pathOverride?.takeIf { it.isNotBlank() } ?: pendingOcrPathFlow.value ?: return
        viewModelScope.launch {
            ocrScanning.value = true
            pendingOcrErrFlow.value = null
            aiCoachRepository.extractTextWithGeminiVision(path, useFlagship = true)
                .onSuccess { visionText ->
                    pendingOcrPathFlow.value = path
                    pendingOcrDraftFlow.value = PrescriptionTextParser.parse(visionText)
                }
                .onFailure { err ->
                    pendingOcrErrFlow.value = err.message ?: "Gemini Vision failed"
                }
            ocrScanning.value = false
        }
    }

    fun importLabMarkdownArchiveUri(uri: Uri) {
        viewModelScope.launch {
            ocrScanning.value = true
            val text = emrAttachmentStorage.readTextFromUri(uri)
            if (text.isNullOrBlank()) {
                ocrScanning.value = false
                labImportMsgFlow.value = "Файл порожній або недоступний"
                return@launch
            }
            val multi = LabDocumentTextParser.parseMultiReportMarkdown(text)
            when {
                multi.size >= 2 -> pendingLabArchiveFlow.value = multi
                multi.size == 1 -> pendingLabDraftFlow.value = multi.first()
                else -> {
                    val single = LabDocumentTextParser.parseSingleReport(text)
                    if (single.markers.isNotEmpty()) {
                        pendingLabDraftFlow.value = single
                    } else {
                        labImportMsgFlow.value = "У файлі не знайдено числових показників"
                    }
                }
            }
            ocrScanning.value = false
        }
    }

    fun confirmImportLabArchive(drafts: List<ParsedLabReportDraft>, isUk: Boolean) {
        viewModelScope.launch {
            val existing = uiState.value.labReports
            var savedCount = 0
            for (draft in drafts) {
                if (draft.markers.isEmpty()) continue
                val duplicate = existing.any { rwm ->
                    rwm.report.reportDate == draft.reportDate &&
                        (rwm.report.labName.orEmpty().equals(draft.labName.orEmpty(), ignoreCase = true) ||
                            draft.labName.isNullOrBlank()) &&
                        rwm.markers.map { it.markerCode }.intersect(draft.markers.map { it.markerCode }.toSet()).size >=
                        (draft.markers.size / 2).coerceAtLeast(1)
                }
                if (duplicate) continue
                val isMale = uiState.value.isMale
                val markers = draft.markers.mapNotNull { m ->
                    val spec = LabReferenceCatalog.findByCode(m.markerCode, isMale) ?: return@mapNotNull null
                    LabMarkerEntity(
                        labReportId = 0L,
                        markerCode = spec.code,
                        markerName = if (isUk) spec.nameUk else spec.nameEn,
                        value = m.value,
                        unit = spec.unit,
                        labRefMin = spec.labRefMin,
                        labRefMax = spec.labRefMax,
                        athleteOptMin = spec.athleteOptMin,
                        athleteOptMax = spec.athleteOptMax
                    )
                }
                if (markers.isNotEmpty()) {
                    labsRepository.saveReportWithMarkers(
                        LabReportEntity(
                            reportDate = draft.reportDate,
                            labName = draft.labName,
                            notes = draft.notes
                        ),
                        markers
                    )
                    savedCount++
                }
            }
            pendingLabArchiveFlow.value = emptyList()
            labImportMsgFlow.value = if (isUk) {
                "Імпортовано аналізів: $savedCount"
            } else {
                "Imported $savedCount lab reports"
            }
        }
    }

    fun dismissLabDraft() {
        val orphanPath = pendingLabPathFlow.value
        pendingLabDraftFlow.value = null
        pendingLabPathFlow.value = null
        pendingOcrErrFlow.value = null
        if (!orphanPath.isNullOrBlank()) {
            viewModelScope.launch(Dispatchers.IO) {
                emrAttachmentStorage.deleteAttachment(orphanPath)
            }
        }
    }

    /** Clears pending lab OCR state after successful save WITHOUT deleting the saved attachment file. */
    fun clearLabDraftAfterSave() {
        pendingLabDraftFlow.value = null
        pendingLabPathFlow.value = null
        pendingOcrErrFlow.value = null
    }

    fun dismissLabArchiveDrafts() {
        pendingLabArchiveFlow.value = emptyList()
    }

    fun clearLabImportMessage() {
        labImportMsgFlow.value = null
    }

    fun consumePendingOcrRouteTab() {
        pendingOcrRouteTabFlow.value = null
    }

    fun switchPendingLabDraftToVisit() {
        val current = pendingLabDraftFlow.value ?: return
        val path = pendingLabPathFlow.value
        pendingLabDraftFlow.value = null
        pendingLabPathFlow.value = null
        pendingOcrPathFlow.value = path
        pendingOcrDraftFlow.value = PrescriptionTextParser.parse(current.rawText)
        pendingOcrRouteTabFlow.value = 2
    }

    fun switchPendingVisitDraftToLab() {
        val current = pendingOcrDraftFlow.value ?: return
        val path = pendingOcrPathFlow.value
        pendingOcrDraftFlow.value = null
        pendingOcrPathFlow.value = null
        pendingLabPathFlow.value = path
        pendingLabDraftFlow.value = LabDocumentTextParser.parseSingleReport(current.rawText)
        pendingOcrRouteTabFlow.value = 1
    }

    private suspend fun runOcrOnVaultFile(path: String) {
        val result = medicalDocumentOcrEngine.extractText(path)
        var text = result.text
        var draft = PrescriptionTextParser.parse(text)
        var errMsg = if (text.isBlank()) result.errorMessage ?: "Empty OCR result" else null
        if ((text.isBlank() || draft.prescriptions.isEmpty()) && !prefsRepo.getOnce().geminiApiKey.isNullOrBlank()) {
            aiCoachRepository.extractTextWithGeminiVision(path).onSuccess { visionText ->
                if (visionText.isNotBlank()) {
                    text = visionText
                    draft = PrescriptionTextParser.parse(visionText)
                    errMsg = null
                }
            }
        }
        pendingOcrPathFlow.value = path
        pendingOcrDraftFlow.value = draft
        pendingOcrErrFlow.value = errMsg
        ocrScanning.value = false
    }

    private suspend fun runOcrAutoClassifiedOnVaultFile(path: String) {
        val result = medicalDocumentOcrEngine.extractText(path)
        var text = result.text
        var errMsg = if (text.isBlank()) result.errorMessage ?: "Empty OCR result" else null
        if (text.isBlank() && !prefsRepo.getOnce().geminiApiKey.isNullOrBlank()) {
            aiCoachRepository.extractTextWithGeminiVision(path).onSuccess { visionText ->
                if (visionText.isNotBlank()) {
                    text = visionText
                    errMsg = null
                }
            }
        }
        pendingOcrErrFlow.value = errMsg
        when (LabDocumentTextParser.classifyDocument(text)) {
            MedicalDocumentType.BLOOD_LAB -> {
                pendingOcrDraftFlow.value = null
                pendingOcrPathFlow.value = null
                pendingLabPathFlow.value = path
                pendingLabDraftFlow.value = LabDocumentTextParser.parseSingleReport(text)
                pendingOcrRouteTabFlow.value = 1
            }
            else -> {
                pendingLabDraftFlow.value = null
                pendingLabPathFlow.value = null
                pendingOcrPathFlow.value = path
                pendingOcrDraftFlow.value = PrescriptionTextParser.parse(text)
                pendingOcrRouteTabFlow.value = 2
            }
        }
        ocrScanning.value = false
    }

    fun dismissOcrDraft() {
        val orphanPath = pendingOcrPathFlow.value
        pendingOcrDraftFlow.value = null
        pendingOcrPathFlow.value = null
        pendingOcrErrFlow.value = null
        if (!orphanPath.isNullOrBlank()) {
            viewModelScope.launch(Dispatchers.IO) {
                emrAttachmentStorage.deleteAttachment(orphanPath)
            }
        }
    }

    /** Clears pending visit OCR state after successful save WITHOUT deleting the saved attachment file. */
    fun clearOcrDraftAfterSave() {
        pendingOcrDraftFlow.value = null
        pendingOcrPathFlow.value = null
        pendingOcrErrFlow.value = null
    }

    fun importAttachmentForVisit(uri: Uri, tempCaptureFile: File? = null, onImported: (String) -> Unit) {
        viewModelScope.launch {
            val path = try {
                emrAttachmentStorage.importUriToVault(uri)
            } finally {
                PrivateCameraCapture.cleanupTempCapture(tempCaptureFile)
            }
            if (path != null) onImported(path)
        }
    }

    fun openAttachment(path: String): Boolean = emrAttachmentStorage.openAttachment(path)

    fun buildDoctorBrief(isUk: Boolean): String {
        val s = uiState.value
        val weightKg = s.latestStats?.kg ?: s.latestScaleReading?.weightKg ?: 105.0
        val fat = s.latestScaleReading?.fatPercent ?: s.latestStats?.fatPercent
        val lbm = s.latestScaleReading?.leanBodyMassKg
        return DoctorBriefGenerator.generate(
            isUk = isUk,
            weightKg = weightKg,
            heightCm = s.heightCm,
            birthYear = s.birthYear,
            fatPercent = fat,
            leanBodyMassKg = lbm,
            readiness = s.readiness,
            allergies = s.allergies,
            activeCases = s.medicalCases,
            prescriptions = s.prescriptions,
            stack = s.activeStack,
            latestLabs = s.labReports,
            isMale = s.isMale
        )
    }

    fun evaluateDraftAlerts(medName: String, ingredient: String?): List<MedicalSafetyAlert> {
        val s = uiState.value
        return MedicalSafetyEngine.evaluatePrescription(
            medicationName = medName,
            activeIngredient = ingredient,
            allergies = s.allergies,
            stack = s.activeStack
        )
    }

    private data class VitalsUiBundle(
        val vitalsMetric: VitalsMetric,
        val vitalsDays: Int,
        val syncingVitals: Boolean,
        val hcPermState: HcPermissionState?,
        val estRhrDates: Set<LocalDate>
    )

    private data class ControlsBundle(
        val saved: Boolean,
        val metric: BodyCompositionMetric,
        val range: BodyMetricRange,
        val overlay: Boolean,
        val vitals: VitalsUiBundle,
        val liveHrTriple: Triple<List<HcHrSample>, Map<LocalDate, DailyHrCacheEntry>, List<Pair<Instant, Instant>>>
    )

    private data class EmrBundle(
        val cases: List<MedicalCaseEntity>,
        val visits: List<DoctorVisitEntity>,
        val prescriptions: List<MedicalPrescriptionEntity>,
        val allergies: List<AllergyRecordEntity>
    )

    private data class LabOcrBundle(
        val draft: ParsedLabReportDraft?,
        val attachmentPath: String?,
        val archiveDrafts: List<ParsedLabReportDraft>,
        val routeTab: Int?,
        val importMsg: String?
    )

    fun runDeepMedicalAnalysis(isUk: Boolean) {
        if (deepMedicalAiFlow.value.isRunning) return
        viewModelScope.launch {
            deepMedicalAiFlow.value = DeepMedicalAiBundle(isRunning = true)
            aiCoachRepository.generateDeepMedicalAnalysis(isUk)
                .onSuccess { res ->
                    deepMedicalAiFlow.value = DeepMedicalAiBundle(
                        isRunning = false,
                        markdown = res.markdown,
                        modelUsed = res.modelUsed
                    )
                }
                .onFailure { err ->
                    deepMedicalAiFlow.value = DeepMedicalAiBundle(
                        isRunning = false,
                        error = err.message ?: "Medical AI error"
                    )
                }
        }
    }

    fun dismissDeepMedicalAnalysis() {
        deepMedicalAiFlow.value = DeepMedicalAiBundle()
    }

    private data class DeepMedicalAiBundle(
        val isRunning: Boolean = false,
        val markdown: String? = null,
        val modelUsed: String? = null,
        val error: String? = null
    )

    private data class OcrExtraQuad(
        val added: Boolean,
        val labOcr: LabOcrBundle,
        val unlocked: Boolean,
        val deepAi: DeepMedicalAiBundle
    )

    private data class OcrUiBundle(
        val scanning: Boolean,
        val draft: ParsedVisitDraft?,
        val attachmentPath: String?,
        val error: String?,
        val rxAdded: Boolean,
        val labOcr: LabOcrBundle,
        val emrUnlocked: Boolean,
        val deepMedicalAi: DeepMedicalAiBundle
    )

    private data class HealthPlusBundle(
        val vitals: List<DailyVitalsEntity>,
        val labs: List<LabReportWithMarkers>,
        val events: List<HealthEventEntity>,
        val pain: List<BodyPainLogEntity>,
        val stack: List<com.gymtracker.app.data.db.SupplementWithSchedules>,
        val emr: EmrBundle,
        val ocr: OcrUiBundle
    )

    companion object {
        const val AUTO_RESUME_SYNC_DEBOUNCE_MS = 5L * 60L * 1000L
    }
}
