package com.gymtracker.app.ui.insights

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gymtracker.app.data.db.BodyWeightDao
import com.gymtracker.app.data.db.DailyVitalsDao
import com.gymtracker.app.data.db.DailyVitalsEntity
import com.gymtracker.app.data.db.PeriodicReportEntity
import com.gymtracker.app.data.db.ReportPeriodType
import com.gymtracker.app.data.db.RoutineDao
import com.gymtracker.app.data.db.RoutineDayWithExercises
import com.gymtracker.app.data.db.WorkoutFull
import com.gymtracker.app.data.export.ReportPdfExporter
import com.gymtracker.app.data.prefs.UserPreferences
import com.gymtracker.app.data.prefs.UserPreferencesRepository
import com.gymtracker.app.data.repo.AiCoachRepository
import com.gymtracker.app.data.repo.HealthJournalRepository
import com.gymtracker.app.data.repo.PreWorkoutBriefing
import com.gymtracker.app.data.repo.SupplementRepository
import com.gymtracker.app.data.repo.WorkoutRepository
import com.gymtracker.app.data.scale.ScaleReadingsRepository
import com.gymtracker.app.domain.MuscleRecoveryEngine
import com.gymtracker.app.domain.MuscleRecoverySnapshot
import com.gymtracker.app.domain.RecoveryMuscleGroup
import com.gymtracker.app.domain.TrainingInsightsEngine
import com.gymtracker.app.domain.TrainingInsightsSnapshot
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
    val recovery: MuscleRecoverySnapshot? = null,
    val routineDays: List<RoutineDayWithExercises> = emptyList(),
    val selectedRoutineDayId: Long? = null,
    val briefing: PreWorkoutBriefing? = null,
    val reports: List<PeriodicReportEntity> = emptyList(),
    val hasGeminiKey: Boolean = false,
    val geminiModel: String = UserPreferences.DEFAULT_GEMINI_MODEL,
    val isGeneratingReport: Boolean = false,
    val isGeneratingBriefing: Boolean = false,
    val statusMessage: String? = null
)

