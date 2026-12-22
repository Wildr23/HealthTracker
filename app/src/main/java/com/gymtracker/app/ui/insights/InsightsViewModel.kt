package com.gymtracker.app.ui.insights

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gymtracker.app.data.db.AllergyRecordEntity
import com.gymtracker.app.data.db.BodyWeightDao
import com.gymtracker.app.data.db.DailyVitalsDao
import com.gymtracker.app.data.db.DailyVitalsEntity
import com.gymtracker.app.data.db.ExerciseDao
import com.gymtracker.app.data.db.ExerciseEntity
import com.gymtracker.app.data.db.ExerciseType
import com.gymtracker.app.data.db.FoodLogEntity
import com.gymtracker.app.data.db.HealthEventEntity
import com.gymtracker.app.data.db.LabReportWithMarkers
import com.gymtracker.app.data.db.MedicalCaseEntity
import com.gymtracker.app.data.db.MedicalPrescriptionEntity
import com.gymtracker.app.data.db.PeriodicReportEntity
import com.gymtracker.app.data.db.ReportPeriodType
import com.gymtracker.app.data.db.SetType
import com.gymtracker.app.data.prefs.ExerciseGoalConfig
import com.gymtracker.app.data.prefs.TrainingCycleConfig
import com.gymtracker.app.data.prefs.UserPreferences
import com.gymtracker.app.data.prefs.UserPreferencesRepository
import com.gymtracker.app.data.repo.AiCoachRepository
import com.gymtracker.app.data.repo.HealthJournalRepository
import com.gymtracker.app.data.repo.LabsRepository
import com.gymtracker.app.data.repo.MedicalRecordsRepository
import com.gymtracker.app.data.repo.NutritionRepository
import com.gymtracker.app.data.repo.SupplementRepository
import com.gymtracker.app.data.repo.WorkoutRepository
import com.gymtracker.app.data.scale.ScaleReadingsRepository
import com.gymtracker.app.domain.EffectiveLoadCalculator
import com.gymtracker.app.domain.DayClockFlow
import com.gymtracker.app.domain.StackDayClock
import com.gymtracker.app.domain.ExerciseGoalEngine
import com.gymtracker.app.domain.MesocycleState
import com.gymtracker.app.domain.OneRmEngine
import com.gymtracker.app.domain.TrainingInsightsEngine
import com.gymtracker.app.domain.TrainingInsightsSnapshot
import com.gymtracker.app.domain.holistic.HolisticHealthSnapshot
import com.gymtracker.app.domain.holistic.HolisticHealthSnapshotBuilder
import com.gymtracker.app.domain.holistic.StackOptimizationItem
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject

