package com.gymtracker.app.ui.gym

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gymtracker.app.data.db.BodyWeightDao
import com.gymtracker.app.data.db.BodyWeightEntity
import com.gymtracker.app.data.db.CalorieTier
import com.gymtracker.app.data.db.ExerciseDao
import com.gymtracker.app.data.db.ExerciseEntity
import com.gymtracker.app.data.db.ExerciseType
import com.gymtracker.app.data.db.Muscle
import com.gymtracker.app.data.db.RoutineDao
import com.gymtracker.app.data.db.RoutineWithDays
import com.gymtracker.app.data.db.SetType
import com.gymtracker.app.data.db.WorkoutFull
import com.gymtracker.app.data.health.HealthSyncRepository
import com.gymtracker.app.data.prefs.ExerciseGoalConfig
import com.gymtracker.app.data.prefs.UserPreferences
import com.gymtracker.app.data.prefs.UserPreferencesRepository
import com.gymtracker.app.data.repo.RoutineBuilderRepository
import com.gymtracker.app.data.repo.SupplementRepository
import com.gymtracker.app.data.repo.WorkoutRepository
import com.gymtracker.app.domain.EffectiveLoadCalculator
import com.gymtracker.app.domain.ExerciseGoalEngine
import com.gymtracker.app.domain.MuscleRecoveryEngine
import com.gymtracker.app.domain.MuscleRecoverySnapshot
import com.gymtracker.app.domain.OneRmEngine
import com.gymtracker.app.domain.RecoveryMuscleGroup
import com.gymtracker.app.ui.components.MuscleCategoryGroup
import com.gymtracker.app.ui.gym.goals.ExerciseGoalCardUi
import com.gymtracker.app.work.WorkoutTimerService
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters
import javax.inject.Inject
import kotlin.math.roundToInt

sealed interface HistoryListItem {
    data class MonthHeader(val yearMonth: YearMonth) : HistoryListItem
    data class BreakSeparator(val months: Int, val days: Long) : HistoryListItem
    data class WorkoutRow(val workout: WorkoutFull) : HistoryListItem
}

data class ExerciseCatalogItem(
    val exercise: ExerciseEntity,
    val usageCount: Int,
    val bestE1rmKg: Double?
)

data class Big3Summary(
    val benchKg: Double?,
    val squatKg: Double?,
    val deadliftKg: Double?
) {
    val totalKg: Double?
        get() = if (benchKg != null && squatKg != null && deadliftKg != null) {
            OneRmEngine.roundToTwoDecimals(benchKg + squatKg + deadliftKg)
        } else null
}

data class WeeklyKpiSummary(
    val volumeKg: Double = 0.0,
    val volumeDeltaPercent: Int? = null,
    val workoutMinutes: Int = 0,
    val timeDeltaPercent: Int? = null,
    val totalSessions: Int = 0,
    val currentWeekStreak: Int = 0
)

data class GymUiState(
    val historyItems: List<HistoryListItem> = emptyList(),
    val workoutsByDate: Map<LocalDate, List<WorkoutFull>> = emptyMap(),
    val weeklyKpis: WeeklyKpiSummary = WeeklyKpiSummary(),
    val routines: List<RoutineWithDays> = emptyList(),
    val selectedRoutineId: Long? = null,
    val lastDoneByDayId: Map<Long, LocalDate> = emptyMap(),
    val dayReadinessByDayId: Map<Long, Int> = emptyMap(),
    val recovery: MuscleRecoverySnapshot? = null,
    val selectedRoutineDayId: Long? = null,
    val exercises: List<ExerciseCatalogItem> = emptyList(),
    val allCatalogExercises: List<ExerciseEntity> = emptyList(),
    val selectedCategory: MuscleCategoryGroup? = null,
    val big3: Big3Summary = Big3Summary(null, null, null),
    val searchQuery: String = "",
    val showExternalCardio: Boolean = false,
    val isRefreshingPending: Boolean = false,
    val goalCards: List<ExerciseGoalCardUi> = emptyList(),
    val goalConfigsBySlug: Map<String, ExerciseGoalConfig> = emptyMap(),
    val bestE1rmByExerciseId: Map<Long, Double> = emptyMap(),
    val maxWeightByExerciseId: Map<Long, Double> = emptyMap()
)

