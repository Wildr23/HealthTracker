package com.gymtracker.app.ui.workout

import android.content.Context
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gymtracker.app.data.db.BodyPainLogEntity
import com.gymtracker.app.data.db.ExerciseDao
import com.gymtracker.app.data.db.ExerciseEntity
import com.gymtracker.app.data.db.ExerciseType
import com.gymtracker.app.data.db.GymTrackerDatabase
import com.gymtracker.app.data.db.HealthEventType
import com.gymtracker.app.data.db.RoutineDao
import com.gymtracker.app.data.db.SetType
import com.gymtracker.app.data.db.WorkoutFull
import com.gymtracker.app.data.db.WorkoutSetEntity
import com.gymtracker.app.data.prefs.UserPreferencesRepository
import com.gymtracker.app.data.repo.ActiveExerciseAiTarget
import com.gymtracker.app.data.repo.ActiveWorkoutAiPlan
import com.gymtracker.app.data.repo.AiCoachRepository
import com.gymtracker.app.data.repo.ExerciseTechniqueGuide
import com.gymtracker.app.data.repo.HealthJournalRepository
import com.gymtracker.app.data.repo.WorkoutRepository
import com.gymtracker.app.domain.EffectiveLoadCalculator
import com.gymtracker.app.domain.ExerciseGoalEngine
import com.gymtracker.app.domain.ExerciseGoalProgress
import com.gymtracker.app.domain.LivePrHit
import com.gymtracker.app.domain.OneRmEngine
import com.gymtracker.app.domain.PlateBreakdown
import com.gymtracker.app.domain.PlateCalculator
import com.gymtracker.app.domain.RepMaxRow
import com.gymtracker.app.domain.SupersetEngine
import com.gymtracker.app.domain.affectedMuscles
import com.gymtracker.app.work.WorkoutTimerService
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import javax.inject.Inject

data class ActiveWorkoutUiState(
    val workoutFull: WorkoutFull? = null,
    val allExercises: List<ExerciseEntity> = emptyList(),
    val userBodyWeightKg: Double = 105.0,
    val exerciseBestE1rmMap: Map<Long, Double> = emptyMap(),
    val exerciseGoalProgressMap: Map<Long, ExerciseGoalProgress> = emptyMap(),
    val exerciseRestSecMap: Map<Long, Int> = emptyMap(),
    val elapsedSec: Int = 0,
    val restRemainingSec: Int = 0,
    val keepScreenAwake: Boolean = true,
    val defaultRestSec: Int = 90,
    val livePrHits: List<LivePrHit> = emptyList(),
    val plateBreakdown: PlateBreakdown? = null,
    val repMaxRows: List<RepMaxRow> = emptyList(),
    val painWarningsByExerciseId: Map<Long, List<BodyPainLogEntity>> = emptyMap(),
    val activeIllnessTitle: String? = null,
    val aiPlan: ActiveWorkoutAiPlan? = null,
    val isLoadingAiPlan: Boolean = false,
    val techniqueSheetExerciseId: Long? = null,
    val techniqueSheetTitle: String? = null,
    val techniqueGuide: ExerciseTechniqueGuide? = null,
    val isLoadingTechnique: Boolean = false,
    val techniqueError: String? = null
)