data class InsightsUiState(
    val selectedPeriodDays: Int = 7,
    val snapshot: TrainingInsightsSnapshot? = null,
    val holisticSnapshot: HolisticHealthSnapshot? = null,
    val stackOptimizations: List<StackOptimizationItem> = emptyList(),
    val reports: List<PeriodicReportEntity> = emptyList(),
    val cycleConfig: TrainingCycleConfig = TrainingCycleConfig(),
    val mesocycle: MesocycleState? = null,
    val allExercises: List<ExerciseEntity> = emptyList(),
    val goalConfigsBySlug: Map<String, ExerciseGoalConfig> = emptyMap(),
    val bestE1rmByExerciseId: Map<Long, Double> = emptyMap(),
    val maxWeightByExerciseId: Map<Long, Double> = emptyMap(),
    val hasGeminiKey: Boolean = false,
    val geminiModel: String = UserPreferences.DEFAULT_GEMINI_MODEL,
    val isGeneratingReport: Boolean = false,
    val statusMessage: String? = null
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class InsightsViewModel @Inject constructor(
    workoutRepository: WorkoutRepository,
    exerciseDao: ExerciseDao,
    dailyVitalsDao: DailyVitalsDao,
    scaleReadingsRepository: ScaleReadingsRepository,
    bodyWeightDao: BodyWeightDao,
    supplementRepository: SupplementRepository,
    healthJournalRepository: HealthJournalRepository,
    labsRepository: LabsRepository,
    medicalRecordsRepository: MedicalRecordsRepository,
    nutritionRepository: NutritionRepository,
    private val aiCoachRepository: AiCoachRepository,
    private val prefsRepo: UserPreferencesRepository,
    private val vitalsRepository: com.gymtracker.app.data.repo.VitalsRepository,
    private val reportPdfExporter: com.gymtracker.app.data.export.ReportPdfExporter,
    dayClockFlow: DayClockFlow
) : ViewModel() {

    private val periodDaysFlow = MutableStateFlow(7)
    private val generatingReportFlow = MutableStateFlow(false)
    private val statusMsgFlow = MutableStateFlow<String?>(null)

    private val medicalBundleFlow = dayClockFlow.logicalToday.flatMapLatest { logicalToday ->
        combine(
            labsRepository.observeReportsWithMarkers(),
            healthJournalRepository.observeEvents(),
            medicalRecordsRepository.observePrescriptions(),
            medicalRecordsRepository.observeCases(),
            combine(
                medicalRecordsRepository.observeAllergies(),
                exerciseDao.observeAll(),
                nutritionRepository.observeFoodLogsRange(logicalToday.minusDays(90), logicalToday)
            ) { allergies, exercises, foodLogs -> Triple(allergies, exercises, foodLogs) }
        ) { labs, events, rxs, cases, (allergies, exercises, foodLogs) ->
            MedicalCatalogBundle(labs, events, rxs, cases, allergies, exercises, foodLogs)
        }
    }

    private val healthDataFlow = dayClockFlow.logicalToday.flatMapLatest { logicalToday ->
        val (suppSince, _) = StackDayClock.windowForLogicalDate(logicalToday.minusDays(90))
        combine(
            dailyVitalsDao.observeSince(logicalToday.minusDays(90)),
            scaleReadingsRepository.readingsByDate,
            bodyWeightDao.observeAll(),
            supplementRepository.observeLogsSince(suppSince),
            combine(
                supplementRepository.observeAllActiveStack(),
                healthJournalRepository.observeActivePainLogs(72),
                medicalBundleFlow
            ) { stack, pain, med -> Triple(stack, pain, med) }
        ) { vitals, scaleMap, bodyWeights, suppLogs, (stack, pain, med) ->
            HealthBundle(vitals, scaleMap, bodyWeights, suppLogs, stack, pain, med)
        }
    }

    private val domainStateFlow = combine(
        workoutRepository.observeCompletedWorkouts(),
        aiCoachRepository.observeReports(),
        prefsRepo.preferences,
        healthDataFlow,
        periodDaysFlow
    ) { completed, reports, prefs, hd, periodDays ->
        val zone = ZoneId.systemDefault()
        val now = Instant.now()

        val bwKg = com.gymtracker.app.domain.CanonicalBodyWeightResolver.resolveLatestKg(
            bodyWeights = hd.bodyWeights,
            scaleReadingsByDate = hd.scaleMap,
            fallbackKg = prefs.defaultBodyWeightKg
        )
        val todayDate = LocalDate.now(zone)
        val appWorkoutWindowsToday = completed
            .filter {
                !it.workout.excludedFromStats &&
                    !it.workout.isInProgress &&
                    it.workout.deletedAt == null &&
                    it.workout.startedAt.atZone(zone).toLocalDate() == todayDate
            }
            .map { it.workout.startedAt to (it.workout.endedAt ?: it.workout.startedAt.plusSeconds(45 * 60L)) }
        val todayHrSamples = vitalsRepository.todayHrSamples.value.map {
            com.gymtracker.app.domain.LiveDaytimeHrSample(it.time, it.bpm)
        }
        val dailyHrMap = vitalsRepository.dailyHrByDate.value.mapValues { it.value.avgBpm }
        val liveHr = if (todayHrSamples.isNotEmpty() || dailyHrMap.isNotEmpty()) {
            com.gymtracker.app.domain.LiveDaytimeHrContext(
                todaySamples = todayHrSamples,
                historicalDailyAvgBpms = dailyHrMap.filterKeys { it != todayDate }.values.toList(),
                workoutWindowsToday = vitalsRepository.todayHcWorkoutWindows.value + appWorkoutWindowsToday,
                now = now
            )
        } else null

        val holistic = HolisticHealthSnapshotBuilder.build(
            completedWorkouts = completed,
            vitals = hd.vitals,
            scaleReadings = hd.scaleMap,
            bodyWeights = hd.bodyWeights,
            supplementStack = hd.stack,
            supplementLogs = hd.suppLogs,
            labReports = hd.med.labs,
            healthEvents = hd.med.events,
            painLogs = hd.pain,
            prescriptions = hd.med.rxs,
            medicalCases = hd.med.cases,
            allergies = hd.med.allergies,
            allExercises = hd.med.exercises,
            exerciseGoalsKg = prefs.exerciseGoalsKg,
            trainingCycleConfig = prefs.trainingCycleConfig,
            preferredFormula = prefs.preferredFormula,
            defaultBodyWeightKg = bwKg,
            bedtimeMinutesOfDay = prefs.bedtimeMinutesOfDay,
            caffeineHalfLifeHours = prefs.caffeineHalfLifeHours,
            caffeineSleepThresholdMg = prefs.caffeineSleepThresholdMg,
            foodLogs = hd.med.foodLogs,
            nutritionGoalMode = prefs.nutritionGoalMode,
            targetKcal = prefs.targetKcal,
            targetProteinG = prefs.targetProteinG,
            targetWeeklyWeightDeltaKg = prefs.targetWeeklyWeightDeltaKg,
            isMale = prefs.isMale,
            periodDays = periodDays,
            now = now,
            zoneId = zone,
            liveHr = liveHr
        )

        val snapshot = TrainingInsightsEngine.analyzeFromHolistic(
            holistic = holistic,
            completedWorkouts = completed,
            vitals = hd.vitals,
            scaleReadings = hd.scaleMap,
            bodyWeights = hd.bodyWeights,
            supplementLogs = hd.suppLogs,
            supplementStack = hd.stack,
            activePainLogs = hd.pain,
            now = now,
            zoneId = zone
        )

        val bestE1rmByExId = mutableMapOf<Long, Double>()
        val maxWeightByExId = mutableMapOf<Long, Double>()
        for (wf in completed.filter { !it.workout.excludedFromStats && it.workout.deletedAt == null }) {
            val wDate = wf.workout.startedAt.atZone(zone).toLocalDate()
            val sessionBw = EffectiveLoadCalculator.resolveBodyWeightForDate(wDate, hd.bodyWeights, bwKg)
            for (we in wf.exercises) {
                if (we.exercise.type == ExerciseType.CARDIO) continue
                val workSets = we.sets.filter {
                    com.gymtracker.app.domain.WorkoutSetFilter.isCompletedForStats(wf.workout, it) &&
                        it.setType != SetType.WARMUP &&
                        (it.reps ?: 0) in 1..OneRmEngine.MAX_REPS
                }
                if (workSets.isEmpty()) continue
                val best = workSets.mapNotNull {
                    val effW = EffectiveLoadCalculator.effectiveWeightKg(we.exercise.type, it.weightKg, sessionBw)
                    if (effW <= 0.0) null else OneRmEngine.calculate(effW, it.reps!!, prefs.preferredFormula, it.rpe)?.e1rmKg
                }.maxOrNull()
                val maxW = workSets.maxOfOrNull {
                    EffectiveLoadCalculator.effectiveWeightKg(we.exercise.type, it.weightKg, sessionBw)
                }
                if (best != null && best > (bestE1rmByExId[we.exercise.id] ?: 0.0)) bestE1rmByExId[we.exercise.id] = best
                if (maxW != null && maxW > (maxWeightByExId[we.exercise.id] ?: 0.0)) maxWeightByExId[we.exercise.id] = maxW
            }
        }

        val migratedGoalConfigs = ExerciseGoalEngine.migrateLegacyGoals(
            legacyGoalsById = prefs.exerciseGoalsKg,
            existingConfigsBySlug = prefs.exerciseGoalConfigs,
            exercises = hd.med.exercises,
            priorityExerciseId = prefs.trainingCycleConfig.priorityExerciseId
        )

        InsightsUiState(
            selectedPeriodDays = periodDays,
            snapshot = snapshot,
            holisticSnapshot = holistic,
            stackOptimizations = snapshot.stackOptimizations,
            reports = reports,
            cycleConfig = prefs.trainingCycleConfig,
            mesocycle = holistic.training.mesocycle,
            allExercises = hd.med.exercises,
            goalConfigsBySlug = migratedGoalConfigs,
            bestE1rmByExerciseId = bestE1rmByExId,
            maxWeightByExerciseId = maxWeightByExId,
            hasGeminiKey = !prefs.geminiApiKey.isNullOrBlank(),
            geminiModel = prefs.geminiModel
        )
    }.flowOn(Dispatchers.Default)

    val uiState: StateFlow<InsightsUiState> = combine(
        domainStateFlow,
        generatingReportFlow,
        statusMsgFlow
    ) { domain, genRep, msg ->
        domain.copy(
            isGeneratingReport = genRep,
            statusMessage = msg
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), InsightsUiState())

    fun setPeriodDays(days: Int) {
        periodDaysFlow.value = days
    }

    private var reportJob: Job? = null

    fun generatePeriodicReport(periodType: ReportPeriodType, isUk: Boolean) {
        if (generatingReportFlow.value) return
        reportJob?.cancel()
        reportJob = viewModelScope.launch {
            generatingReportFlow.value = true
            try {
                aiCoachRepository.generatePeriodicReport(periodType, isUk)
                    .onFailure { err ->
                        if (err !is kotlinx.coroutines.CancellationException) {
                            statusMsgFlow.value = err.message ?: "Report failed"
                        }
                    }
            } finally {
                generatingReportFlow.value = false
            }
        }
    }

    fun cancelReportGeneration() {
        reportJob?.cancel()
        reportJob = null
        generatingReportFlow.value = false
    }

    fun deleteReport(reportId: Long) {
        viewModelScope.launch { aiCoachRepository.deleteReport(reportId) }
    }

    fun saveTrainingCycleConfig(config: TrainingCycleConfig) {
        viewModelScope.launch {
            val prioSlug = config.priorityExerciseId?.let { pid ->
                uiState.value.allExercises.firstOrNull { it.id == pid }?.slug
            }
            prefsRepo.setTrainingCycleConfig(config, prioSlug)
        }
    }

    fun saveExerciseGoal(exercise: ExerciseEntity, config: ExerciseGoalConfig) {
        viewModelScope.launch {
            prefsRepo.saveExerciseGoalConfig(exercise.id, config)
        }
    }

    fun removeExerciseGoal(exercise: ExerciseEntity) {
        viewModelScope.launch {
            prefsRepo.removeExerciseGoalConfig(exercise.id, exercise.slug)
        }
    }

    fun clearStatusMessage() {
        statusMsgFlow.value = null
    }

    fun exportReport(days: Int, isPdf: Boolean, isUk: Boolean, chooserTitle: String, shareErrorMsg: String) {
        viewModelScope.launch {
            runCatching {
                val file = if (isPdf) {
                    reportPdfExporter.exportPdfFile(days, isUk)
                } else {
                    reportPdfExporter.exportMarkdownFile(days, isUk)
                }
                val mime = if (isPdf) "application/pdf" else "text/markdown"
                val shared = reportPdfExporter.shareExportedFile(file, mime, chooserTitle)
                if (!shared) error(shareErrorMsg)
                file.name
            }.onSuccess { fileName ->
                statusMsgFlow.value = if (isUk) "Експортовано: $fileName" else "Exported: $fileName"
            }.onFailure { err ->
                statusMsgFlow.value = err.message?.takeIf { it.isNotBlank() } ?: shareErrorMsg
            }
        }
    }

    private data class MedicalCatalogBundle(
        val labs: List<LabReportWithMarkers>,
        val events: List<HealthEventEntity>,
        val rxs: List<MedicalPrescriptionEntity>,
        val cases: List<MedicalCaseEntity>,
        val allergies: List<AllergyRecordEntity>,
        val exercises: List<ExerciseEntity>,
        val foodLogs: List<FoodLogEntity>
    )

    private data class HealthBundle(
        val vitals: List<DailyVitalsEntity>,
        val scaleMap: Map<LocalDate, com.gymtracker.app.data.scale.ScaleReadingSnapshot>,
        val bodyWeights: List<com.gymtracker.app.data.db.BodyWeightEntity>,
        val suppLogs: List<com.gymtracker.app.data.db.SupplementLogEntity>,
        val stack: List<com.gymtracker.app.data.db.SupplementWithSchedules>,
        val pain: List<com.gymtracker.app.data.db.BodyPainLogEntity>,
        val med: MedicalCatalogBundle
    )

    private data class ControlsBundle(
        val periodDays: Int,
        val genReport: Boolean,
        val statusMsg: String?
    )
}
