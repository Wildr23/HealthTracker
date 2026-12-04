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
import com.gymtracker.app.domain.ExerciseGoalEngine
import com.gymtracker.app.domain.MesocycleState
import com.gymtracker.app.domain.OneRmEngine
import com.gymtracker.app.domain.TrainingInsightsEngine
import com.gymtracker.app.domain.TrainingInsightsSnapshot
import com.gymtracker.app.domain.holistic.HolisticHealthSnapshot
import com.gymtracker.app.domain.holistic.HolisticHealthSnapshotBuilder
import com.gymtracker.app.domain.holistic.StackOptimizationItem
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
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
    private val prefsRepo: UserPreferencesRepository
) : ViewModel() {

    private val periodDaysFlow = MutableStateFlow(7)
    private val generatingReportFlow = MutableStateFlow(false)
    private val statusMsgFlow = MutableStateFlow<String?>(null)

    private val medicalBundleFlow = combine(
        labsRepository.observeReportsWithMarkers(),
        healthJournalRepository.observeEvents(),
        medicalRecordsRepository.observePrescriptions(),
        medicalRecordsRepository.observeCases(),
        combine(
            medicalRecordsRepository.observeAllergies(),
            exerciseDao.observeAll(),
            nutritionRepository.observeFoodLogsRange(LocalDate.now().minusDays(90), LocalDate.now())
        ) { allergies, exercises, foodLogs -> Triple(allergies, exercises, foodLogs) }
    ) { labs, events, rxs, cases, (allergies, exercises, foodLogs) ->
        MedicalCatalogBundle(labs, events, rxs, cases, allergies, exercises, foodLogs)
    }

    private val healthDataFlow = combine(
        dailyVitalsDao.observeSince(LocalDate.now().minusDays(90)),
        scaleReadingsRepository.readingsByDate,
        bodyWeightDao.observeAll(),
        supplementRepository.observeLogsSince(Instant.now().minusSeconds(90L * 86400L)),
        combine(
            supplementRepository.observeAllActiveStack(),
            healthJournalRepository.observeActivePainLogs(72),
            medicalBundleFlow
        ) { stack, pain, med -> Triple(stack, pain, med) }
    ) { vitals, scaleMap, bodyWeights, suppLogs, (stack, pain, med) ->
        HealthBundle(vitals, scaleMap, bodyWeights, suppLogs, stack, pain, med)
    }

    private val controlsFlow = combine(
        periodDaysFlow,
        generatingReportFlow,
        statusMsgFlow
    ) { pDays, genRep, msg ->
        ControlsBundle(pDays, genRep, msg)
    }

    val uiState: StateFlow<InsightsUiState> = combine(
        workoutRepository.observeCompletedWorkouts(),
        aiCoachRepository.observeReports(),
        prefsRepo.preferences,
        healthDataFlow,
        controlsFlow
    ) { completed, reports, prefs, hd, ctrl ->
        val zone = ZoneId.systemDefault()
        val now = Instant.now()

        val bwKg = hd.scaleMap.entries.maxByOrNull { it.key }?.value?.weightKg
            ?: hd.bodyWeights.firstOrNull { !it.flaggedOutlier }?.kg
            ?: prefs.defaultBodyWeightKg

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
            periodDays = ctrl.periodDays,
            now = now,
            zoneId = zone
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
                val workSets = we.sets.filter { it.setType != SetType.WARMUP && (it.reps ?: 0) in 1..OneRmEngine.MAX_REPS }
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
            selectedPeriodDays = ctrl.periodDays,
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
            geminiModel = prefs.geminiModel,
            isGeneratingReport = ctrl.genReport,
            statusMessage = ctrl.statusMsg
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), InsightsUiState())

    fun setPeriodDays(days: Int) {
        periodDaysFlow.value = days
    }

    fun generatePeriodicReport(periodType: ReportPeriodType, isUk: Boolean) {
        if (generatingReportFlow.value) return
        viewModelScope.launch {
            generatingReportFlow.value = true
            aiCoachRepository.generatePeriodicReport(periodType, isUk)
                .onFailure { err -> statusMsgFlow.value = err.message ?: "Report failed" }
            generatingReportFlow.value = false
        }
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
