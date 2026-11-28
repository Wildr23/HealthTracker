package com.gymtracker.app.ui.summary

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gymtracker.app.data.db.DataSource
import com.gymtracker.app.data.db.GymTrackerDatabase
import com.gymtracker.app.data.db.HcStatus
import com.gymtracker.app.data.db.HrSampleEntity
import com.gymtracker.app.data.db.MetricsDao
import com.gymtracker.app.data.db.RoutineDao
import com.gymtracker.app.data.db.SetMetricsEntity
import com.gymtracker.app.data.db.SupplementItemEntity
import com.gymtracker.app.data.db.SupplementTrigger
import com.gymtracker.app.data.db.WorkoutFull
import com.gymtracker.app.data.health.HcSession
import com.gymtracker.app.data.health.HealthSyncRepository
import com.gymtracker.app.data.health.WorkoutSpo2Summary
import com.gymtracker.app.data.prefs.UserPreferences
import com.gymtracker.app.data.prefs.UserPreferencesRepository
import com.gymtracker.app.data.repo.SupplementRepository
import com.gymtracker.app.data.repo.WorkoutRepository
import com.gymtracker.app.domain.EffectiveLoadCalculator
import com.gymtracker.app.domain.MuscleRecoveryEngine
import com.gymtracker.app.domain.SupplementScheduleEngine
import com.gymtracker.app.domain.WorkoutMuscleAnalysis
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject

data class PendingPostWorkoutDose(
    val item: SupplementItemEntity,
    val scheduleId: Long?
)

data class SummaryUiState(
    val workoutFull: WorkoutFull? = null,
    val hrSamples: List<HrSampleEntity> = emptyList(),
    val setMetricsById: Map<Long, SetMetricsEntity> = emptyMap(),
    val inferredSupersetsByExId: Map<Long, Int> = emptyMap(),
    val muscleAnalysis: WorkoutMuscleAnalysis? = null,
    val pendingPostWorkoutSupplements: List<PendingPostWorkoutDose> = emptyList(),
    val spo2Summary: WorkoutSpo2Summary? = null,
    val userBodyWeightKg: Double = 105.0,
    val hrMax: Int = 185,
    val isSyncingHc: Boolean = false,
    val candidateSessions: List<HcSession>? = null
)

