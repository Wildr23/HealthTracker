package com.gymtracker.app.ui.today

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gymtracker.app.data.db.HealthEventEntity
import com.gymtracker.app.data.db.HealthEventType
import com.gymtracker.app.data.db.HealthJournalDao
import com.gymtracker.app.data.db.RoutineDao
import com.gymtracker.app.data.db.RoutineDayWithExercises
import com.gymtracker.app.data.db.RoutineWithDays
import com.gymtracker.app.data.db.WorkoutFull
import com.gymtracker.app.data.health.HcHrSample
import com.gymtracker.app.data.health.HcPermissionState
import com.gymtracker.app.data.health.HcTodaySummary
import com.gymtracker.app.data.health.HealthDataSource
import com.gymtracker.app.data.health.HealthSyncRepository
import com.gymtracker.app.data.health.WatchActivityRepository
import com.gymtracker.app.data.prefs.ScaleSourceMode
import com.gymtracker.app.data.prefs.UserPreferences
import com.gymtracker.app.data.prefs.UserPreferencesRepository
import com.gymtracker.app.data.repo.AiCoachRepository
import com.gymtracker.app.data.repo.DailyHrCacheEntry
import com.gymtracker.app.data.repo.DailyNutritionSummary
import com.gymtracker.app.data.repo.NutritionRepository
import com.gymtracker.app.data.repo.PreWorkoutBriefing
import com.gymtracker.app.data.repo.SupplementRepository
import com.gymtracker.app.data.repo.VitalsRepository
import com.gymtracker.app.data.repo.WorkoutMetricsRecomputer
import com.gymtracker.app.data.repo.WorkoutRepository
import com.gymtracker.app.data.scale.ScaleReadingSnapshot
import com.gymtracker.app.data.scale.ScaleReadingsRepository
import com.gymtracker.app.domain.CaffeineDose
import com.gymtracker.app.domain.CaffeineHalfLifeEngine
import com.gymtracker.app.domain.CaffeineSleepStatus
import com.gymtracker.app.domain.DailyEnergyBalance
import com.gymtracker.app.domain.DailyEnergyBalanceCalculator
import com.gymtracker.app.domain.DailyReadinessSnapshot
import com.gymtracker.app.domain.DayClockFlow
import com.gymtracker.app.domain.LiveDaytimeHrSample
import com.gymtracker.app.domain.ReadinessEngine
import com.gymtracker.app.domain.StackDayClock
import com.gymtracker.app.domain.SupplementScheduleEngine
import com.gymtracker.app.work.WorkoutTimerService
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject
import kotlin.math.roundToInt

data class TodaySleepPillState(
    val dateIso: String,
    val actualSleepMinutes: Int,
    val efficiencyPct: Int?,
    val deepPct: Int?
)