@HiltViewModel
class GymViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val workoutRepository: WorkoutRepository,
    private val healthSyncRepository: HealthSyncRepository,
    private val routineBuilderRepository: RoutineBuilderRepository,
    private val supplementRepository: SupplementRepository,
    exerciseDao: ExerciseDao,
    routineDao: RoutineDao,
    bodyWeightDao: BodyWeightDao,
    private val prefsRepo: UserPreferencesRepository
) : ViewModel() {

    private val searchQuery = MutableStateFlow("")
    private val selectedCategory = MutableStateFlow<MuscleCategoryGroup?>(null)
    private val selectedRoutineId = MutableStateFlow<Long?>(null)
    private val selectedRoutineDayId = MutableStateFlow<Long?>(null)
    private val refreshingPending = MutableStateFlow(false)

    private val domainStateFlow = combine(
        workoutRepository.observeCompletedWorkouts(),
        routineDao.observeRoutinesWithDays(),
        exerciseDao.observeAll(),
        exerciseDao.observeUsageCounts(),
        combine(
            prefsRepo.preferences,
            bodyWeightDao.observeAll(),
            selectedRoutineId,
            selectedRoutineDayId,
            refreshingPending
        ) { p, bws, rId, dayId, r ->
            FilterParams(p, bws, "", null, rId, dayId, r)
        }
    ) { workouts, routines, catalog, usageCounts, params ->
        val zone = ZoneId.systemDefault()
        val cleanRoutines = routines.map { rwd ->
            rwd.copy(
                days = rwd.days
                    .filter { it.day.deletedAt == null }
                    .sortedBy { it.day.orderIndex }
                    .map { d ->
                        d.copy(
                            exercises = d.exercises
                                .filter { it.dayExercise.deletedAt == null }
                                .sortedBy { it.dayExercise.orderIndex }
                        )
                    }
            )
        }
        val activeRoutine = cleanRoutines.firstOrNull { it.routine.id == params.selectedRoutineId }
            ?: cleanRoutines.firstOrNull()

        val nonExcluded = workouts.filter { !it.workout.excludedFromStats }
        val filteredWorkouts = workouts.filter { wf ->
            params.prefs.showExternalCardioInHistory || !wf.workout.excludedFromStats
        }

        val injuredMap = params.prefs.injuredMuscles.mapNotNull { (k, iso) ->
            val grp = runCatching { RecoveryMuscleGroup.valueOf(k) }.getOrNull() ?: return@mapNotNull null
            val date = runCatching { LocalDate.parse(iso) }.getOrNull() ?: LocalDate.now()
            grp to date
        }.toMap()
        val canonicalBw = com.gymtracker.app.domain.CanonicalBodyWeightResolver.resolveLatestKg(
            bodyWeights = params.bodyWeights,
            fallbackKg = params.prefs.defaultBodyWeightKg
        )
        val recSnapshot = MuscleRecoveryEngine.computeRecoveryState(
            completedWorkouts = nonExcluded,
            now = Instant.now(),
            injuredMuscles = injuredMap,
            formula = params.prefs.preferredFormula,
            bodyweightKg = canonicalBw
        )

        val historyItems = buildHistoryItems(filteredWorkouts, zone)
        val workoutsByDate = nonExcluded.groupBy { it.workout.startedAt.atZone(zone).toLocalDate() }
        val weeklyKpis = computeWeeklyKpis(nonExcluded, zone)

        val lastDoneByDayId = mutableMapOf<Long, LocalDate>()
        for (wf in nonExcluded) {
            val dId = wf.workout.routineDayId ?: continue
            val d = wf.workout.startedAt.atZone(zone).toLocalDate()
            val cur = lastDoneByDayId[dId]
            if (cur == null || d.isAfter(cur)) {
                lastDoneByDayId[dId] = d
            }
        }

        val allDays = activeRoutine?.days.orEmpty()
        val resolvedSelectedDayId = params.selectedDayId?.takeIf { id -> allDays.any { it.day.id == id } }
            ?: allDays.firstOrNull { it.day.name.equals("full body", ignoreCase = true) }?.day?.id
            ?: allDays.firstOrNull()?.day?.id

        val bestE1rmByExId = mutableMapOf<Long, Double>()
        val maxWeightByExId = mutableMapOf<Long, Double>()
        for (wf in nonExcluded) {
            val wDate = wf.workout.startedAt.atZone(zone).toLocalDate()
            val bw = EffectiveLoadCalculator.resolveBodyWeightForDate(wDate, params.bodyWeights, params.prefs.defaultBodyWeightKg)
            for (we in wf.exercises) {
                if (we.exercise.type == ExerciseType.CARDIO) continue
                val workSets = we.sets.filter {
                    com.gymtracker.app.domain.WorkoutSetFilter.isCompletedForStats(wf.workout, it) &&
                        it.setType != SetType.WARMUP &&
                        (it.reps ?: 0) in 1..OneRmEngine.MAX_REPS
                }
                if (workSets.isEmpty()) continue
                val best = workSets.mapNotNull {
                    val effW = EffectiveLoadCalculator.effectiveWeightKg(we.exercise.type, it.weightKg, bw)
                    if (effW <= 0.0) null else OneRmEngine.calculate(effW, it.reps!!, params.prefs.preferredFormula, it.rpe)?.e1rmKg
                }.maxOrNull()
                val maxW = workSets.maxOfOrNull {
                    EffectiveLoadCalculator.effectiveWeightKg(we.exercise.type, it.weightKg, bw)
                }
                if (best != null && best > (bestE1rmByExId[we.exercise.id] ?: 0.0)) {
                    bestE1rmByExId[we.exercise.id] = best
                }
                if (maxW != null && maxW > (maxWeightByExId[we.exercise.id] ?: 0.0)) {
                    maxWeightByExId[we.exercise.id] = maxW
                }
            }
        }

        val migratedGoalConfigs = ExerciseGoalEngine.migrateLegacyGoals(
            legacyGoalsById = params.prefs.exerciseGoalsKg,
            existingConfigsBySlug = params.prefs.exerciseGoalConfigs,
            exercises = catalog,
            priorityExerciseId = params.prefs.trainingCycleConfig.priorityExerciseId
        )
        val exBySlug = catalog.associateBy { it.slug }
        val today = LocalDate.now(zone)
        val goalCards = migratedGoalConfigs.values.mapNotNull { cfg ->
            val ex = exBySlug[cfg.exerciseSlug] ?: return@mapNotNull null
            val prog = ExerciseGoalEngine.computeProgress(
                config = cfg,
                currentWeightKg = bestE1rmByExId[ex.id],
                exerciseId = ex.id,
                today = today
            )
            ExerciseGoalCardUi(
                exercise = ex,
                progress = prog,
                currentMaxWeightKg = maxWeightByExId[ex.id]
            )
        }.sortedWith(
            compareByDescending<ExerciseGoalCardUi> { it.progress.config.isPriorityLift }
                .thenBy { it.progress.isAchieved }
                .thenByDescending { it.progress.progressPercent }
        )

        val countMap = usageCounts.associate { it.exerciseId to it.cnt }
        val allExerciseItems = catalog
            .map { ex ->
                ExerciseCatalogItem(
                    exercise = ex,
                    usageCount = countMap[ex.id] ?: 0,
                    bestE1rmKg = bestE1rmByExId[ex.id]
                )
            }
            .sortedWith(compareByDescending<ExerciseCatalogItem> { it.usageCount }.thenBy { it.exercise.nameEn })

        val benchId = catalog.firstOrNull { it.jefitEid == 2 }?.id
        val squatId = catalog.firstOrNull { it.jefitEid == 12 }?.id
        val deadliftId = catalog.firstOrNull { it.jefitEid == 93 }?.id

        GymUiState(
            historyItems = historyItems,
            workoutsByDate = workoutsByDate,
            weeklyKpis = weeklyKpis,
            routines = cleanRoutines,
            selectedRoutineId = activeRoutine?.routine?.id,
            lastDoneByDayId = lastDoneByDayId,
            dayReadinessByDayId = cleanRoutines.flatMap { it.days }.associate {
                it.day.id to MuscleRecoveryEngine.readinessForRoutineDay(it, recSnapshot)
            },
            recovery = recSnapshot,
            selectedRoutineDayId = resolvedSelectedDayId,
            exercises = allExerciseItems,
            allCatalogExercises = catalog,
            selectedCategory = null,
            big3 = Big3Summary(
                benchKg = benchId?.let { bestE1rmByExId[it] },
                squatKg = squatId?.let { bestE1rmByExId[it] },
                deadliftKg = deadliftId?.let { bestE1rmByExId[it] }
            ),
            searchQuery = "",
            showExternalCardio = params.prefs.showExternalCardioInHistory,
            isRefreshingPending = params.refreshing,
            goalCards = goalCards,
            goalConfigsBySlug = migratedGoalConfigs,
            bestE1rmByExerciseId = bestE1rmByExId,
            maxWeightByExerciseId = maxWeightByExId
        )
    }.flowOn(Dispatchers.Default)

    val uiState: StateFlow<GymUiState> = combine(
        domainStateFlow,
        searchQuery,
        selectedCategory
    ) { domain, query, cat ->
        val q = query.trim().lowercase()
        val filtered = if (q.isBlank() && (cat == null || cat == MuscleCategoryGroup.ALL)) {
            domain.exercises
        } else {
            domain.exercises.filter { item ->
                val ex = item.exercise
                val matchesSearch = q.isBlank() || ex.nameEn.lowercase().contains(q) || ex.nameUk.lowercase().contains(q)
                val matchesCat = cat == null || cat == MuscleCategoryGroup.ALL || ex.primaryMuscle in cat.muscles
                matchesSearch && matchesCat
            }
        }
        domain.copy(
            exercises = filtered,
            selectedCategory = cat,
            searchQuery = query
        )
    }.flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), GymUiState())

    fun selectRoutine(routineId: Long) {
        selectedRoutineId.value = routineId
        selectedRoutineDayId.value = null
    }

    fun createRoutine(name: String, initialDayName: String) {
        viewModelScope.launch {
            runCatching {
                val rId = routineBuilderRepository.createRoutine(name, initialDayName)
                selectedRoutineId.value = rId
                selectedRoutineDayId.value = null
            }
        }
    }

    fun renameRoutine(routineId: Long, newName: String) {
        viewModelScope.launch { routineBuilderRepository.renameRoutine(routineId, newName) }
    }

    fun deleteRoutine(routineId: Long) {
        viewModelScope.launch {
            routineBuilderRepository.deleteRoutine(routineId)
            if (selectedRoutineId.value == routineId) selectedRoutineId.value = null
        }
    }

    fun addRoutineDay(routineId: Long, name: String) {
        viewModelScope.launch {
            runCatching {
                val dayId = routineBuilderRepository.addDayToRoutine(routineId, name)
                selectedRoutineDayId.value = dayId
            }
        }
    }

    fun renameRoutineDay(dayId: Long, newName: String) {
        viewModelScope.launch { routineBuilderRepository.renameRoutineDay(dayId, newName) }
    }

    fun moveRoutineDay(routineId: Long, dayId: Long, delta: Int) {
        viewModelScope.launch { routineBuilderRepository.moveRoutineDay(routineId, dayId, delta) }
    }

    fun deleteRoutineDay(dayId: Long) {
        viewModelScope.launch { routineBuilderRepository.deleteRoutineDay(dayId) }
    }

    fun addExerciseToDay(dayId: Long, exerciseId: Long, targetSets: Int, targetReps: String?, restSec: Int?) {
        viewModelScope.launch {
            routineBuilderRepository.addExerciseToDay(dayId, exerciseId, targetSets, targetReps, restSec)
        }
    }

    fun updateDayExercise(dayExerciseId: Long, targetSets: Int, targetReps: String?, restSec: Int?) {
        viewModelScope.launch {
            routineBuilderRepository.updateDayExercise(dayExerciseId, targetSets, targetReps, restSec)
        }
    }

    fun moveDayExercise(dayId: Long, dayExerciseId: Long, delta: Int) {
        viewModelScope.launch { routineBuilderRepository.moveDayExercise(dayId, dayExerciseId, delta) }
    }

    fun toggleSupersetWithNext(dayId: Long, dayExerciseId: Long) {
        viewModelScope.launch { routineBuilderRepository.toggleSupersetWithNext(dayId, dayExerciseId) }
    }

    fun removeExerciseFromDay(dayId: Long, dayExerciseId: Long) {
        viewModelScope.launch { routineBuilderRepository.removeExerciseFromDay(dayId, dayExerciseId) }
    }

    fun createCustomExercise(
        nameEn: String,
        nameUk: String,
        type: ExerciseType,
        primaryMuscle: Muscle,
        secondaryMuscles: List<Muscle>,
        calorieTier: CalorieTier
    ) {
        viewModelScope.launch {
            runCatching {
                routineBuilderRepository.createCustomExercise(
                    nameEn = nameEn,
                    nameUk = nameUk,
                    type = type,
                    primaryMuscle = primaryMuscle,
                    secondaryMuscles = secondaryMuscles,
                    calorieTier = calorieTier
                )
            }
        }
    }

    fun updateCustomExercise(
        exerciseId: Long,
        nameEn: String,
        nameUk: String,
        type: ExerciseType,
        primaryMuscle: Muscle,
        secondaryMuscles: List<Muscle>,
        calorieTier: CalorieTier
    ) {
        viewModelScope.launch {
            runCatching {
                routineBuilderRepository.updateCustomExercise(
                    exerciseId = exerciseId,
                    nameEn = nameEn,
                    nameUk = nameUk,
                    type = type,
                    primaryMuscle = primaryMuscle,
                    secondaryMuscles = secondaryMuscles,
                    calorieTier = calorieTier
                )
            }
        }
    }

    fun archiveCustomExercise(exerciseId: Long) {
        viewModelScope.launch {
            runCatching { routineBuilderRepository.archiveCustomExercise(exerciseId) }
        }
    }

    fun setSearchQuery(q: String) {
        searchQuery.value = q
    }

    fun selectCategory(cat: MuscleCategoryGroup?) {
        selectedCategory.value = cat
    }

    fun selectRoutineDay(dayId: Long) {
        selectedRoutineDayId.value = dayId
    }

    fun setShowExternalCardio(show: Boolean) {
        viewModelScope.launch { prefsRepo.setShowExternalCardio(show) }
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

    fun refreshPendingHc() {
        viewModelScope.launch {
            refreshingPending.value = true
            runCatching { healthSyncRepository.syncPendingWorkouts() }
            refreshingPending.value = false
        }
    }

    fun startRoutineDay(routineDayId: Long, dayName: String, onStarted: (Long) -> Unit) {
        viewModelScope.launch {
            val recentPre = runCatching { supplementRepository.observeRecentPreWorkoutLog(90L).firstOrNull() }.getOrNull()
            val wId = workoutRepository.startWorkout(routineDayId, tookPreWorkout = recentPre != null, customTitle = dayName)
            WorkoutTimerService.start(context, System.currentTimeMillis(), dayName)
            onStarted(wId)
        }
    }

    private fun computeWeeklyKpis(workouts: List<WorkoutFull>, zone: ZoneId): WeeklyKpiSummary {
        val today = LocalDate.now(zone)
        val thisWeekStart = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
        val prevWeekStart = thisWeekStart.minusWeeks(1)

        var thisVol = 0.0
        var prevVol = 0.0
        var thisSec = 0
        var prevSec = 0
        val weeksWithWorkouts = mutableSetOf<LocalDate>()

        for (wf in workouts) {
            val d = wf.workout.startedAt.atZone(zone).toLocalDate()
            weeksWithWorkouts += d.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
            val vol = wf.metrics?.volumeKg ?: 0.0
            val dur = wf.metrics?.durationSec ?: 0
            when {
                !d.isBefore(thisWeekStart) -> {
                    thisVol += vol
                    thisSec += dur
                }
                !d.isBefore(prevWeekStart) && d.isBefore(thisWeekStart) -> {
                    prevVol += vol
                    prevSec += dur
                }
            }
        }

        val volDelta = if (prevVol > 0.0) (((thisVol - prevVol) / prevVol) * 100.0).roundToInt() else null
        val timeDelta = if (prevSec > 0) (((thisSec - prevSec).toDouble() / prevSec.toDouble()) * 100.0).roundToInt() else null

        var streak = 0
        var probe = if (thisWeekStart in weeksWithWorkouts) thisWeekStart else prevWeekStart
        while (probe in weeksWithWorkouts) {
            streak++
            probe = probe.minusWeeks(1)
        }

        return WeeklyKpiSummary(
            volumeKg = thisVol,
            volumeDeltaPercent = volDelta,
            workoutMinutes = (thisSec / 60),
            timeDeltaPercent = timeDelta,
            totalSessions = workouts.size,
            currentWeekStreak = streak
        )
    }

    private fun buildHistoryItems(sortedDesc: List<WorkoutFull>, zone: ZoneId): List<HistoryListItem> {
        val result = mutableListOf<HistoryListItem>()
        var currentMonth: YearMonth? = null
        var prevDate: LocalDate? = null

        for (wf in sortedDesc) {
            val date = wf.workout.startedAt.atZone(zone).toLocalDate()
            if (prevDate != null) {
                val gapDays = ChronoUnit.DAYS.between(date, prevDate)
                if (gapDays > 60L) {
                    result += HistoryListItem.BreakSeparator(
                        months = (gapDays / 30L).toInt().coerceAtLeast(2),
                        days = gapDays
                    )
                }
            }
            val ym = YearMonth.from(date)
            if (ym != currentMonth) {
                currentMonth = ym
                result += HistoryListItem.MonthHeader(ym)
            }
            result += HistoryListItem.WorkoutRow(wf)
            prevDate = date
        }
        return result
    }

    private data class FilterParams(
        val prefs: UserPreferences,
        val bodyWeights: List<BodyWeightEntity>,
        val query: String,
        val selectedCategory: MuscleCategoryGroup?,
        val selectedRoutineId: Long?,
        val selectedDayId: Long?,
        val refreshing: Boolean
    )
}