@HiltViewModel
class InsightsViewModel @Inject constructor(
    workoutRepository: WorkoutRepository,
    routineDao: RoutineDao,
    dailyVitalsDao: DailyVitalsDao,
    scaleReadingsRepository: ScaleReadingsRepository,
    bodyWeightDao: BodyWeightDao,
    supplementRepository: SupplementRepository,
    healthJournalRepository: HealthJournalRepository,
    private val aiCoachRepository: AiCoachRepository,
    private val reportPdfExporter: ReportPdfExporter,
    prefsRepo: UserPreferencesRepository
) : ViewModel() {

    private val periodDaysFlow = MutableStateFlow(7)
    private val selectedDayIdFlow = MutableStateFlow<Long?>(null)
    private val briefingFlow = MutableStateFlow<PreWorkoutBriefing?>(null)
    private val generatingReportFlow = MutableStateFlow(false)
    private val generatingBriefingFlow = MutableStateFlow(false)
    private val statusMsgFlow = MutableStateFlow<String?>(null)

    private val healthDataFlow = combine(
        dailyVitalsDao.observeSince(LocalDate.now().minusDays(90)),
        scaleReadingsRepository.readingsByDate,
        bodyWeightDao.observeAll(),
        supplementRepository.observeLogsSince(Instant.now().minusSeconds(90L * 86400L)),
        combine(
            supplementRepository.observeAllActiveStack(),
            healthJournalRepository.observeActivePainLogs(72)
        ) { stack, pain -> stack to pain }
    ) { vitals, scaleMap, bodyWeights, suppLogs, (stack, pain) ->
        HealthBundle(vitals, scaleMap, bodyWeights, suppLogs, stack, pain)
    }

    private val controlsFlow = combine(
        periodDaysFlow,
        selectedDayIdFlow,
        briefingFlow,
        generatingReportFlow,
        combine(generatingBriefingFlow, statusMsgFlow) { gb, msg -> gb to msg }
    ) { pDays, dayId, briefing, genRep, (genBr, msg) ->
        ControlsBundle(pDays, dayId, briefing, genRep, genBr, msg)
    }

    val uiState: StateFlow<InsightsUiState> = combine(
        workoutRepository.observeCompletedWorkouts(),
        routineDao.observeRoutinesWithDays(),
        aiCoachRepository.observeReports(),
        prefsRepo.preferences,
        combine(healthDataFlow, controlsFlow) { hd, ctrl -> hd to ctrl }
    ) { completed, routines, reports, prefs, (hd, ctrl) ->
        val zone = ZoneId.systemDefault()
        val now = Instant.now()
        val today = LocalDate.now(zone)

        val snapshot = TrainingInsightsEngine.analyze(
            completedWorkouts = completed,
            vitals = hd.vitals,
            scaleReadings = hd.scaleMap,
            bodyWeights = hd.bodyWeights,
            supplementLogs = hd.suppLogs,
            supplementStack = hd.stack,
            activePainLogs = hd.pain,
            periodDays = ctrl.periodDays,
            now = now,
            zoneId = zone
        )

        val injuredMap = prefs.injuredMuscles.mapNotNull { (k, iso) ->
            val grp = runCatching { RecoveryMuscleGroup.valueOf(k) }.getOrNull() ?: return@mapNotNull null
            val d = runCatching { LocalDate.parse(iso) }.getOrNull() ?: today
            grp to d
        }.toMap()
        val latestSleep = hd.vitals.maxByOrNull { it.date }?.sleepMinutes
        val bwKg = hd.scaleMap.entries.maxByOrNull { it.key }?.value?.weightKg
            ?: hd.bodyWeights.firstOrNull { !it.flaggedOutlier }?.kg
            ?: prefs.defaultBodyWeightKg

        val recovery = MuscleRecoveryEngine.computeRecoveryState(
            completedWorkouts = completed.filter { !it.workout.excludedFromStats },
            now = now,
            injuredMuscles = injuredMap,
            sleepMinutesLastNight = latestSleep,
            formula = prefs.preferredFormula,
            bodyweightKg = bwKg
        )

        val cleanRoutines = routines.map { rwd ->
            rwd.copy(
                days = rwd.days
                    .filter { it.day.deletedAt == null }
                    .sortedBy { it.day.orderIndex }
                    .map { d -> d.copy(exercises = d.exercises.filter { it.dayExercise.deletedAt == null }.sortedBy { it.dayExercise.orderIndex }) }
            )
        }
        val allDays = cleanRoutines.flatMap { it.days }.sortedBy { it.day.orderIndex }
        val resolvedDayId = ctrl.selectedDayId ?: allDays.firstOrNull()?.day?.id

        InsightsUiState(
            selectedPeriodDays = ctrl.periodDays,
            snapshot = snapshot,
            recovery = recovery,
            routineDays = allDays,
            selectedRoutineDayId = resolvedDayId,
            briefing = ctrl.briefing,
            reports = reports,
            hasGeminiKey = !prefs.geminiApiKey.isNullOrBlank(),
            geminiModel = prefs.geminiModel,
            isGeneratingReport = ctrl.genReport,
            isGeneratingBriefing = ctrl.genBriefing,
            statusMessage = ctrl.statusMsg
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), InsightsUiState())

    fun setPeriodDays(days: Int) {
        periodDaysFlow.value = days
    }

    fun selectRoutineDay(dayId: Long) {
        selectedDayIdFlow.value = dayId
    }

    fun generatePreWorkoutBriefing(isUk: Boolean) {
        if (generatingBriefingFlow.value) return
        viewModelScope.launch {
            generatingBriefingFlow.value = true
            val day = uiState.value.routineDays.firstOrNull { it.day.id == uiState.value.selectedRoutineDayId }
            aiCoachRepository.generatePreWorkoutBriefing(day, isUk)
                .onSuccess { briefingFlow.value = it }
                .onFailure { err -> statusMsgFlow.value = err.message ?: "Briefing failed" }
            generatingBriefingFlow.value = false
        }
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

    fun exportDoctorCoachReport(days: Int, isPdf: Boolean, isUk: Boolean, chooserTitle: String) {
        viewModelScope.launch {
            runCatching {
                val file = if (isPdf) {
                    reportPdfExporter.exportPdfFile(days, isUk)
                } else {
                    reportPdfExporter.exportMarkdownFile(days, isUk)
                }
                val mime = if (isPdf) "application/pdf" else "text/markdown"
                reportPdfExporter.shareExportedFile(file, mime, chooserTitle)
                file.name
            }.onSuccess { fileName ->
                statusMsgFlow.value = "Exported: $fileName"
            }.onFailure { err ->
                statusMsgFlow.value = err.message ?: "Export error"
            }
        }
    }

    fun clearStatusMessage() {
        statusMsgFlow.value = null
    }

    private data class HealthBundle(
        val vitals: List<DailyVitalsEntity>,
        val scaleMap: Map<LocalDate, com.gymtracker.app.data.scale.ScaleReadingSnapshot>,
        val bodyWeights: List<com.gymtracker.app.data.db.BodyWeightEntity>,
        val suppLogs: List<com.gymtracker.app.data.db.SupplementLogEntity>,
        val stack: List<com.gymtracker.app.data.db.SupplementWithSchedules>,
        val pain: List<com.gymtracker.app.data.db.BodyPainLogEntity>
    )

    private data class ControlsBundle(
        val periodDays: Int,
        val selectedDayId: Long?,
        val briefing: PreWorkoutBriefing?,
        val genReport: Boolean,
        val genBriefing: Boolean,
        val statusMsg: String?
    )
}