@HiltViewModel
class ActiveWorkoutViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    @ApplicationContext private val context: Context,
    private val workoutRepository: WorkoutRepository,
    private val database: GymTrackerDatabase,
    exerciseDao: ExerciseDao,
    routineDao: RoutineDao,
    healthJournalRepository: HealthJournalRepository,
    private val aiCoachRepository: AiCoachRepository,
    private val prefsRepo: UserPreferencesRepository
) : ViewModel() {

    val workoutId: Long = savedStateHandle.get<Long>("workoutId") ?: -1L

    private val elapsedSec = MutableStateFlow(0)
    private val restEndMillis = MutableStateFlow(0L)
    private val restRemainingSec = MutableStateFlow(0)
    private val livePrHits = MutableStateFlow<List<LivePrHit>>(emptyList())
    private val plateBreakdown = MutableStateFlow<PlateBreakdown?>(null)
    private val repMaxRows = MutableStateFlow<List<RepMaxRow>>(emptyList())
    private val historicalE1rmByExId = MutableStateFlow<Map<Long, Double>>(emptyMap())
    private val customRestByExId = MutableStateFlow<Map<Long, Int>>(emptyMap())
    private val aiPlanFlow = MutableStateFlow<ActiveWorkoutAiPlan?>(null)
    private val loadingAiPlanFlow = MutableStateFlow(false)
    private val techSheetState = MutableStateFlow(TechSheetBundle())
    private val _autoScrollToPage = MutableSharedFlow<Int>(extraBufferCapacity = 2)
    val autoScrollToPage: SharedFlow<Int> = _autoScrollToPage.asSharedFlow()

    private val journalWarningsFlow = combine(
        healthJournalRepository.observeActivePainLogs(72),
        healthJournalRepository.observeEvents()
    ) { painLogs, events ->
        val today = java.time.LocalDate.now()
        val illnessTitle = events.firstOrNull {
            it.deletedAt == null && it.type == HealthEventType.ILLNESS && (it.endDate == null || !it.endDate.isBefore(today))
        }?.title
        painLogs.filter { it.painLevel1To10 >= 4 } to illnessTitle
    }

    private data class MapsBundle(
        val e1rmMap: Map<Long, Double>,
        val restMap: Map<Long, Int>,
        val journalWarnings: Pair<List<BodyPainLogEntity>, String?>,
        val bodyWeights: List<com.gymtracker.app.data.db.BodyWeightEntity>,
        val aiPlan: ActiveWorkoutAiPlan?,
        val loadingAiPlan: Boolean,
        val techSheet: TechSheetBundle
    )

    private val domainStateFlow = combine(
        workoutRepository.observeWorkout(workoutId),
        exerciseDao.observeAll(),
        prefsRepo.preferences,
        combine(
            historicalE1rmByExId,
            customRestByExId,
            journalWarningsFlow,
            database.bodyWeightDao().observeAll(),
            combine(aiPlanFlow, loadingAiPlanFlow, techSheetState) { plan, load, tech -> Triple(plan, load, tech) }
        ) { e1, restMap, jw, bws, (plan, load, tech) ->
            MapsBundle(e1, restMap, jw, bws, plan, load, tech)
        }
    ) { wf, allEx, prefs, maps ->
        val userBw = EffectiveLoadCalculator.resolveBodyWeightForDate(
            date = java.time.LocalDate.now(),
            bodyWeights = maps.bodyWeights,
            fallbackKg = prefs.defaultBodyWeightKg
        )
        val mergedE1rm = maps.e1rmMap.toMutableMap()
        val painList = maps.journalWarnings.first
        val painWarnMap = mutableMapOf<Long, List<BodyPainLogEntity>>()
        wf?.exercises?.forEach { we ->
            if (we.exercise.type != ExerciseType.CARDIO) {
                val liveBest = we.sets
                    .filter {
                        com.gymtracker.app.domain.WorkoutSetFilter.isCompletedForStats(wf.workout, it) &&
                            it.setType != SetType.WARMUP &&
                            (it.reps ?: 0) in 1..OneRmEngine.MAX_REPS
                    }
                    .mapNotNull {
                        val effW = EffectiveLoadCalculator.effectiveWeightKg(we.exercise.type, it.weightKg, userBw)
                        if (effW <= 0.0) null else OneRmEngine.calculate(effW, it.reps!!, prefs.preferredFormula, it.rpe)?.e1rmKg
                    }
                    .maxOrNull()
                if (liveBest != null && liveBest > (mergedE1rm[we.exercise.id] ?: 0.0)) {
                    mergedE1rm[we.exercise.id] = liveBest
                }
            }
            val exMuscles = (setOf(we.exercise.primaryMuscle) + we.exercise.secondaryMuscles)
            val hits = painList.filter { p -> p.bodyZone.affectedMuscles().any { it in exMuscles } }
            if (hits.isNotEmpty()) {
                painWarnMap[we.exercise.id] = hits
            }
        }

        val goalProgressMap = mutableMapOf<Long, ExerciseGoalProgress>()
        val today = java.time.LocalDate.now()
        wf?.exercises?.forEach { we ->
            if (we.exercise.type != ExerciseType.CARDIO) {
                val cfg = ExerciseGoalEngine.resolveGoalForExercise(
                    exercise = we.exercise,
                    configs = prefs.exerciseGoalConfigs,
                    legacyGoalsKg = prefs.exerciseGoalsKg,
                    priorityExerciseId = prefs.trainingCycleConfig.priorityExerciseId
                )
                if (cfg != null) {
                    goalProgressMap[we.exercise.id] = ExerciseGoalEngine.computeProgress(
                        config = cfg,
                        currentWeightKg = mergedE1rm[we.exercise.id],
                        exerciseId = we.exercise.id,
                        today = today
                    )
                }
            }
        }

        ActiveWorkoutUiState(
            workoutFull = wf,
            allExercises = allEx,
            userBodyWeightKg = userBw,
            exerciseBestE1rmMap = mergedE1rm,
            exerciseGoalProgressMap = goalProgressMap,
            exerciseRestSecMap = maps.restMap,
            keepScreenAwake = prefs.keepScreenAwake,
            defaultRestSec = prefs.defaultRestSec,
            painWarningsByExerciseId = painWarnMap,
            activeIllnessTitle = maps.journalWarnings.second,
            aiPlan = maps.aiPlan,
            isLoadingAiPlan = maps.loadingAiPlan,
            techniqueSheetExerciseId = maps.techSheet.exerciseId,
            techniqueSheetTitle = maps.techSheet.title,
            techniqueGuide = maps.techSheet.guide,
            isLoadingTechnique = maps.techSheet.isLoading,
            techniqueError = maps.techSheet.error
        )
    }.flowOn(Dispatchers.Default)

    private val fastTickFlow = combine(
        elapsedSec,
        restRemainingSec,
        livePrHits,
        plateBreakdown,
        repMaxRows
    ) { e, r, p, pb, rm ->
        ExtraActiveState(e, r, p, pb, rm)
    }

    val uiState: StateFlow<ActiveWorkoutUiState> = combine(
        domainStateFlow,
        fastTickFlow
    ) { domain, extra ->
        domain.copy(
            elapsedSec = extra.elapsed,
            restRemainingSec = extra.rest,
            livePrHits = extra.prHits,
            plateBreakdown = extra.plates,
            repMaxRows = extra.repMax
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), ActiveWorkoutUiState())

    init {
        loadHistoricalE1rmsAndRoutineRest()
        viewModelScope.launch {
            while (true) {
                val wf = uiState.value.workoutFull
                if (wf != null) {
                    elapsedSec.value = Duration.between(wf.workout.startedAt, Instant.now())
                        .seconds.toInt().coerceAtLeast(0)
                }
                val rem = ((restEndMillis.value - System.currentTimeMillis()) / 1000L).toInt().coerceAtLeast(0)
                restRemainingSec.value = rem
                delay(1000L)
            }
        }
    }

    private fun loadHistoricalE1rmsAndRoutineRest() {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                val workout = database.workoutDao().getWorkoutById(workoutId)
                val routineRest = workout?.routineDayId?.let { dayId ->
                    database.routineDao().getDayWithExercises(dayId)?.exercises
                        ?.mapNotNull { de -> de.dayExercise.restSeconds?.takeIf { it > 0 }?.let { de.exercise.id to it } }
                        ?.toMap()
                }.orEmpty()
                if (routineRest.isNotEmpty()) {
                    customRestByExId.value = routineRest + customRestByExId.value
                }

                val prefs = prefsRepo.getOnce()
                val bodyWeights = database.bodyWeightDao().getAllAsc()
                val exTypeMap = database.exerciseDao().getAllOnce().associate { it.id to it.type }
                val workoutDateById = database.workoutDao().getAllWorkoutsOnce()
                    .filter { !it.isInProgress && !it.excludedFromStats && it.deletedAt == null }
                    .associate { it.id to it.startedAt.atZone(ZoneId.systemDefault()).toLocalDate() }
                val weMap = database.workoutDao().getAllWorkoutExercisesOnce()
                    .filter { it.workoutId in workoutDateById.keys && it.deletedAt == null }
                    .associateBy { it.id }
                val sets = database.workoutDao().getAllWorkoutSetsOnce()
                    .filter { it.deletedAt == null && it.setType != SetType.WARMUP && (it.reps ?: 0) in 1..OneRmEngine.MAX_REPS }
                val bestMap = mutableMapOf<Long, Double>()
                for (s in sets) {
                    val we = weMap[s.workoutExerciseId] ?: continue
                    val exType = exTypeMap[we.exerciseId] ?: ExerciseType.WEIGHTED
                    if (exType == ExerciseType.CARDIO) continue
                    val wDate = workoutDateById[we.workoutId] ?: java.time.LocalDate.now()
                    val bw = EffectiveLoadCalculator.resolveBodyWeightForDate(wDate, bodyWeights, prefs.defaultBodyWeightKg)
                    val effW = EffectiveLoadCalculator.effectiveWeightKg(exType, s.weightKg, bw)
                    if (effW <= 0.0) continue
                    val e1 = OneRmEngine.calculate(effW, s.reps!!, prefs.preferredFormula, s.rpe)?.e1rmKg ?: continue
                    if (e1 > (bestMap[we.exerciseId] ?: 0.0)) bestMap[we.exerciseId] = e1
                }
                historicalE1rmByExId.value = bestMap
            }
        }
    }

    fun setExerciseRestSeconds(exerciseId: Long, sec: Int) {
        customRestByExId.value = customRestByExId.value + (exerciseId to sec)
    }

    fun togglePreWorkout(took: Boolean) {
        viewModelScope.launch { workoutRepository.togglePreWorkout(workoutId, took) }
    }

    fun setKeepScreenAwake(keep: Boolean) {
        viewModelScope.launch { prefsRepo.setKeepScreenAwake(keep) }
    }

    fun addExercise(exerciseId: Long) {
        viewModelScope.launch {
            workoutRepository.addExerciseToWorkout(workoutId, exerciseId)
            val full = withContext(Dispatchers.IO) { database.workoutDao().getWorkoutFullOnce(workoutId) }
            val lastIdx = (full?.exercises?.size ?: 0) - 1
            if (lastIdx >= 0) {
                _autoScrollToPage.tryEmit(lastIdx)
            }
        }
    }

    fun removeExercise(workoutExerciseId: Long) {
        viewModelScope.launch { workoutRepository.removeExerciseFromWorkout(workoutExerciseId) }
    }

    fun moveExercise(workoutExerciseId: Long, delta: Int) {
        viewModelScope.launch { workoutRepository.moveExercise(workoutId, workoutExerciseId, delta) }
    }

    fun updateNote(workoutExerciseId: Long, note: String?) {
        viewModelScope.launch { workoutRepository.updateExerciseNote(workoutExerciseId, note) }
    }

    fun addSet(workoutExerciseId: Long) {
        viewModelScope.launch { workoutRepository.addSet(workoutExerciseId) }
    }

    fun removeLastSet(sets: List<WorkoutSetEntity>) {
        val last = sets.maxByOrNull { it.setIndex } ?: return
        viewModelScope.launch { workoutRepository.deleteSet(last.id) }
    }

    fun deleteSet(setId: Long) {
        viewModelScope.launch { workoutRepository.deleteSet(setId) }
    }

    fun updateSetDraft(set: WorkoutSetEntity, weightKg: Double?, reps: Int?, setType: SetType, rpe: Float?) {
        viewModelScope.launch {
            workoutRepository.updateSetValues(set, weightKg, reps, setType, rpe)
        }
    }

    fun saveSetAndComplete(
        workoutExerciseId: Long,
        exerciseId: Long,
        set: WorkoutSetEntity,
        weightKg: Double?,
        reps: Int?,
        setType: SetType
    ) {
        viewModelScope.launch {
            if (set.completedAt == null) {
                val ordered = uiState.value.workoutFull?.exercises
                    ?.sortedBy { it.workoutExercise.orderIndex }
                    .orEmpty()
                val curIdx = ordered.indexOfFirst { it.workoutExercise.id == workoutExerciseId }
                val transition = SupersetEngine.resolveAfterSetCompleted(ordered, curIdx, set.id)

                val hits = workoutRepository.toggleSetCompleted(
                    workoutId = workoutId,
                    workoutExerciseId = workoutExerciseId,
                    exerciseId = exerciseId,
                    set = set,
                    weightKg = weightKg,
                    reps = reps,
                    rpe = set.rpe,
                    setType = setType,
                    bodyWeightKg = uiState.value.userBodyWeightKg
                )
                if (transition.shouldStartRestTimer) {
                    val rest = uiState.value.exerciseRestSecMap[exerciseId] ?: uiState.value.defaultRestSec
                    val endMs = System.currentTimeMillis() + rest * 1000L
                    restEndMillis.value = endMs
                    restRemainingSec.value = rest
                    WorkoutTimerService.updateRest(context, endMs)
                } else {
                    skipRest()
                }
                transition.targetPageIndex?.let { _autoScrollToPage.tryEmit(it) }
                if (hits.isNotEmpty()) {
                    livePrHits.value = hits
                }
            } else {
                workoutRepository.updateSetValues(set, weightKg, reps, setType, set.rpe)
            }
        }
    }

    fun updateCardioSet(set: WorkoutSetEntity, durationSec: Int?, distanceKm: Double?, calories: Double?) {
        viewModelScope.launch {
            val updated = set.copy(
                durationSec = durationSec,
                distanceKm = distanceKm,
                calories = calories,
                updatedAt = Instant.now()
            )
            database.workoutDao().updateWorkoutSet(updated)
        }
    }

    fun toggleSetDone(
        workoutExerciseId: Long,
        exerciseId: Long,
        set: WorkoutSetEntity,
        weightKg: Double?,
        reps: Int?,
        rpe: Float?,
        setType: SetType
    ) {
        viewModelScope.launch {
            val wasDone = set.completedAt != null
            val ordered = if (!wasDone) {
                uiState.value.workoutFull?.exercises
                    ?.sortedBy { it.workoutExercise.orderIndex }
                    .orEmpty()
            } else emptyList()
            val curIdx = if (!wasDone) ordered.indexOfFirst { it.workoutExercise.id == workoutExerciseId } else -1
            val transition = if (!wasDone) {
                SupersetEngine.resolveAfterSetCompleted(ordered, curIdx, set.id)
            } else null

            val hits = workoutRepository.toggleSetCompleted(
                workoutId = workoutId,
                workoutExerciseId = workoutExerciseId,
                exerciseId = exerciseId,
                set = set,
                weightKg = weightKg,
                reps = reps,
                rpe = rpe,
                setType = setType,
                bodyWeightKg = uiState.value.userBodyWeightKg
            )
            if (!wasDone && transition != null) {
                if (transition.shouldStartRestTimer) {
                    val rest = uiState.value.exerciseRestSecMap[exerciseId] ?: uiState.value.defaultRestSec
                    val endMs = System.currentTimeMillis() + rest * 1000L
                    restEndMillis.value = endMs
                    restRemainingSec.value = rest
                    WorkoutTimerService.updateRest(context, endMs)
                } else {
                    skipRest()
                }
                transition.targetPageIndex?.let { _autoScrollToPage.tryEmit(it) }
            }
            if (hits.isNotEmpty()) {
                livePrHits.value = hits
            }
        }
    }

    fun dismissLivePrBanner() {
        livePrHits.value = emptyList()
    }

    fun adjustRest(deltaSec: Int) {
        val currentEnd = maxOf(restEndMillis.value, System.currentTimeMillis())
        val newEnd = (currentEnd + deltaSec * 1000L).coerceAtLeast(System.currentTimeMillis())
        restEndMillis.value = newEnd
        restRemainingSec.value = ((newEnd - System.currentTimeMillis()) / 1000L).toInt().coerceAtLeast(0)
        WorkoutTimerService.updateRest(context, newEnd)
    }

    fun skipRest() {
        restEndMillis.value = 0L
        restRemainingSec.value = 0
        WorkoutTimerService.updateRest(context, 0L)
    }

    fun showPlateCalculator(targetKg: Double) {
        plateBreakdown.value = PlateCalculator.calculate(targetKg)
    }

    fun dismissPlateCalculator() {
        plateBreakdown.value = null
    }

    fun showRepMaxTable(
        exerciseType: ExerciseType,
        weightKg: Double?,
        reps: Int?,
        fallbackE1rm: Double?
    ) {
        val effW = EffectiveLoadCalculator.effectiveWeightKg(
            exerciseType = exerciseType,
            loggedWeightKg = weightKg,
            bodyWeightKg = uiState.value.userBodyWeightKg
        )
        val e1rm = if (effW > 0.0 && reps != null && reps in 1..OneRmEngine.MAX_REPS) {
            OneRmEngine.calculate(effW, reps)?.e1rmKg ?: effW
        } else {
            fallbackE1rm ?: 100.0
        }
        repMaxRows.value = OneRmEngine.percentageTable(e1rm)
    }

    fun dismissRepMaxTable() {
        repMaxRows.value = emptyList()
    }

    fun finishWorkout(onFinished: (Long) -> Unit) {
        viewModelScope.launch {
            WorkoutTimerService.stop(context)
            val id = workoutRepository.finishWorkout(workoutId)
            onFinished(id)
        }
    }

    fun discardWorkout(onDiscarded: () -> Unit) {
        viewModelScope.launch {
            WorkoutTimerService.stop(context)
            workoutRepository.discardWorkout(workoutId)
            onDiscarded()
        }
    }

    fun loadAiWorkoutPlan(isUk: Boolean, forceRefresh: Boolean = false) {
        if (loadingAiPlanFlow.value) return
        viewModelScope.launch {
            loadingAiPlanFlow.value = true
            val plan = runCatching {
                aiCoachRepository.buildOrRefreshActiveWorkoutPlan(workoutId, isUk, forceRefresh)
            }.getOrNull()
            if (plan != null) {
                aiPlanFlow.value = plan
            }
            loadingAiPlanFlow.value = false
        }
    }

    fun applyAiTargetToExercise(workoutExerciseId: Long, target: ActiveExerciseAiTarget) {
        viewModelScope.launch {
            val wf = uiState.value.workoutFull ?: return@launch
            val we = wf.exercises.firstOrNull { it.workoutExercise.id == workoutExerciseId } ?: return@launch
            val pendingWorkSets = we.sets.filter { it.completedAt == null && it.setType != SetType.WARMUP }
            for (set in pendingWorkSets) {
                workoutRepository.updateSetValues(
                    set = set,
                    weightKg = target.targetWeightKg ?: set.weightKg,
                    reps = target.targetRepsMin,
                    setType = set.setType,
                    rpe = set.rpe
                )
            }
            if (target.extraRestSec > 0) {
                val base = uiState.value.exerciseRestSecMap[we.exercise.id] ?: uiState.value.defaultRestSec
                setExerciseRestSeconds(we.exercise.id, (base + target.extraRestSec).coerceAtMost(300))
            }
        }
    }

    fun swapExerciseWithAlternative(workoutExerciseId: Long, newExerciseId: Long, isUk: Boolean) {
        viewModelScope.launch {
            workoutRepository.removeExerciseFromWorkout(workoutExerciseId)
            workoutRepository.addExerciseToWorkout(workoutId, newExerciseId)
            val full = withContext(Dispatchers.IO) { database.workoutDao().getWorkoutFullOnce(workoutId) }
            val newIdx = full?.exercises?.sortedBy { it.workoutExercise.orderIndex }
                ?.indexOfFirst { it.exercise.id == newExerciseId } ?: -1
            if (newIdx >= 0) _autoScrollToPage.tryEmit(newIdx)
            loadAiWorkoutPlan(isUk = isUk, forceRefresh = true)
        }
    }

    fun openTechniqueSheet(exerciseId: Long, title: String, isUk: Boolean, forceRefresh: Boolean = false) {
        techSheetState.value = TechSheetBundle(
            exerciseId = exerciseId,
            title = title,
            guide = if (forceRefresh) null else techSheetState.value.guide.takeIf { techSheetState.value.exerciseId == exerciseId },
            isLoading = true,
            error = null
        )
        viewModelScope.launch {
            val res = aiCoachRepository.getOrGenerateExerciseTechnique(exerciseId, isUk, forceRefresh)
            techSheetState.value = res.fold(
                onSuccess = { g -> TechSheetBundle(exerciseId, title, g, isLoading = false, error = null) },
                onFailure = { e -> TechSheetBundle(exerciseId, title, null, isLoading = false, error = e.message ?: "Error") }
            )
        }
    }

    fun dismissTechniqueSheet() {
        techSheetState.value = TechSheetBundle()
    }

    private data class TechSheetBundle(
        val exerciseId: Long? = null,
        val title: String? = null,
        val guide: ExerciseTechniqueGuide? = null,
        val isLoading: Boolean = false,
        val error: String? = null
    )

    private data class ExtraActiveState(
        val elapsed: Int,
        val rest: Int,
        val prHits: List<LivePrHit>,
        val plates: PlateBreakdown?,
        val repMax: List<RepMaxRow>
    )
}
