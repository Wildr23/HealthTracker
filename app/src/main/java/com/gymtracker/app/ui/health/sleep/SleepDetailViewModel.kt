package com.gymtracker.app.ui.health.sleep

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gymtracker.app.data.db.DailyVitalsEntity
import com.gymtracker.app.data.health.HealthDataSource
import com.gymtracker.app.data.repo.SleepNightAnalysisResult
import com.gymtracker.app.data.repo.VitalsRepository
import com.gymtracker.app.domain.sleep.DesaturationEvent
import com.gymtracker.app.domain.sleep.SleepBiometricsSanitizer
import com.gymtracker.app.domain.sleep.SleepInspectorMeta
import com.gymtracker.app.domain.sleep.SleepQualityAnalyzer
import com.gymtracker.app.domain.sleep.SleepStage
import com.gymtracker.app.domain.sleep.SleepStageSegment
import com.gymtracker.app.domain.sleep.SleepStagesCodec
import com.gymtracker.app.domain.sleep.SleepStagesSource
import com.gymtracker.app.domain.sleep.TimestampedValue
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
import kotlin.math.roundToInt

enum class SleepLoadState {
    LOADING,
    EMPTY,
    ERROR,
    CONTENT
}

enum class SleepExportOutcome {
    SUCCESS,
    FAILED
}

data class SleepNightContentUi(
    val date: LocalDate,
    val sleepStartEpochMs: Long,
    val sleepEndEpochMs: Long,
    val actualSleepMin: Int,
    val timeInBedMin: Int,
    val awakeMin: Int,
    val lightMin: Int,
    val deepMin: Int,
    val remMin: Int,
    val efficiencyPct: Double,
    val fragmentCount: Int,
    val source: SleepStagesSource,
    val segments: List<SleepStageSegment>,
    val altEstimatedSegments: List<SleepStageSegment>,
    val hasComparisonToggle: Boolean,
    val isShowingEstimatedComparison: Boolean,
    val bedtimeDeviationMin: Int?,
    val wakeDeviationMin: Int?,
    val sleepHrNadirPct: Double?,
    val sleepHrMinNight: Double?,
    val sleepHrNadirEpochMs: Long?,
    val spo2Median: Double?,
    val spo2Min: Double?,
    val spo2PctBelow95: Double?,
    val odi3: Double?,
    val desatRemCount: Int?,
    val rrAvg: Double?,
    val rrMin: Double?,
    val rrMax: Double?,
    val rrBaseline14d: Double?,
    val hrSamples: List<TimestampedValue>,
    val rrSamples: List<TimestampedValue>,
    val spo2Samples: List<TimestampedValue>,
    val desatEvents: List<DesaturationEvent>,
    val inspectorMeta: SleepInspectorMeta?
)

data class SleepDetailUiState(
    val selectedDate: LocalDate = LocalDate.now(),
    val canGoNext: Boolean = false,
    val loadState: SleepLoadState = SleepLoadState.LOADING,
    val isRefreshing: Boolean = false,
    val errorMessage: String? = null,
    val content: SleepNightContentUi? = null,
    val sleepWriteGranted: Boolean = false,
    val exportOutcome: SleepExportOutcome? = null
)