@HiltViewModel
class WorkoutSummaryViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val workoutRepository: WorkoutRepository,
    private val routineDao: RoutineDao,
    private val database: GymTrackerDatabase,
    metricsDao: MetricsDao,
    private val healthSyncRepository: HealthSyncRepository,
    private val supplementRepository: SupplementRepository,
    prefsRepo: UserPreferencesRepository
) : ViewModel() {

    val workoutId: Long = savedStateHandle.get<Long>("workoutId") ?: -1L
    private val syncing = MutableStateFlow(false)
    private val candidates = MutableStateFlow<List<HcSession>?>(null)
    private val inferredSupersets = MutableStateFlow<Map<Long, Int>>(emptyMap())
    private val spo2Flow = MutableStateFlow<WorkoutSpo2Summary?>(null)

    private val postWorkoutStackFlow = combine(
        supplementRepository.observeVisibleStack(),
        supplementRepository.observeLogsSince(LocalDate.now().atStartOfDay(ZoneId.systemDefault()).toInstant())
    ) { stack, logs ->
        stack to logs
    }

    val uiState: StateFlow<SummaryUiState> = combine(
        workoutRepository.observeWorkout(workoutId),
        metricsDao.observeHrSamples(workoutId),
        metricsDao.observeSetMetricsForWorkout(workoutId),
        workoutRepository.observeCompletedWorkouts(),
        combine(
            prefsRepo.preferences,
            syncing,
            candidates,
            inferredSupersets,
            combine(postWorkoutStackFlow, spo2Flow, database.bodyWeightDao().observeAll()) { st, sp, bws ->
                Triple(st, sp, bws)
            }
        ) { p, s, c, ss, (stackPair, spo2, bodyWeights) ->
            ExtraSummary(p, s, c, ss, stackPair.first, stackPair.second, spo2, bodyWeights)
        }
    ) { wf, hr, setMetrics, completedHistory, extra ->
        val wDate = wf?.workout?.startedAt?.atZone(ZoneId.systemDefault())?.toLocalDate() ?: LocalDate.now()
        val userBw = EffectiveLoadCalculator.resolveBodyWeightForDate(
            date = wDate,
            bodyWeights = extra.bodyWeights,
            fallbackKg = extra.prefs.defaultBodyWeightKg
        )
        val mAnalysis = wf?.let {
            MuscleRecoveryEngine.analyzeWorkoutStimulus(
                workout = it,
                history = completedHistory,
                formula = extra.prefs.preferredFormula,
                bodyweightKg = userBw
            )
        }

        val now = Instant.now()
        val zone = ZoneId.systemDefault()
        val today = LocalDate.now(zone)
        val isRecentWorkout = wf?.workout?.endedAt?.let { ended ->
            Duration.between(ended, now).toHours() in 0..12
        } ?: false
        val pendingPost = if (isRecentWorkout) {
            extra.visibleStack.flatMap { sw ->
                if (!SupplementScheduleEngine.isCycleActiveOnDate(sw.item, today)) return@flatMap emptyList()
                val doses = SupplementScheduleEngine.matchTodayDoses(
                    sw = sw,
                    todayLogs = extra.todayLogs,
                    logScheduleMap = extra.prefs.stackLogScheduleMap,
                    today = today,
                    bedtimeMinutesOfDay = extra.prefs.bedtimeMinutesOfDay,
                    zoneId = zone
                )
                doses.mapNotNull { dose ->
                    if (dose.matchedLog == null && dose.schedule?.triggerType == SupplementTrigger.AFTER_WORKOUT) {
                        PendingPostWorkoutDose(item = sw.item, scheduleId = dose.schedule.id)
                    } else null
                }
            }
        } else emptyList()

        SummaryUiState(
            workoutFull = wf,
            hrSamples = hr,
            setMetricsById = setMetrics.associateBy { it.setId },
            inferredSupersetsByExId = extra.inferredSupersets,
            muscleAnalysis = mAnalysis,
            pendingPostWorkoutSupplements = pendingPost,
            spo2Summary = extra.spo2,
            userBodyWeightKg = userBw,
            hrMax = extra.prefs.hrMax,
            isSyncingHc = extra.syncing,
            candidateSessions = extra.candidates
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), SummaryUiState())

    private data class ExtraSummary(
        val prefs: UserPreferences,
        val syncing: Boolean,
        val candidates: List<HcSession>?,
        val inferredSupersets: Map<Long, Int>,
        val visibleStack: List<com.gymtracker.app.data.db.SupplementWithSchedules>,
        val todayLogs: List<com.gymtracker.app.data.db.SupplementLogEntity>,
        val spo2: WorkoutSpo2Summary?,
        val bodyWeights: List<com.gymtracker.app.data.db.BodyWeightEntity>
    )

    init {
        viewModelScope.launch {
            val w = withContext(Dispatchers.IO) { database.workoutDao().getWorkoutById(workoutId) }
            val dayId = w?.routineDayId
            if (dayId != null) {
                withContext(Dispatchers.IO) {
                    val day = routineDao.getDayWithExercises(dayId) ?: return@withContext
                    inferredSupersets.value = day.exercises
                        .mapNotNull { de -> de.dayExercise.supersetGroup?.let { de.exercise.id to it } }
                        .toMap()
                }
            }

            if (w != null && !w.isInProgress && !w.excludedFromStats &&
                w.source == DataSource.APP &&
                w.hcStatus in listOf(HcStatus.PENDING, HcStatus.NOT_ATTEMPTED) &&
                w.startedAt.isAfter(Instant.now().minusSeconds(24 * 3600L))
            ) {
                refreshWatchSync()
            } else {
                spo2Flow.value = runCatching { healthSyncRepository.readWorkoutSpo2(workoutId) }.getOrNull()
            }
        }
    }

    fun refreshWatchSync() {
        if (syncing.value) return
        viewModelScope.launch {
            syncing.value = true
            runCatching { healthSyncRepository.syncWorkout(workoutId) }
            spo2Flow.value = runCatching { healthSyncRepository.readWorkoutSpo2(workoutId) }.getOrNull()
            syncing.value = false
        }
    }

    fun loadCandidateSessions() {
        viewModelScope.launch {
            syncing.value = true
            candidates.value = runCatching { healthSyncRepository.listCandidateSessions(workoutId) }
                .getOrDefault(emptyList())
            syncing.value = false
        }
    }

    fun selectCandidateSession(sessionId: String) {
        candidates.value = null
        viewModelScope.launch {
            syncing.value = true
            runCatching { healthSyncRepository.syncWorkout(workoutId, manualSessionId = sessionId) }
            syncing.value = false
        }
    }

    fun dismissCandidates() {
        candidates.value = null
    }

    fun unlinkWatchSession() {
        viewModelScope.launch {
            syncing.value = true
            runCatching { healthSyncRepository.unlinkHealthSession(workoutId) }
            syncing.value = false
        }
    }

    fun deleteWorkout(onDeleted: () -> Unit) {
        viewModelScope.launch {
            workoutRepository.discardWorkout(workoutId)
            onDeleted()
        }
    }

    fun logPostWorkoutSupplement(itemId: Long, scheduleId: Long? = null) {
        viewModelScope.launch {
            supplementRepository.logIntake(
                itemId = itemId,
                linkedWorkoutId = workoutId,
                scheduleId = scheduleId
            )
        }
    }
}
