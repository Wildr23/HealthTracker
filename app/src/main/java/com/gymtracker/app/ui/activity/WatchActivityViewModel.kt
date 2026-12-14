package com.gymtracker.app.ui.activity

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gymtracker.app.data.db.DailyVitalsEntity
import com.gymtracker.app.data.db.WorkoutDao
import com.gymtracker.app.data.db.WorkoutFull
import com.gymtracker.app.data.health.CachedDailyActivity
import com.gymtracker.app.data.health.CachedWatchActivity
import com.gymtracker.app.data.health.HcPermissionState
import com.gymtracker.app.data.health.HealthDataSource
import com.gymtracker.app.data.health.WatchActivityRepository
import com.gymtracker.app.data.prefs.UserPreferences
import com.gymtracker.app.data.prefs.UserPreferencesRepository
import com.gymtracker.app.data.repo.NutritionRepository
import com.gymtracker.app.data.repo.VitalsRepository
import com.gymtracker.app.data.scale.ScaleReadingSnapshot
import com.gymtracker.app.data.scale.ScaleReadingsRepository
import com.gymtracker.app.domain.DailyEnergyBalance
import com.gymtracker.app.domain.DailyEnergyBalanceCalculator
import com.gymtracker.app.domain.EnergyBalancePeriodSummary
import com.gymtracker.app.domain.StackDayClock
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject

enum class WatchActivityFilter {
    ALL,
    WALK,
    RUN,
    BIKE,
    OTHER
}

data class WatchActivityUiState(
    val dailyBalances: List<DailyEnergyBalance> = emptyList(),
    val periodSummary: EnergyBalancePeriodSummary = EnergyBalancePeriodSummary(0, 0, null, 0),
    val activities: List<CachedWatchActivity> = emptyList(),
    val selectedDays: Int = 14,
    val filter: WatchActivityFilter = WatchActivityFilter.ALL,
    val isSyncing: Boolean = false,
    val lastSyncedEpochSec: Long = 0L,
    val permissionState: HcPermissionState? = null
)

@HiltViewModel
class WatchActivityViewModel @Inject constructor(
    private val watchActivityRepository: WatchActivityRepository,
    private val healthDataSource: HealthDataSource,
    private val prefsRepo: UserPreferencesRepository,
    private val vitalsRepository: VitalsRepository,
    private val scaleReadingsRepository: ScaleReadingsRepository,
    private val workoutDao: WorkoutDao,
    private val nutritionRepository: NutritionRepository
) : ViewModel() {

    private val selectedDays = MutableStateFlow(14)
    private val filter = MutableStateFlow(WatchActivityFilter.ALL)
    private val syncing = MutableStateFlow(false)
    private val permState = MutableStateFlow<HcPermissionState?>(null)

    private val energyInputsFlow = combine(
        vitalsRepository.observeVitals(35),
        scaleReadingsRepository.readingsByDate,
        workoutDao.observeCompletedWorkoutsFull(),
        nutritionRepository.observeDailyIntakeByDate(30),
        prefsRepo.preferences
    ) { vitals, scaleReadings, workouts, intakeByDate, prefs ->
        EnergyInputs(vitals, scaleReadings, workouts, intakeByDate, prefs)
    }

    private val filterFlow = combine(selectedDays, filter, syncing, permState) { d, f, s, p ->
        FilterBundle(d, f, s, p)
    }

    val uiState: StateFlow<WatchActivityUiState> = combine(
        watchActivityRepository.dailyHistory,
        watchActivityRepository.watchActivities,
        watchActivityRepository.lastSyncedEpochSec,
        energyInputsFlow,
        filterFlow
    ) { dailyWatch, sessions, lastSync, energyInputs, fb ->
        val zone = ZoneId.systemDefault()
        val today = StackDayClock.logicalToday(zoneId = zone)
        val safeDays = fb.d.coerceIn(7, 30)
        val startDate = today.minusDays((safeDays - 1).toLong())

        val watchByDate = dailyWatch.mapNotNull { item ->
            runCatching { LocalDate.parse(item.dateIso) to item }.getOrNull()
        }.toMap()
        val vitalsByDate = energyInputs.vitals
            .filter { it.deletedAt == null }
            .associateBy { it.date }
        val gymDeltaByDate = DailyEnergyBalanceCalculator.smartGymDeltaByDate(energyInputs.workouts, zone)

        val balances = (0 until safeDays).map { offset ->
            val d = startDate.plusDays(offset.toLong())
            val bmrKcal = DailyEnergyBalanceCalculator.resolveBmrKcalForDate(
                date = d,
                scaleReadingsByDate = energyInputs.scaleReadings,
                prefs = energyInputs.prefs
            )
            val watchActive = watchByDate[d]?.activeKcal?.takeIf { it > 0.0 }
                ?: vitalsByDate[d]?.activeKcal?.takeIf { it > 0.0 }
            val gymDelta = gymDeltaByDate[d] ?: 0.0
            val intake = energyInputs.intakeByDate[d] ?: 0.0

            DailyEnergyBalanceCalculator.calculate(
                date = d,
                bmrKcal = bmrKcal,
                watchActiveKcal = watchActive,
                smartGymDeltaKcal = gymDelta,
                intakeKcal = intake
            )
        }

        val periodSummary = DailyEnergyBalanceCalculator.summarizePeriod(balances)

        val filteredSessions = sessions.filter { s ->
            when (fb.f) {
                WatchActivityFilter.ALL -> true
                WatchActivityFilter.WALK -> s.exerciseTypeName in setOf("WALKING", "HIKING")
                WatchActivityFilter.RUN -> s.exerciseTypeName in setOf("RUNNING", "RUNNING_TREADMILL")
                WatchActivityFilter.BIKE -> s.exerciseTypeName in setOf("BIKING", "BIKING_STATIONARY")
                WatchActivityFilter.OTHER -> s.exerciseTypeName !in setOf(
                    "WALKING", "HIKING", "RUNNING", "RUNNING_TREADMILL", "BIKING", "BIKING_STATIONARY"
                )
            }
        }

        WatchActivityUiState(
            dailyBalances = balances,
            periodSummary = periodSummary,
            activities = filteredSessions,
            selectedDays = safeDays,
            filter = fb.f,
            isSyncing = fb.s,
            lastSyncedEpochSec = lastSync,
            permissionState = fb.p
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), WatchActivityUiState())

    init {
        refresh()
    }

    fun refresh() {
        viewModelScope.launch {
            syncing.value = true
            runCatching {
                val p = healthDataSource.getPermissionState()
                permState.value = p
                if (p.coreReadGranted) {
                    watchActivityRepository.syncLastDays(30)
                    runCatching { vitalsRepository.syncFromHealthConnect(30) }
                }
            }
            syncing.value = false
        }
    }

    fun selectDays(days: Int) {
        selectedDays.value = days
    }

    fun selectFilter(f: WatchActivityFilter) {
        filter.value = f
    }

    private data class EnergyInputs(
        val vitals: List<DailyVitalsEntity>,
        val scaleReadings: Map<LocalDate, ScaleReadingSnapshot>,
        val workouts: List<WorkoutFull>,
        val intakeByDate: Map<LocalDate, Double>,
        val prefs: UserPreferences
    )

    private data class FilterBundle(
        val d: Int,
        val f: WatchActivityFilter,
        val s: Boolean,
        val p: HcPermissionState?
    )
}
