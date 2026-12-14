package com.gymtracker.app.ui.recovery

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gymtracker.app.data.db.BodyWeightDao
import com.gymtracker.app.data.health.HealthDataSource
import com.gymtracker.app.data.health.HealthSyncRepository
import com.gymtracker.app.data.prefs.UserPreferencesRepository
import com.gymtracker.app.data.repo.HealthJournalRepository
import com.gymtracker.app.data.repo.VitalsRepository
import com.gymtracker.app.data.repo.WorkoutRepository
import com.gymtracker.app.data.scale.ScaleReadingsRepository
import com.gymtracker.app.domain.CanonicalBodyWeightResolver
import com.gymtracker.app.domain.MuscleRecoveryEngine
import com.gymtracker.app.domain.MuscleRecoverySnapshot
import com.gymtracker.app.domain.RecoveryMuscleGroup
import com.gymtracker.app.domain.toRecoveryGroups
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

data class MuscleRecoveryUiState(
    val snapshot: MuscleRecoverySnapshot = MuscleRecoverySnapshot(
        items = emptyList(),
        muscleFreshnessMap = emptyMap(),
        muscleFatigueMap = emptyMap(),
        injuredMuscleSet = emptySet(),
        overallReadinessPercent = 100,
        sleepImpact = com.gymtracker.app.domain.RecoverySleepImpact.UNKNOWN
    ),
    val sleepMinutesLastNight: Int? = null,
    val painDerivedInjuredGroups: Set<RecoveryMuscleGroup> = emptySet(),
    val manualInjuredGroups: Set<RecoveryMuscleGroup> = emptySet()
)

@HiltViewModel
class MuscleRecoveryViewModel @Inject constructor(
    workoutRepository: WorkoutRepository,
    private val prefsRepo: UserPreferencesRepository,
    private val healthDataSource: HealthDataSource,
    private val healthSyncRepository: HealthSyncRepository,
    vitalsRepository: VitalsRepository,
    healthJournalRepository: HealthJournalRepository,
    bodyWeightDao: BodyWeightDao,
    scaleReadingsRepository: ScaleReadingsRepository
) : ViewModel() {

    private val sleepMinutesFlow = MutableStateFlow<Int?>(null)

    private val weightFlow = combine(
        bodyWeightDao.observeAll(),
        scaleReadingsRepository.readingsByDate
    ) { bws, scaleMap -> bws to scaleMap }

    val uiState: StateFlow<MuscleRecoveryUiState> = combine(
        workoutRepository.observeCompletedWorkouts(),
        prefsRepo.preferences,
        sleepMinutesFlow,
        combine(
            vitalsRepository.observeVitals(7),
            healthJournalRepository.observeActivePainLogs(72),
            weightFlow
        ) { vitals7d, activePain, (bws, scaleMap) -> Triple(vitals7d, activePain, bws to scaleMap) }
    ) { completed, prefs, sleepMin, (vitals7d, activePain, weightPair) ->
        val (bws, scaleMap) = weightPair
        val manualMap = prefs.injuredMuscles.mapNotNull { (k, iso) ->
            val grp = runCatching { RecoveryMuscleGroup.valueOf(k) }.getOrNull() ?: return@mapNotNull null
            val date = runCatching { LocalDate.parse(iso) }.getOrNull() ?: LocalDate.now()
            grp to date
        }.toMap()
        val injuredMap = manualMap.toMutableMap()
        val painGroups = mutableSetOf<RecoveryMuscleGroup>()

        for (p in activePain) {
            if (p.painLevel1To10 >= 5) {
                val pDate = p.loggedAt.atZone(java.time.ZoneId.systemDefault()).toLocalDate()
                for (grp in p.bodyZone.toRecoveryGroups()) {
                    painGroups += grp
                    injuredMap.putIfAbsent(grp, pDate)
                }
            }
        }

        val latestVital = vitals7d.lastOrNull { it.sleepMinutes != null || it.sleepStagesJson != null }
        val latestVitalsSleep = latestVital?.sleepMinutes
        val effectiveSleep = sleepMin ?: latestVitalsSleep
        val latestActSleep = latestVital?.let {
            (it.sleepDeepMinutes ?: 0) + (it.sleepLightMinutes ?: 0) + (it.sleepRemMinutes ?: 0)
        } ?: 0
        val latestRestPct = if (latestActSleep > 0 && latestVital?.sleepDeepMinutes != null && latestVital.sleepRemMinutes != null) {
            (latestVital.sleepDeepMinutes + latestVital.sleepRemMinutes) * 100.0 / latestActSleep
        } else null

        val canonicalBw = CanonicalBodyWeightResolver.resolveLatestKg(
            bodyWeights = bws,
            scaleReadingsByDate = scaleMap,
            fallbackKg = prefs.defaultBodyWeightKg
        )

        val snap = MuscleRecoveryEngine.computeRecoveryState(
            completedWorkouts = completed,
            now = Instant.now(),
            injuredMuscles = injuredMap,
            sleepMinutesLastNight = effectiveSleep,
            formula = prefs.preferredFormula,
            bodyweightKg = canonicalBw,
            sleepEfficiencyPct = latestVital?.sleepEfficiencyPct,
            restorativeSharePct = latestRestPct,
            spo2Odi3 = latestVital?.spo2Odi3
        )
        MuscleRecoveryUiState(
            snapshot = snap,
            sleepMinutesLastNight = effectiveSleep,
            painDerivedInjuredGroups = painGroups,
            manualInjuredGroups = manualMap.keys
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), MuscleRecoveryUiState())

    init {
        viewModelScope.launch {
            runCatching {
                val p = healthDataSource.getPermissionState()
                if (p.coreReadGranted) {
                    sleepMinutesFlow.value = healthSyncRepository.getTodaySummary().sleepMinutes?.toInt()
                }
            }
        }
    }

    fun toggleInjured(group: RecoveryMuscleGroup) {
        val state = uiState.value
        val isPainOnly = group in state.painDerivedInjuredGroups && group !in state.manualInjuredGroups
        // Guard against pain-checkbox inversion: unchecking a pain-derived muscle must NOT add it to prefs.injuredMuscles
        if (isPainOnly) return
        viewModelScope.launch {
            prefsRepo.toggleInjuredMuscle(group.name, LocalDate.now().toString())
        }
    }
}