@HiltViewModel
class SleepDetailViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val vitalsRepository: VitalsRepository,
    private val healthDataSource: HealthDataSource
) : ViewModel() {

    private val initialDateArg: LocalDate? = savedStateHandle.get<String>("date")
        ?.takeIf { it.isNotBlank() }
        ?.let { runCatching { LocalDate.parse(it) }.getOrNull() }

    private val selectedDateFlow = MutableStateFlow(initialDateArg ?: LocalDate.now())
    private val liveAnalysisMap = MutableStateFlow<Map<LocalDate, SleepNightAnalysisResult>>(emptyMap())
    private val refreshingFlow = MutableStateFlow(false)
    private val errorFlow = MutableStateFlow<String?>(null)
    private val compareEstimatedFlow = MutableStateFlow(false)
    private val sleepWriteGrantedFlow = MutableStateFlow(false)
    private val exportOutcomeFlow = MutableStateFlow<SleepExportOutcome?>(null)

    private val controlsFlow = combine(
        selectedDateFlow,
        refreshingFlow,
        errorFlow,
        compareEstimatedFlow,
        combine(sleepWriteGrantedFlow, exportOutcomeFlow) { g, e -> g to e }
    ) { date, ref, err, cmp, (granted, exp) ->
        Controls(date, ref, err, cmp, granted, exp)
    }

    val uiState: StateFlow<SleepDetailUiState> = combine(
        controlsFlow,
        vitalsRepository.observeVitals(90),
        liveAnalysisMap
    ) { ctrl, vitals, liveMap ->
        val today = LocalDate.now()
        val row = vitals.firstOrNull { it.date == ctrl.date && it.deletedAt == null }
        val live = liveMap[ctrl.date]
        val content = buildContent(ctrl.date, row, live, vitals, ctrl.compareEstimated)
        val loadState = when {
            content != null -> SleepLoadState.CONTENT
            ctrl.isRefreshing -> SleepLoadState.LOADING
            ctrl.error != null -> SleepLoadState.ERROR
            else -> SleepLoadState.EMPTY
        }
        SleepDetailUiState(
            selectedDate = ctrl.date,
            canGoNext = ctrl.date.isBefore(today),
            loadState = loadState,
            isRefreshing = ctrl.isRefreshing,
            errorMessage = ctrl.error,
            content = content,
            sleepWriteGranted = ctrl.sleepWriteGranted,
            exportOutcome = ctrl.exportOutcome
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), SleepDetailUiState())

    init {
        viewModelScope.launch {
            runCatching {
                sleepWriteGrantedFlow.value = healthDataSource.getPermissionState().sleepWriteGranted
                if (initialDateArg == null) {
                    val latest = vitalsRepository.getVitalsOnce()
                        .filter { it.sleepMinutes != null || it.sleepStagesJson != null }
                        .maxByOrNull { it.date }
                    if (latest != null) {
                        selectedDateFlow.value = latest.date
                    }
                }
                loadLiveTelemetry(selectedDateFlow.value, persist = false)
            }
        }
    }

    fun selectPreviousNight() {
        val prev = selectedDateFlow.value.minusDays(1)
        selectedDateFlow.value = prev
        compareEstimatedFlow.value = false
        errorFlow.value = null
        viewModelScope.launch { loadLiveTelemetry(prev, persist = false) }
    }

    fun selectNextNight() {
        val today = LocalDate.now()
        val next = selectedDateFlow.value.plusDays(1)
        if (!next.isAfter(today)) {
            selectedDateFlow.value = next
            compareEstimatedFlow.value = false
            errorFlow.value = null
            viewModelScope.launch { loadLiveTelemetry(next, persist = false) }
        }
    }

    fun refreshFromHealthConnect() {
        val target = selectedDateFlow.value
        viewModelScope.launch {
            loadLiveTelemetry(target, persist = true)
        }
    }

    fun setComparisonMode(showEstimated: Boolean) {
        compareEstimatedFlow.value = showEstimated
    }

    fun refreshSleepWritePermission() {
        viewModelScope.launch {
            runCatching {
                sleepWriteGrantedFlow.value = healthDataSource.getPermissionState().sleepWriteGranted
            }
        }
    }

    fun sleepWritePermissions(): Set<String> =
        healthDataSource.sleepWritePermissions()

    fun exportStagesToHealthConnect() {
        val content = uiState.value.content ?: return
        viewModelScope.launch {
            val ok = vitalsRepository.writeEstimatedSleepToHealthConnect(
                sleepStartEpochMs = content.sleepStartEpochMs,
                sleepEndEpochMs = content.sleepEndEpochMs,
                segments = content.segments
            )
            sleepWriteGrantedFlow.value = runCatching {
                healthDataSource.getPermissionState().sleepWriteGranted
            }.getOrDefault(sleepWriteGrantedFlow.value)
            exportOutcomeFlow.value = if (ok) SleepExportOutcome.SUCCESS else SleepExportOutcome.FAILED
        }
    }

    fun clearExportOutcome() {
        exportOutcomeFlow.value = null
    }

    private suspend fun loadLiveTelemetry(date: LocalDate, persist: Boolean) {
        if (!persist && liveAnalysisMap.value.containsKey(date)) return
        refreshingFlow.value = true
        errorFlow.value = null
        runCatching {
            val perm = healthDataSource.getPermissionState()
            sleepWriteGrantedFlow.value = perm.sleepWriteGranted
            if (perm.coreReadGranted) {
                val res = vitalsRepository.analyzeAndPersistSleepNight(date, persistToRoom = persist)
                if (res != null) {
                    liveAnalysisMap.value = liveAnalysisMap.value + (date to res)
                }
            }
        }.onFailure { err ->
            errorFlow.value = err.message ?: "Health Connect error"
        }
        refreshingFlow.value = false
    }

    private fun buildContent(
        date: LocalDate,
        row: DailyVitalsEntity?,
        live: SleepNightAnalysisResult?,
        allVitals: List<DailyVitalsEntity>,
        showEstimatedComparison: Boolean
    ): SleepNightContentUi? {
        val startMs = live?.report?.sleepStartEpochMs ?: row?.sleepStartEpochMs
        val endMs = live?.report?.sleepEndEpochMs ?: row?.sleepEndEpochMs
        if (startMs == null || endMs == null || endMs <= startMs) return null

        val decoded = SleepStagesCodec.decode(row?.sleepStagesJson, startMs)
        val primarySegs = live?.primarySegments ?: decoded?.segments.orEmpty()
        val altEstSegs = live?.estimatedSegments?.takeIf { live.hasNativeStages } ?: decoded?.altSegments.orEmpty()
        val hasComparison = altEstSegs.isNotEmpty()
        val activeSegs = if (hasComparison && showEstimatedComparison) altEstSegs else primarySegs
        if (activeSegs.isEmpty() && row?.sleepMinutes == null) return null

        val source = when {
            hasComparison && showEstimatedComparison ->
                if (live?.sanitized?.isRrTimeSeriesUsable == true || decoded?.meta?.rrAct == true) {
                    SleepStagesSource.ESTIMATED_HR_RR
                } else {
                    SleepStagesSource.ESTIMATED_HR_ONLY
                }
            live != null -> live.report.source
            else -> row?.sleepStagesSource?.let { s ->
                runCatching { SleepStagesSource.valueOf(s) }.getOrNull()
            } ?: SleepStagesSource.NONE
        }

        val timeInBed = ((endMs - startMs) / 60_000L).toInt().coerceAtLeast(1)
        val awakeMin = activeSegs.filter { it.stage == SleepStage.AWAKE }.sumOf { it.durationMinutes }
        val lightMin = activeSegs.filter { it.stage == SleepStage.LIGHT }.sumOf { it.durationMinutes }
        val deepMin = activeSegs.filter { it.stage == SleepStage.DEEP }.sumOf { it.durationMinutes }
        val remMin = activeSegs.filter { it.stage == SleepStage.REM }.sumOf { it.durationMinutes }
        val actualMin = if (activeSegs.isNotEmpty()) {
            lightMin + deepMin + remMin
        } else {
            row?.sleepMinutes ?: timeInBed
        }
        val effPct = if (activeSegs.isNotEmpty()) {
            (actualMin * 100.0 / timeInBed).coerceIn(0.0, 100.0)
        } else {
            row?.sleepEfficiencyPct ?: (actualMin * 100.0 / timeInBed).coerceIn(0.0, 100.0)
        }

        val prior14 = allVitals
            .filter { it.deletedAt == null && it.date.isBefore(date) && !it.date.isBefore(date.minusDays(14)) }
        val rrBase14d = prior14.mapNotNull { it.respiratoryRateAvg }.takeIf { it.size >= 3 }?.average()

        val zone = ZoneId.systemDefault()
        val histBed = prior14.mapNotNull { v ->
            v.sleepStartEpochMs?.let { ms ->
                val lt = Instant.ofEpochMilli(ms).atZone(zone).toLocalTime()
                lt.hour * 60 + lt.minute
            }
        }
        val histWake = prior14.mapNotNull { v ->
            v.sleepEndEpochMs?.let { ms ->
                val lt = Instant.ofEpochMilli(ms).atZone(zone).toLocalTime()
                lt.hour * 60 + lt.minute
            }
        }
        val curBed = Instant.ofEpochMilli(startMs).atZone(zone).toLocalTime().let { it.hour * 60 + it.minute }
        val curWake = Instant.ofEpochMilli(endMs).atZone(zone).toLocalTime().let { it.hour * 60 + it.minute }

        val bedDev = live?.report?.bedtimeDeviationMin ?: computeBedDev(curBed, histBed)
        val wakeDev = live?.report?.wakeTimeDeviationMin ?: computeWakeDev(curWake, histWake)

        val meta = live?.let {
            SleepInspectorMeta(
                pkg = it.raw.originPackage,
                hrN = it.sanitized.hrInSleepCount,
                rrN = it.sanitized.rrInSleepCount,
                spN = it.sanitized.spo2InSleepCount,
                hrInt = it.sanitized.hrMedianIntervalMin,
                rrInt = it.sanitized.rrMedianIntervalMin,
                spInt = it.sanitized.spo2MedianIntervalMin,
                rrAct = it.sanitized.isRrTimeSeriesUsable,
                rrFix = it.sanitized.wasRrScaledDown,
                spGap = it.sanitized.isSpo2GapProxyUsable
            )
        } ?: decoded?.meta

        val hrNadirPct = live?.report?.sleepHrNadirPct ?: row?.sleepHrNadirPct
        val hrMinNight = live?.report?.sleepHrMinNight ?: row?.sleepHrMinNight ?: live?.report?.minNightHr?.toDouble()
        val hrNadirEpochMs = live?.report?.sleepHrNadirEpochMs
            ?: hrNadirPct?.let { pct -> startMs + ((endMs - startMs) * pct.coerceIn(0.0, 1.0)).toLong() }

        return SleepNightContentUi(
            date = date,
            sleepStartEpochMs = startMs,
            sleepEndEpochMs = endMs,
            actualSleepMin = actualMin,
            timeInBedMin = timeInBed,
            awakeMin = if (activeSegs.isNotEmpty()) awakeMin else (row?.sleepAwakeMinutes ?: 0),
            lightMin = if (activeSegs.isNotEmpty()) lightMin else (row?.sleepLightMinutes ?: actualMin),
            deepMin = if (activeSegs.isNotEmpty()) deepMin else (row?.sleepDeepMinutes ?: 0),
            remMin = if (activeSegs.isNotEmpty()) remMin else (row?.sleepRemMinutes ?: 0),
            efficiencyPct = effPct,
            fragmentCount = live?.report?.fragmentCount ?: row?.sleepFragmentCount ?: 0,
            source = source,
            segments = activeSegs,
            altEstimatedSegments = altEstSegs,
            hasComparisonToggle = hasComparison,
            isShowingEstimatedComparison = hasComparison && showEstimatedComparison,
            bedtimeDeviationMin = bedDev,
            wakeDeviationMin = wakeDev,
            sleepHrNadirPct = hrNadirPct,
            sleepHrMinNight = hrMinNight,
            sleepHrNadirEpochMs = hrNadirEpochMs,
            spo2Median = live?.report?.spo2Median ?: row?.spo2MedianNight,
            spo2Min = live?.report?.spo2Min ?: row?.spo2MinNight,
            spo2PctBelow95 = live?.report?.spo2PctBelow95,
            odi3 = live?.report?.odi3 ?: row?.spo2Odi3,
            desatRemCount = live?.report?.desatRemCount ?: row?.spo2DesatRemCount,
            rrAvg = live?.report?.rrAvg ?: row?.respiratoryRateAvg,
            rrMin = live?.report?.rrMin,
            rrMax = live?.report?.rrMax,
            rrBaseline14d = rrBase14d,
            hrSamples = live?.sanitized?.validHrSamples?.filter { it.epochMs in startMs..endMs }.orEmpty(),
            rrSamples = live?.sanitized?.validRrSamples?.filter { it.epochMs in startMs..endMs }.orEmpty(),
            spo2Samples = live?.sanitized?.validSpo2Samples?.filter { it.epochMs in startMs..endMs }.orEmpty(),
            desatEvents = live?.report?.desatEvents.orEmpty(),
            inspectorMeta = meta
        )
    }

    private fun computeBedDev(cur: Int, hist: List<Int>): Int? {
        if (hist.size < 2) return null
        fun unwrap(m: Int) = if (m < 12 * 60) (m + 1440).toDouble() else m.toDouble()
        val med = SleepBiometricsSanitizer.medianOf(hist.map(::unwrap))
        return (unwrap(cur) - med).roundToInt()
    }

    private fun computeWakeDev(cur: Int, hist: List<Int>): Int? {
        if (hist.size < 2) return null
        val med = SleepBiometricsSanitizer.medianOf(hist.map { it.toDouble() })
        return (cur.toDouble() - med).roundToInt()
    }

    private data class Controls(
        val date: LocalDate,
        val isRefreshing: Boolean,
        val error: String?,
        val compareEstimated: Boolean,
        val sleepWriteGranted: Boolean,
        val exportOutcome: SleepExportOutcome?
    )
}