data class TodayUiState(
    val activeWorkout: WorkoutFull? = null,
    val lastWorkout: WorkoutFull? = null,
    val totalWorkoutCount: Int = 0,
    val routines: List<RoutineWithDays> = emptyList(),
    val pendingHcCount: Int = 0,
    val permissionState: HcPermissionState? = null,
    val todaySummary: HcTodaySummary? = null,
    val watchSourcePackage: String? = null,
    val dailyStepGoal: Int = 10000,
    val tookPreWorkout: Boolean = false,
    val recentPreWorkoutMinAgo: Long? = null,
    val stackTakenToday: Int = 0,
    val stackTotalToday: Int = 0,
    val nutritionConsumedKcal: Int = 0,
    val nutritionTargetKcal: Int = 2400,
    val nutritionConsumedProteinG: Double = 0.0,
    val nutritionTargetProteinG: Int = 180,
    val nutritionRemainingFatG: Double = 75.0,
    val nutritionRemainingCarbsG: Double = 250.0,
    val todayEnergyBalance: DailyEnergyBalance? = null,
    val caffeineBedtimeMg: Int = 0,
    val caffeineTotalTodayMg: Int = 0,
    val caffeineSleepStatus: CaffeineSleepStatus = CaffeineSleepStatus.SAFE,
    val bedtimeMinutesOfDay: Int = 0,
    val isRefreshingHc: Boolean = false,
    val latestSleepPill: TodaySleepPillState? = null,
    val readiness: DailyReadinessSnapshot? = null,
    val briefing: PreWorkoutBriefing? = null,
    val isGeneratingBriefing: Boolean = false,
    val briefingError: String? = null
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class TodayViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val workoutRepository: WorkoutRepository,
    routineDao: RoutineDao,
    private val healthDataSource: HealthDataSource,
    private val healthSyncRepository: HealthSyncRepository,
    private val watchActivityRepository: WatchActivityRepository,
    private val supplementRepository: SupplementRepository,
    private val vitalsRepository: VitalsRepository,
    private val healthJournalDao: HealthJournalDao,
    private val metricsRecomputer: WorkoutMetricsRecomputer,
    private val aiCoachRepository: AiCoachRepository,
    private val nutritionRepository: NutritionRepository,
    private val scaleReadingsRepository: ScaleReadingsRepository,
    private val prefsRepo: UserPreferencesRepository,
    private val dayClockFlow: DayClockFlow
) : ViewModel() {

    private val permState = MutableStateFlow<HcPermissionState?>(null)
    private val todaySummary = MutableStateFlow<HcTodaySummary?>(null)
    private val preWorkoutOverride = MutableStateFlow<Boolean?>(null)
    private val refreshing = MutableStateFlow(false)
    private val briefingFlow = MutableStateFlow<PreWorkoutBriefing?>(null)
    private val generatingBriefingFlow = MutableStateFlow(false)
    private val briefingErrorFlow = MutableStateFlow<String?>(null)
    private var lastHcSyncFinishedMs: Long = 0L

    private val stackSummaryFlow = dayClockFlow.logicalToday.flatMapLatest { logicalToday ->
        val (dayStart, _) = StackDayClock.windowForLogicalDate(logicalToday)
        combine(
            supplementRepository.observeAllActiveStack(),
            supplementRepository.observeLogsSince(dayStart.minusSeconds(24 * 3600L)),
            supplementRepository.observeRecentPreWorkoutLog(90L)
        ) { stack, logs, recentPre ->
            Triple(stack, logs, recentPre)
        }
    }

    private val briefingStateFlow = combine(
        briefingFlow,
        generatingBriefingFlow,
        briefingErrorFlow
    ) { br, loading, err -> Triple(br, loading, err) }

    private val liveHrFlow = combine(
        vitalsRepository.todayHrSamples,
        vitalsRepository.dailyHrByDate,
        vitalsRepository.todayHcWorkoutWindows,
        dayClockFlow.logicalToday.flatMapLatest { logicalToday ->
            nutritionRepository.observeDailySummary(logicalToday)
        },
        scaleReadingsRepository.latestReading
    ) { samples, dailyMap, hcWindows, nutritionSummary, latestScale ->
        LiveHrAndNutrition(samples, dailyMap, hcWindows, nutritionSummary, latestScale)
    }

    val uiState: StateFlow<TodayUiState> = combine(
        workoutRepository.observeActiveWorkout(),
        workoutRepository.observeCompletedWorkouts(),
        routineDao.observeRoutinesWithDays(),
        workoutRepository.observePendingHcCount(),
        combine(
            permState,
            todaySummary,
            preWorkoutOverride,
            refreshing,
            combine(
                prefsRepo.preferences,
                stackSummaryFlow,
                vitalsRepository.observeVitals(90),
                healthJournalDao.observeEvents(),
                combine(briefingStateFlow, liveHrFlow) { br, liveHr -> br to liveHr }
            ) { prefs, stackTriple, vitals90d, healthEvents, (brTriple, liveHrNut) ->
                VitalsAndPrefs(prefs, stackTriple, vitals90d, healthEvents, brTriple, liveHrNut)
            }
        ) { p, s, pw, r, vp ->
            ExtraBundle(p, s, pw, r, vp.prefs, vp.stackTriple, vp.vitals90d, vp.healthEvents, vp.briefingTriple, vp.liveHrAndNutrition)
        }
    ) { active, completed, routines, pending, extra ->
        val nonExcluded = completed.filter { !it.workout.excludedFromStats }
        val zone = ZoneId.systemDefault()
        val now = Instant.now()
        val today = LocalDate.now(zone)
        val todayStart = today.atStartOfDay(zone).toInstant()

        val latestSleepVital = extra.vitals90d.lastOrNull {
            it.deletedAt == null && (it.sleepMinutes != null || it.sleepStagesJson != null)
        }
        val todayHrList = extra.liveHrAndNutrition.todayHrSamples
        val dailyHrMap = extra.liveHrAndNutrition.dailyHrByDate
        val hcWorkoutWindows = extra.liveHrAndNutrition.hcWorkoutWindows
        val nutritionSummary = extra.liveHrAndNutrition.nutritionSummary
        val readinessSnap = ReadinessEngine.computeUnifiedReadiness(
            vitalsAsc = extra.vitals90d,
            healthEvents = extra.healthEvents,
            completedWorkouts = completed,
            todayHrSamples = todayHrList.map { LiveDaytimeHrSample(it.time, it.bpm) },
            dailyHrAvgByDate = dailyHrMap.mapValues { it.value.avgBpm },
            hcWorkoutWindowsToday = hcWorkoutWindows,
            today = today,
            zoneId = zone,
            now = now
        )
        val latestActSleep = latestSleepVital?.let {
            (it.sleepDeepMinutes ?: 0) + (it.sleepLightMinutes ?: 0) + (it.sleepRemMinutes ?: 0)
        } ?: 0

        val latestSleepPill = latestSleepVital?.let { v ->
            val mins = v.sleepMinutes ?: latestActSleep.takeIf { it > 0 } ?: return@let null
            val deepPct = if (latestActSleep > 0 && v.sleepDeepMinutes != null) {
                (v.sleepDeepMinutes * 100.0 / latestActSleep).roundToInt()
            } else null
            TodaySleepPillState(
                dateIso = v.date.toString(),
                actualSleepMinutes = mins,
                efficiencyPct = v.sleepEfficiencyPct?.roundToInt(),
                deepPct = deepPct
            )
        } ?: extra.s?.sleepMinutes?.takeIf { it > 0L }?.let { mins ->
            TodaySleepPillState(
                dateIso = today.toString(),
                actualSleepMinutes = mins.toInt(),
                efficiencyPct = null,
                deepPct = null
            )
        }

        val (allActiveStack, recentLogs, recentPreLog) = extra.stackTriple
        val stackLogicalToday = StackDayClock.logicalDateFor(now, zone)
        val (stackDayStart, stackDayEnd) = StackDayClock.windowForLogicalDate(stackLogicalToday, zone)
        val isWorkoutDayToday = (active != null && StackDayClock.logicalDateFor(active.workout.startedAt, zone) == stackLogicalToday) ||
            nonExcluded.any { StackDayClock.logicalDateFor(it.workout.startedAt, zone) == stackLogicalToday }
        val todayLogs = recentLogs.filter {
            it.deletedAt == null && !it.takenAt.isBefore(stackDayStart) && it.takenAt.isBefore(stackDayEnd)
        }
        val activeTodayDoses = allActiveStack
            .filter {
                it.item.notes != SupplementRepository.QUICK_CAFFEINE_TAG &&
                    it.schedules.any { s -> s.enabled && s.deletedAt == null } &&
                    SupplementScheduleEngine.isCycleActiveOnDate(it.item, stackLogicalToday)
            }
            .flatMap { sw ->
                SupplementScheduleEngine.matchTodayDoses(
                    sw = sw,
                    todayLogs = todayLogs,
                    logScheduleMap = extra.prefs.stackLogScheduleMap,
                    today = stackLogicalToday,
                    bedtimeMinutesOfDay = extra.prefs.bedtimeMinutesOfDay,
                    zoneId = zone,
                    isWorkoutDay = isWorkoutDayToday
                )
            }
        val stackTaken = activeTodayDoses.count { it.matchedLog != null }
        val stackTotal = activeTodayDoses.size

        val caffeineDoses = CaffeineHalfLifeEngine.buildUnifiedDoses(
            supplementLogs = recentLogs,
            supplementItems = allActiveStack.map { it.item },
            foodLogs = nutritionSummary.foodLogs.filter { it.caffeineMg > 0 },
            isUk = false
        )
        val cafAnalysis = CaffeineHalfLifeEngine.analyze(
            doses = caffeineDoses,
            now = now,
            bedtimeMinutesOfDay = extra.prefs.bedtimeMinutesOfDay,
            halfLifeHours = extra.prefs.caffeineHalfLifeHours,
            sleepThresholdMg = extra.prefs.caffeineSleepThresholdMg,
            zoneId = zone
        )

        val preMinAgo = recentPreLog?.let {
            Duration.between(it.takenAt, now).toMinutes().coerceAtLeast(0L)
        }
        val effectivePre = extra.pw ?: (recentPreLog != null)

        val cleanRoutines = routines.map { rwd ->
            rwd.copy(
                days = rwd.days
                    .filter { it.day.deletedAt == null }
                    .sortedBy { it.day.orderIndex }
                    .map { d -> d.copy(exercises = d.exercises.filter { it.dayExercise.deletedAt == null }.sortedBy { it.dayExercise.orderIndex }) }
            )
        }

        val bmrKcal = DailyEnergyBalanceCalculator.resolveDailyBmrKcal(
            latestScaleReading = extra.liveHrAndNutrition.latestScaleReading,
            prefs = extra.prefs,
            referenceDate = stackLogicalToday
        )
        val watchActiveKcal = if (stackLogicalToday == today) {
            extra.s?.activeKcal?.takeIf { it > 0.0 }
                ?: extra.vitals90d.lastOrNull { it.date == stackLogicalToday && it.deletedAt == null }?.activeKcal?.takeIf { it > 0.0 }
        } else {
            extra.vitals90d.lastOrNull { it.date == stackLogicalToday && it.deletedAt == null }?.activeKcal?.takeIf { it > 0.0 }
        }
        val todayGymDelta = DailyEnergyBalanceCalculator.smartGymDeltaByDate(nonExcluded, zone)[stackLogicalToday] ?: 0.0
        val todayEnergyBalance = DailyEnergyBalanceCalculator.calculate(
            date = stackLogicalToday,
            bmrKcal = bmrKcal,
            watchActiveKcal = watchActiveKcal,
            smartGymDeltaKcal = todayGymDelta,
            intakeKcal = nutritionSummary.totalKcal
        )

        TodayUiState(
            activeWorkout = active,
            lastWorkout = nonExcluded.firstOrNull(),
            totalWorkoutCount = nonExcluded.size,
            routines = cleanRoutines,
            pendingHcCount = pending,
            permissionState = extra.p,
            todaySummary = extra.s,
            watchSourcePackage = extra.prefs.watchSourcePackage,
            dailyStepGoal = extra.prefs.dailyStepGoal,
            tookPreWorkout = effectivePre,
            recentPreWorkoutMinAgo = preMinAgo,
            stackTakenToday = stackTaken,
            stackTotalToday = stackTotal,
            nutritionConsumedKcal = nutritionSummary.totalKcal.roundToInt(),
            nutritionTargetKcal = extra.prefs.targetKcal,
            nutritionConsumedProteinG = nutritionSummary.totalProteinG,
            nutritionTargetProteinG = extra.prefs.targetProteinG,
            nutritionRemainingFatG = (extra.prefs.targetFatG - nutritionSummary.totalFatG).coerceAtLeast(0.0),
            nutritionRemainingCarbsG = (extra.prefs.targetCarbsG - nutritionSummary.totalCarbsG).coerceAtLeast(0.0),
            todayEnergyBalance = todayEnergyBalance,
            caffeineBedtimeMg = cafAnalysis.projectedMgAtBedtime.roundToInt(),
            caffeineTotalTodayMg = cafAnalysis.totalTodayMg,
            caffeineSleepStatus = cafAnalysis.status,
            bedtimeMinutesOfDay = extra.prefs.bedtimeMinutesOfDay,
            isRefreshingHc = extra.r,
            latestSleepPill = latestSleepPill,
            readiness = readinessSnap,
            briefing = extra.briefingTriple.first,
            isGeneratingBriefing = extra.briefingTriple.second,
            briefingError = extra.briefingTriple.third
        )
    }.flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), TodayUiState())

    init {
        refreshHealth()
        viewModelScope.launch {
            runCatching {
                val p = prefsRepo.getOnce()
                if (!p.bwMetricsBackfillDone) {
                    metricsRecomputer.recomputeBodyweightAndHighRepWorkouts()
                    prefsRepo.setBwMetricsBackfillDone(true)
                }
            }
        }
    }

    fun refreshHealth() {
        if (refreshing.value) return
        viewModelScope.launch {
            refreshing.value = true
            runCatching {
                val p = healthDataSource.getPermissionState()
                permState.value = p
                if (p.coreReadGranted) {
                    todaySummary.value = healthSyncRepository.getTodaySummary()
                    runCatching { vitalsRepository.syncFromHealthConnect(14) }
                    runCatching { watchActivityRepository.syncLastDays(30) }
                    runCatching { healthSyncRepository.syncPendingWorkouts() }
                }
                if (p.scaleReadGranted && prefsRepo.getOnce().scaleSourceMode == ScaleSourceMode.HEALTH_CONNECT) {
                    runCatching { scaleReadingsRepository.importFromHealthConnect(30) }
                }
            }
            lastHcSyncFinishedMs = System.currentTimeMillis()
            refreshing.value = false
        }
    }

    fun refreshHealthOnResume() {
        dayClockFlow.refresh()
        if (refreshing.value || System.currentTimeMillis() - lastHcSyncFinishedMs < 5L * 60L * 1000L) return
        refreshHealth()
    }

    fun syncPendingNow() {
        viewModelScope.launch {
            refreshing.value = true
            runCatching {
                healthSyncRepository.syncPendingWorkouts()
                todaySummary.value = healthSyncRepository.getTodaySummary()
            }
            refreshing.value = false
        }
    }

    fun setPreWorkout(took: Boolean) {
        preWorkoutOverride.value = took
    }

    fun generatePreWorkoutBriefing(day: RoutineDayWithExercises?, isUk: Boolean) {
        if (generatingBriefingFlow.value) return
        viewModelScope.launch {
            generatingBriefingFlow.value = true
            briefingErrorFlow.value = null
            aiCoachRepository.generatePreWorkoutBriefing(day, isUk)
                .onSuccess { briefingFlow.value = it }
                .onFailure { err -> briefingErrorFlow.value = err.message ?: "Briefing failed" }
            generatingBriefingFlow.value = false
        }
    }

    fun dismissBriefing() {
        briefingFlow.value = null
        briefingErrorFlow.value = null
    }

    fun requiredPermissionsToRequest(): Set<String> {
        val state = permState.value
        val core = healthDataSource.requiredCorePermissions() + healthDataSource.scaleWritePermissions()
        return if (state != null) core + healthDataSource.optionalHistoryAndBgPermissions(state) else core
    }

    fun startWorkout(routineDayId: Long?, title: String?, onStarted: (Long) -> Unit) {
        viewModelScope.launch {
            val flag = uiState.value.tookPreWorkout
            val wId = workoutRepository.startWorkout(routineDayId, flag, title)
            preWorkoutOverride.value = null
            WorkoutTimerService.start(context, System.currentTimeMillis(), title ?: "Gym Workout")
            onStarted(wId)
        }
    }

    private data class LiveHrAndNutrition(
        val todayHrSamples: List<HcHrSample>,
        val dailyHrByDate: Map<LocalDate, DailyHrCacheEntry>,
        val hcWorkoutWindows: List<Pair<Instant, Instant>>,
        val nutritionSummary: DailyNutritionSummary,
        val latestScaleReading: ScaleReadingSnapshot?
    )

    private data class VitalsAndPrefs(
        val prefs: UserPreferences,
        val stackTriple: Triple<List<com.gymtracker.app.data.db.SupplementWithSchedules>, List<com.gymtracker.app.data.db.SupplementLogEntity>, com.gymtracker.app.data.db.SupplementLogEntity?>,
        val vitals90d: List<com.gymtracker.app.data.db.DailyVitalsEntity>,
        val healthEvents: List<HealthEventEntity>,
        val briefingTriple: Triple<PreWorkoutBriefing?, Boolean, String?>,
        val liveHrAndNutrition: LiveHrAndNutrition
    )

    private data class ExtraBundle(
        val p: HcPermissionState?,
        val s: HcTodaySummary?,
        val pw: Boolean?,
        val r: Boolean,
        val prefs: UserPreferences,
        val stackTriple: Triple<List<com.gymtracker.app.data.db.SupplementWithSchedules>, List<com.gymtracker.app.data.db.SupplementLogEntity>, com.gymtracker.app.data.db.SupplementLogEntity?>,
        val vitals90d: List<com.gymtracker.app.data.db.DailyVitalsEntity>,
        val healthEvents: List<HealthEventEntity>,
        val briefingTriple: Triple<PreWorkoutBriefing?, Boolean, String?>,
        val liveHrAndNutrition: LiveHrAndNutrition
    )
}
