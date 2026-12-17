package com.gymtracker.app.ui.stack

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gymtracker.app.data.db.BodyWeightDao
import com.gymtracker.app.data.db.SupplementItemEntity
import com.gymtracker.app.data.db.SupplementLogEntity
import com.gymtracker.app.data.db.SupplementScheduleEntity
import com.gymtracker.app.data.db.SupplementTrigger
import com.gymtracker.app.data.db.SupplementWithSchedules
import com.gymtracker.app.data.db.WorkoutDao
import com.gymtracker.app.data.health.EmrAttachmentStorage
import com.gymtracker.app.data.health.HcHrSample
import com.gymtracker.app.data.prefs.UserPreferences
import com.gymtracker.app.data.prefs.UserPreferencesRepository
import com.gymtracker.app.data.repo.AiCoachRepository
import com.gymtracker.app.data.repo.DailyHrCacheEntry
import com.gymtracker.app.data.repo.HealthJournalRepository
import com.gymtracker.app.data.repo.LabsRepository
import com.gymtracker.app.data.repo.MedicalRecordsRepository
import com.gymtracker.app.data.repo.NutritionRepository
import com.gymtracker.app.data.repo.ParsedSupplementBottleDraft
import com.gymtracker.app.data.repo.SupplementRepository
import com.gymtracker.app.data.repo.VitalsRepository
import com.gymtracker.app.data.repo.WebSearchAdviceResult
import com.gymtracker.app.data.scale.ScaleReadingsRepository
import com.gymtracker.app.domain.ActiveReminderStatus
import com.gymtracker.app.domain.CaffeineAnalysis
import com.gymtracker.app.domain.CaffeineDose
import com.gymtracker.app.domain.CaffeineHalfLifeEngine
import com.gymtracker.app.domain.CyclePhase
import com.gymtracker.app.domain.DailyDoseMatchSplit
import com.gymtracker.app.domain.DayClockFlow
import com.gymtracker.app.domain.IngredientTag
import com.gymtracker.app.domain.InteractionKind
import com.gymtracker.app.domain.LiveDaytimeHrSample
import com.gymtracker.app.domain.ReadinessEngine
import com.gymtracker.app.domain.StackDayClock
import com.gymtracker.app.domain.StackInteraction
import com.gymtracker.app.domain.StackRecommendationCard
import com.gymtracker.app.domain.StackRecommendationEngine
import com.gymtracker.app.domain.StackRecommendationInput
import com.gymtracker.app.domain.StackReminderPolicy
import com.gymtracker.app.domain.StackReminderSoundPreset
import com.gymtracker.app.domain.StackTimeSlot
import com.gymtracker.app.domain.SupplementInteractionEngine
import com.gymtracker.app.domain.SupplementRecommendation
import com.gymtracker.app.domain.SupplementScheduleEngine
import com.gymtracker.app.ui.common.PrivateCameraCapture
import com.gymtracker.app.work.NextReminderInfo
import com.gymtracker.app.work.StackReminderScheduler
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import java.io.File
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import javax.inject.Inject

data class StackDoseItemUi(
    val item: SupplementItemEntity,
    val withSchedules: SupplementWithSchedules,
    val schedule: SupplementScheduleEntity?,
    val slot: StackTimeSlot,
    val takenTodayLogId: Long?,
    val takenAt: Instant?,
    val liveWarning: StackInteraction?,
    val cyclePhase: CyclePhase,
    val recommendation: SupplementRecommendation,
    val isLowStock: Boolean,
    val daysRemaining: Int?
)

data class StackSlotGroupUi(
    val slot: StackTimeSlot,
    val doses: List<StackDoseItemUi>,
    val takenCount: Int,
    val totalCount: Int
) {
    val isComplete: Boolean get() = totalCount > 0 && takenCount >= totalCount
    val pendingCount: Int get() = (totalCount - takenCount).coerceAtLeast(0)
}

data class StackShelfItemUi(
    val withSchedules: SupplementWithSchedules,
    val cyclePhase: CyclePhase,
    val recommendation: SupplementRecommendation,
    val daysRemaining: Int?,
    val isLowStock: Boolean,
    val takenTodayCount: Int,
    val dueTodayCount: Int,
    val liveWarning: StackInteraction?
)

data class StackLogEntryUi(
    val log: SupplementLogEntity,
    val item: SupplementItemEntity?
)

data class ActiveStackReminderUi(
    val minuteOfDay: Int,
    val status: ActiveReminderStatus,
    val nagCount: Int,
    val nextTriggerEpochMs: Long,
    val itemIds: List<Long>,
    val scheduleIds: List<Long>,
    val itemNamesUk: List<String>,
    val itemNamesEn: List<String>
)

data class StackUiState(
    val slotGroups: List<StackSlotGroupUi> = emptyList(),
    val optionalWorkoutDayDoses: List<StackDoseItemUi> = emptyList(),
    val isWorkoutDaySelected: Boolean = false,
    val shelfItems: List<StackShelfItemUi> = emptyList(),
    val lowStockItems: List<StackShelfItemUi> = emptyList(),
    val recentLogs: List<StackLogEntryUi> = emptyList(),
    val todayCaffeineLogs: List<StackLogEntryUi> = emptyList(),
    val todayFoodCaffeineLogs: List<com.gymtracker.app.data.db.FoodLogEntity> = emptyList(),
    val interactions: List<StackInteraction> = emptyList(),
    val stackRecommendations: List<StackRecommendationCard> = emptyList(),
    val activeConflictCount: Int = 0,
    val caffeineAnalysis: CaffeineAnalysis? = null,
    val takenTodayCount: Int = 0,
    val totalDueTodayCount: Int = 0,
    val logicalToday: LocalDate = StackDayClock.logicalToday(),
    val selectedDate: LocalDate = logicalToday,
    val selectedDayOffset: Int = 0,
    val streakDays: Int = 0,
    val adherence14dPercent: Int = 0,
    val bedtimeMinutesOfDay: Int = 0,
    val remindersEnabled: Boolean = true,
    val nagRemindersEnabled: Boolean = StackReminderPolicy.DEFAULT_NAG_ENABLED,
    val nagIntervalMinutes: Int = StackReminderPolicy.DEFAULT_NAG_INTERVAL_MIN,
    val nagMaxMinutes: Int = StackReminderPolicy.DEFAULT_NAG_MAX_MIN,
    val snoozeMinutes: Int = StackReminderPolicy.DEFAULT_SNOOZE_MIN,
    val reminderSoundPreset: StackReminderSoundPreset = StackReminderPolicy.DEFAULT_SOUND_PRESET,
    val reminderUseAlarmVolume: Boolean = StackReminderPolicy.DEFAULT_USE_ALARM_VOLUME,
    val reminderInsistentRing: Boolean = StackReminderPolicy.DEFAULT_INSISTENT_RING,
    val activeReminderSessions: List<ActiveStackReminderUi> = emptyList(),
    val nextReminder: NextReminderInfo? = null,
    val isStackEmpty: Boolean = true,
    val hasGeminiKey: Boolean = false,
    val isScanningBottle: Boolean = false,
    val scannedBottleDraft: ParsedSupplementBottleDraft? = null,
    val bottleScanError: String? = null,
    val isSearchingWeb: Boolean = false,
    val webSearchResult: WebSearchAdviceResult? = null,
    val webSearchError: String? = null
)

sealed interface StackSnackbarEvent {
    data class LoggedWithUndo(
        val logIds: List<Long>,
        val itemNameEn: String,
        val itemNameUk: String,
        val isBatch: Boolean = false
    ) : StackSnackbarEvent
    data object Restocked : StackSnackbarEvent
    data object TestReminderScheduled : StackSnackbarEvent
}

@HiltViewModel
class StackViewModel @Inject constructor(
    private val supplementRepository: SupplementRepository,
    private val prefsRepo: UserPreferencesRepository,
    private val reminderScheduler: StackReminderScheduler,
    private val aiCoachRepository: AiCoachRepository,
    private val emrAttachmentStorage: EmrAttachmentStorage,
    vitalsRepository: VitalsRepository,
    labsRepository: LabsRepository,
    healthJournalRepository: HealthJournalRepository,
    private val medicalRecordsRepository: MedicalRecordsRepository,
    bodyWeightDao: BodyWeightDao,
    scaleReadingsRepository: ScaleReadingsRepository,
    workoutDao: WorkoutDao,
    nutritionRepository: NutritionRepository,
    private val dayClockFlow: DayClockFlow
) : ViewModel() {

    private val clockTick = MutableStateFlow(0L)
    private val selectedDayOffsetFlow = MutableStateFlow(0)
    private val viewTriggerFlow = combine(clockTick, selectedDayOffsetFlow) { tick, offset -> tick to offset }
    private val nextReminderFlow = MutableStateFlow<NextReminderInfo?>(null)
    private val aiStackFlow = MutableStateFlow(StackAiState())
    private val _events = MutableSharedFlow<StackSnackbarEvent>(extraBufferCapacity = 4)
    val events = _events.asSharedFlow()

    private val vitalsAndLiveHrFlow = combine(
        vitalsRepository.observeVitals(90),
        vitalsRepository.todayHrSamples,
        vitalsRepository.dailyHrByDate,
        vitalsRepository.todayHcWorkoutWindows
    ) { vitals, todaySamples, dailyHrMap, hcWindows ->
        VitalsWithLiveHr(vitals, todaySamples, dailyHrMap, hcWindows)
    }

    private val contextHealthFlow = combine(
        vitalsAndLiveHrFlow,
        labsRepository.observeReportsWithMarkers(),
        healthJournalRepository.observeEvents(),
        combine(healthJournalRepository.observeActivePainLogs(72), medicalRecordsRepository.observePrescriptions()) { p, rx -> p to rx },
        combine(
            bodyWeightDao.observeAll(),
            scaleReadingsRepository.readingsByDate,
            workoutDao.observeCompletedWorkoutsFull(),
            workoutDao.observeActiveWorkout()
        ) { bws, scaleMap, workouts, activeWorkout ->
            WorkoutWeightBundle(bws, scaleMap, workouts, activeWorkout)
        }
    ) { vitalsLive, labs, events, (pain, rxList), ww ->
        ContextHealthBundle(
            vitals = vitalsLive.vitals,
            todayHrSamples = vitalsLive.todayHrSamples,
            dailyHrByDate = vitalsLive.dailyHrByDate,
            hcWorkoutWindowsToday = vitalsLive.hcWorkoutWindowsToday,
            labs = labs,
            events = events,
            pain = pain,
            prescriptions = rxList,
            bws = ww.bws,
            scaleMap = ww.scaleMap,
            workouts = ww.workouts,
            activeWorkout = ww.activeWorkout
        )
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    private val coreStackFlow = dayClockFlow.logicalToday.flatMapLatest { logicalToday ->
        val (windowStart, _) = StackDayClock.windowForLogicalDate(logicalToday.minusDays(90))
        val (cafStart, _) = StackDayClock.windowForLogicalDate(logicalToday.minusDays(2))
        combine(
            supplementRepository.observeAllActiveStack(),
            supplementRepository.observeLogsSince(windowStart),
            prefsRepo.preferences,
            nutritionRepository.observeDailySummary(logicalToday),
            nutritionRepository.observeCaffeinatedFoodLogsSince(cafStart)
        ) { allActive, logs90d, prefs, todayNutrition, recentFoodCaf ->
            CoreStackBundle(allActive, logs90d, prefs, todayNutrition, recentFoodCaf)
        }
    }

    val uiState: StateFlow<StackUiState> = combine(
        coreStackFlow,
        contextHealthFlow,
        nextReminderFlow,
        viewTriggerFlow,
        aiStackFlow
    ) { core, ctx, nextRem, (_, rawDayOffset), aiSt ->
        val allActive = core.allActive
        val logs14d = core.logs14d
        val prefs = core.prefs
        val todayNutrition = core.todayNutrition
        val zone = ZoneId.systemDefault()
        val now = Instant.now()
        val calendarToday = LocalDate.now(zone)
        val logicalToday = StackDayClock.logicalDateFor(now, zone)
        val clampedOffset = rawDayOffset.coerceIn(MIN_DAY_OFFSET, 0)
        val selectedDate = logicalToday.plusDays(clampedOffset.toLong())
        val (selectedDayStart, selectedDayEnd) = StackDayClock.windowForLogicalDate(selectedDate, zone)
        val (logicalTodayStart, logicalTodayEnd) = StackDayClock.windowForLogicalDate(logicalToday, zone)

        val visibleStack = allActive.filter { it.item.notes != SupplementRepository.QUICK_CAFFEINE_TAG }
        val itemsById = allActive.associateBy { it.item.id }

        val selectedDayLogs = logs14d.filter {
            it.deletedAt == null && !it.takenAt.isBefore(selectedDayStart) && it.takenAt.isBefore(selectedDayEnd)
        }
        val logicalTodayLogs = logs14d.filter {
            it.deletedAt == null && !it.takenAt.isBefore(logicalTodayStart) && it.takenAt.isBefore(logicalTodayEnd)
        }

        val workoutDates = buildSet {
            for (wf in ctx.workouts) {
                if (wf.workout.deletedAt == null) {
                    add(StackDayClock.logicalDateFor(wf.workout.startedAt, zone))
                }
            }
            ctx.activeWorkout?.let { active ->
                if (active.workout.deletedAt == null) {
                    add(StackDayClock.logicalDateFor(active.workout.startedAt, zone))
                }
            }
        }
        val isWorkoutDaySelected = selectedDate in workoutDates

        val todayFoodCafLogs = core.recentFoodCaf
            .filter { it.deletedAt == null && it.caffeineMg > 0 && it.logicalDate == logicalToday }
            .sortedBy { it.loggedAt }
        val selectedDayFoodCafLogs = core.recentFoodCaf
            .filter { it.deletedAt == null && it.caffeineMg > 0 && it.logicalDate == selectedDate }

        val interactions = SupplementInteractionEngine.analyzeStack(
            items = visibleStack,
            todayLogs = selectedDayLogs,
            now = now,
            bedtimeMinutesOfDay = prefs.bedtimeMinutesOfDay,
            zoneId = zone,
            foodCaffeineLogs = selectedDayFoodCafLogs
        )

        val conflictWarningsByItemId = interactions
            .filter { it.kind == InteractionKind.CONFLICT || it.kind == InteractionKind.CAUTION }
            .flatMap { inter -> inter.involvedItemIds.map { id -> id to inter } }
            .groupBy({ it.first }, { it.second })

        val allDoses = mutableListOf<StackDoseItemUi>()
        val optionalWorkoutDoses = mutableListOf<StackDoseItemUi>()
        val shelfItems = mutableListOf<StackShelfItemUi>()

        for (sw in visibleStack) {
            val rem = sw.item.servingsRemaining
            val thresh = sw.item.lowStockThreshold ?: 5.0
            val lowStock = rem != null && rem <= thresh
            val liveWarn = conflictWarningsByItemId[sw.item.id]?.firstOrNull()
            val cyclePhase = SupplementScheduleEngine.computeCycleStatus(sw.item, selectedDate)
            val rec = SupplementInteractionEngine.recommendationFor(sw.item)
            val daysRem = SupplementScheduleEngine.estimateDaysRemaining(sw.item, sw.schedules)

            val matchSplit = if (cyclePhase !is CyclePhase.Off && cyclePhase !is CyclePhase.Completed) {
                SupplementScheduleEngine.matchAllDosesForDate(
                    sw = sw,
                    todayLogs = selectedDayLogs,
                    logScheduleMap = prefs.stackLogScheduleMap,
                    today = selectedDate,
                    bedtimeMinutesOfDay = prefs.bedtimeMinutesOfDay,
                    zoneId = zone,
                    isWorkoutDay = isWorkoutDaySelected
                )
            } else {
                DailyDoseMatchSplit(emptyList(), emptyList())
            }
            val matched = matchSplit.required
            val optionalMatched = matchSplit.optionalWorkout

            shelfItems += StackShelfItemUi(
                withSchedules = sw,
                cyclePhase = cyclePhase,
                recommendation = rec,
                daysRemaining = daysRem,
                isLowStock = lowStock,
                takenTodayCount = matched.count { it.matchedLog != null },
                dueTodayCount = matched.size,
                liveWarning = liveWarn
            )

            for (dm in matched) {
                allDoses += StackDoseItemUi(
                    item = sw.item,
                    withSchedules = sw,
                    schedule = dm.schedule,
                    slot = dm.slot,
                    takenTodayLogId = dm.matchedLog?.id,
                    takenAt = dm.matchedLog?.takenAt,
                    liveWarning = liveWarn,
                    cyclePhase = cyclePhase,
                    recommendation = rec,
                    isLowStock = lowStock,
                    daysRemaining = daysRem
                )
            }
            for (dm in optionalMatched) {
                optionalWorkoutDoses += StackDoseItemUi(
                    item = sw.item,
                    withSchedules = sw,
                    schedule = dm.schedule,
                    slot = dm.slot,
                    takenTodayLogId = dm.matchedLog?.id,
                    takenAt = dm.matchedLog?.takenAt,
                    liveWarning = liveWarn,
                    cyclePhase = cyclePhase,
                    recommendation = rec,
                    isLowStock = lowStock,
                    daysRemaining = daysRem
                )
            }
        }

        val slotOrder = listOf(
            StackTimeSlot.MORNING,
            StackTimeSlot.AFTERNOON,
            StackTimeSlot.WORKOUT,
            StackTimeSlot.EVENING,
            StackTimeSlot.BEDTIME,
            StackTimeSlot.ANYTIME
        )
        val slotGroups = slotOrder.mapNotNull { slot ->
            val groupDoses = allDoses.filter { it.slot == slot }
            if (groupDoses.isEmpty()) null
            else StackSlotGroupUi(
                slot = slot,
                doses = groupDoses,
                takenCount = groupDoses.count { it.takenTodayLogId != null },
                totalCount = groupDoses.size
            )
        }

        val lowStock = shelfItems.filter { it.isLowStock }

        val (streak, adherence) = SupplementScheduleEngine.computeStreakAndAdherence(
            items = visibleStack,
            logs = logs14d,
            today = logicalToday,
            zoneId = zone,
            days = 14,
            workoutDates = workoutDates,
            now = now,
            bedtimeMinutesOfDay = prefs.bedtimeMinutesOfDay
        )

        // IMPORTANT: Caffeine Guard decay stays strictly on real wall-clock Instant timestamps (`now`).
        val cafWindowStart = now.minusSeconds(36 * 3600L)
        val caffeineDoses = CaffeineHalfLifeEngine.buildUnifiedDoses(
            supplementLogs = logs14d.filter { it.deletedAt == null && !it.takenAt.isBefore(cafWindowStart) },
            supplementItems = allActive.map { it.item },
            foodLogs = core.recentFoodCaf.filter { it.deletedAt == null && it.caffeineMg > 0 && !it.loggedAt.isBefore(cafWindowStart) },
            isUk = false
        )

        val cafAnalysis = CaffeineHalfLifeEngine.analyze(
            doses = caffeineDoses,
            now = now,
            bedtimeMinutesOfDay = prefs.bedtimeMinutesOfDay,
            halfLifeHours = prefs.caffeineHalfLifeHours,
            sleepThresholdMg = prefs.caffeineSleepThresholdMg,
            zoneId = zone
        )

        val recentEntries = logs14d
            .filter { it.deletedAt == null }
            .take(50)
            .map { log -> StackLogEntryUi(log = log, item = itemsById[log.supplementId]?.item) }

        val todayCafEntries = logicalTodayLogs
            .filter { log ->
                val item = itemsById[log.supplementId]?.item
                val mg = log.caffeineMg ?: item?.caffeineMgPerServing ?: 0
                mg > 0
            }
            .sortedBy { it.takenAt }
            .map { log -> StackLogEntryUi(log = log, item = itemsById[log.supplementId]?.item) }

        val validBw = com.gymtracker.app.domain.CanonicalBodyWeightResolver.validBodyWeights(ctx.bws).maxByOrNull { it.date }
        val validScales = com.gymtracker.app.domain.CanonicalBodyWeightResolver.validScaleReadings(ctx.bws, ctx.scaleMap)
        val latestScale = validScales.entries.maxByOrNull { it.key }?.value
        val weightKg = com.gymtracker.app.domain.CanonicalBodyWeightResolver.resolveLatestKg(
            bodyWeights = ctx.bws,
            scaleReadingsByDate = ctx.scaleMap,
            fallbackKg = prefs.defaultBodyWeightKg
        )
        val fatPct = latestScale?.fatPercent ?: validBw?.fatPercent
        val lbmKg = latestScale?.leanBodyMassKg
        val readiness = ReadinessEngine.computeUnifiedReadiness(
            vitalsAsc = ctx.vitals,
            healthEvents = ctx.events,
            completedWorkouts = ctx.workouts,
            todayHrSamples = ctx.todayHrSamples.map { LiveDaytimeHrSample(it.time, it.bpm) },
            dailyHrAvgByDate = ctx.dailyHrByDate.mapValues { it.value.avgBpm },
            hcWorkoutWindowsToday = ctx.hcWorkoutWindowsToday,
            today = calendarToday,
            zoneId = zone,
            now = now
        )
        val lastWorkoutAt = ctx.workouts
            .firstOrNull { !it.workout.excludedFromStats && !it.workout.isInProgress }
            ?.workout?.startedAt

        val stackRecommendations = StackRecommendationEngine.evaluate(
            StackRecommendationInput(
                weightKg = weightKg,
                bodyFatPercent = fatPct,
                leanBodyMassKg = lbmKg,
                stack = visibleStack,
                vitals = ctx.vitals,
                readiness = readiness,
                latestLabs = ctx.labs,
                healthEvents = ctx.events,
                activePainLogs = ctx.pain,
                lastWorkoutAt = lastWorkoutAt,
                emrPrescriptions = ctx.prescriptions,
                adherence14dPercent = adherence,
                hasScheduledStackItems = visibleStack.any { it.schedules.any { sc -> sc.deletedAt == null && sc.enabled } },
                caffeineAnalysis = cafAnalysis,
                dailyFoodProteinG = todayNutrition.foodProteinG,
                dailyTotalProteinG = todayNutrition.totalProteinG,
                targetProteinG = prefs.targetProteinG,
                dailyFiberG = todayNutrition.totalFiberG,
                targetFiberG = prefs.targetFiberG,
                hasNutritionData = todayNutrition.foodLogs.isNotEmpty(),
                now = now
            )
        )

        val logicalTodayIso = logicalToday.toString()
        val activeSessionsUi = if (!prefs.stackRemindersEnabled) {
            emptyList()
        } else {
            StackReminderPolicy.pruneStaleSessions(prefs.activeStackReminders, logicalTodayIso)
                .values
                .sortedBy { it.minuteOfDay }
                .mapNotNull { session ->
                    val namesUk = session.itemIds.mapNotNull { id -> itemsById[id]?.item?.nameUk }.distinct()
                    val namesEn = session.itemIds.mapNotNull { id -> itemsById[id]?.item?.nameEn }.distinct()
                    if (namesUk.isEmpty() && namesEn.isEmpty()) null
                    else ActiveStackReminderUi(
                        minuteOfDay = session.minuteOfDay,
                        status = session.status,
                        nagCount = session.nagCount,
                        nextTriggerEpochMs = session.nextTriggerEpochMs,
                        itemIds = session.itemIds,
                        scheduleIds = session.scheduleIds,
                        itemNamesUk = namesUk,
                        itemNamesEn = namesEn
                    )
                }
        }

        StackUiState(
            slotGroups = slotGroups,
            optionalWorkoutDayDoses = optionalWorkoutDoses,
            isWorkoutDaySelected = isWorkoutDaySelected,
            shelfItems = shelfItems,
            lowStockItems = lowStock,
            recentLogs = recentEntries,
            todayCaffeineLogs = todayCafEntries,
            todayFoodCaffeineLogs = todayFoodCafLogs,
            interactions = interactions,
            stackRecommendations = stackRecommendations,
            activeConflictCount = interactions.count { it.kind == InteractionKind.CONFLICT },
            caffeineAnalysis = cafAnalysis,
            takenTodayCount = allDoses.count { it.takenTodayLogId != null },
            totalDueTodayCount = allDoses.size,
            logicalToday = logicalToday,
            selectedDate = selectedDate,
            selectedDayOffset = clampedOffset,
            streakDays = streak,
            adherence14dPercent = adherence,
            bedtimeMinutesOfDay = prefs.bedtimeMinutesOfDay,
            remindersEnabled = prefs.stackRemindersEnabled,
            nagRemindersEnabled = prefs.stackReminderNagEnabled,
            nagIntervalMinutes = prefs.stackReminderNagIntervalMin,
            nagMaxMinutes = prefs.stackReminderNagMaxMin,
            snoozeMinutes = prefs.stackReminderSnoozeMin,
            reminderSoundPreset = prefs.stackReminderSoundPreset,
            reminderUseAlarmVolume = prefs.stackReminderUseAlarmVolume,
            reminderInsistentRing = prefs.stackReminderInsistentRing,
            activeReminderSessions = activeSessionsUi,
            nextReminder = nextRem,
            isStackEmpty = visibleStack.isEmpty(),
            hasGeminiKey = !prefs.geminiApiKey.isNullOrBlank(),
            isScanningBottle = aiSt.isScanningBottle,
            scannedBottleDraft = aiSt.scannedDraft,
            bottleScanError = aiSt.bottleScanError,
            isSearchingWeb = aiSt.isSearchingWeb,
            webSearchResult = aiSt.webSearchResult,
            webSearchError = aiSt.webSearchError
        )
    }.flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), StackUiState())

    init {
        refreshNow()
    }

    fun refreshNow() {
        dayClockFlow.refresh()
        viewModelScope.launch {
            nextReminderFlow.value = runCatching { reminderScheduler.getNextScheduledReminder() }.getOrNull()
            clockTick.value++
        }
    }

    fun setSelectedDayOffset(offset: Int) {
        val clamped = offset.coerceIn(MIN_DAY_OFFSET, 0)
        if (selectedDayOffsetFlow.value != clamped) {
            selectedDayOffsetFlow.value = clamped
        }
    }

    fun seedDefaultStack() {
        viewModelScope.launch {
            supplementRepository.seedDefaultUserStack()
            refreshNow()
        }
    }

    fun applyCreatineSplitRecommendation() {
        viewModelScope.launch {
            val creatineSw = uiState.value.shelfItems
                .firstOrNull { SupplementInteractionEngine.classify(it.withSchedules.item) == IngredientTag.CREATINE }
                ?.withSchedules ?: return@launch
            // Fix: explicitly set unit = G (or convert if already MG -> 5000 mg) so we never write "5.0 mg"
            val updatedItem = creatineSw.item.copy(
                defaultDose = 5.0,
                unit = com.gymtracker.app.data.db.SupplementUnit.G
            )
            val twoDoses = listOf(
                SupplementScheduleEntity(
                    supplementId = updatedItem.id,
                    triggerType = SupplementTrigger.WITH_MEAL,
                    timeOfDay = LocalTime.of(9, 0),
                    onlyOnWorkoutDays = false
                ),
                SupplementScheduleEntity(
                    supplementId = updatedItem.id,
                    triggerType = SupplementTrigger.WITH_MEAL,
                    timeOfDay = LocalTime.of(18, 0),
                    onlyOnWorkoutDays = false
                )
            )
            supplementRepository.saveSupplement(updatedItem, twoDoses)
            refreshNow()
        }
    }

    fun toggleDose(doseUi: StackDoseItemUi) {
        viewModelScope.launch {
            val existingLogId = doseUi.takenTodayLogId
            if (existingLogId != null) {
                supplementRepository.undoLog(existingLogId)
            } else {
                val zone = ZoneId.systemDefault()
                val takenAt = StackDayClock.defaultTakenAtForLogicalDate(
                    selectedLogicalDate = uiState.value.selectedDate,
                    scheduledTime = doseUi.schedule?.timeOfDay,
                    now = Instant.now(),
                    zoneId = zone
                )
                val logId = supplementRepository.logIntake(
                    itemId = doseUi.item.id,
                    takenAt = takenAt,
                    scheduleId = doseUi.schedule?.id
                )
                if (logId > 0L) {
                    _events.tryEmit(
                        StackSnackbarEvent.LoggedWithUndo(
                            logIds = listOf(logId),
                            itemNameEn = doseUi.item.nameEn,
                            itemNameUk = doseUi.item.nameUk
                        )
                    )
                }
            }
            clockTick.value++
        }
    }

    fun logDoseAtTime(doseUi: StackDoseItemUi, takenAt: Instant) {
        viewModelScope.launch {
            val logId = supplementRepository.logIntake(
                itemId = doseUi.item.id,
                takenAt = takenAt,
                scheduleId = doseUi.schedule?.id
            )
            if (logId > 0L) {
                _events.tryEmit(
                    StackSnackbarEvent.LoggedWithUndo(
                        logIds = listOf(logId),
                        itemNameEn = doseUi.item.nameEn,
                        itemNameUk = doseUi.item.nameUk
                    )
                )
            }
            clockTick.value++
        }
    }

    fun takeAllInSlot(group: StackSlotGroupUi, slotLabelEn: String, slotLabelUk: String) {
        viewModelScope.launch {
            val pending = group.doses.filter { it.takenTodayLogId == null }
            if (pending.isEmpty()) return@launch
            val zone = ZoneId.systemDefault()
            val takenAt = StackDayClock.defaultTakenAtForLogicalDate(
                selectedLogicalDate = uiState.value.selectedDate,
                scheduledTime = pending.firstOrNull()?.schedule?.timeOfDay,
                now = Instant.now(),
                zoneId = zone
            )
            val targets = pending.map { it.item.id to it.schedule?.id }
            val createdIds = supplementRepository.logBatch(targets, takenAt = takenAt)
            if (createdIds.isNotEmpty()) {
                _events.tryEmit(
                    StackSnackbarEvent.LoggedWithUndo(
                        logIds = createdIds,
                        itemNameEn = slotLabelEn,
                        itemNameUk = slotLabelUk,
                        isBatch = true
                    )
                )
            }
            clockTick.value++
        }
    }

    fun logQuickCaffeine(
        mg: Int,
        labelEn: String,
        labelUk: String,
        takenAt: Instant = Instant.now()
    ) {
        viewModelScope.launch {
            val logId = supplementRepository.logQuickCaffeine(mg, labelEn, labelUk, takenAt)
            if (logId > 0L) {
                _events.tryEmit(
                    StackSnackbarEvent.LoggedWithUndo(
                        logIds = listOf(logId),
                        itemNameEn = labelEn,
                        itemNameUk = labelUk
                    )
                )
            }
            clockTick.value++
        }
    }

    fun updateLogTime(logId: Long, newTakenAt: Instant, caffeineMgOverride: Int? = null) {
        viewModelScope.launch {
            supplementRepository.updateLogTime(logId, newTakenAt, caffeineMgOverride)
            clockTick.value++
        }
    }

    fun undoLogs(logIds: List<Long>) {
        viewModelScope.launch {
            supplementRepository.undoLogs(logIds)
            clockTick.value++
        }
    }

    fun saveSupplement(item: SupplementItemEntity, schedules: List<SupplementScheduleEntity>) {
        viewModelScope.launch {
            supplementRepository.saveSupplement(item, schedules)
            refreshNow()
        }
    }

    fun deleteSupplement(itemId: Long) {
        viewModelScope.launch {
            supplementRepository.deleteSupplement(itemId)
            refreshNow()
        }
    }

    fun restockSupplement(itemId: Long, addServings: Double) {
        viewModelScope.launch {
            supplementRepository.restock(itemId, addServings)
            _events.tryEmit(StackSnackbarEvent.Restocked)
            clockTick.value++
        }
    }

    fun setBedtimeMinutes(minutes: Int) {
        viewModelScope.launch {
            prefsRepo.setBedtimeMinutesOfDay(minutes)
            reminderScheduler.rescheduleAll()
            refreshNow()
        }
    }

    fun setRemindersEnabled(enabled: Boolean) {
        viewModelScope.launch {
            prefsRepo.setStackRemindersEnabled(enabled)
            reminderScheduler.rescheduleAll()
            refreshNow()
        }
    }

    fun setNagRemindersEnabled(enabled: Boolean) {
        viewModelScope.launch {
            prefsRepo.setStackReminderNagEnabled(enabled)
            reminderScheduler.reconcileActiveReminders()
            refreshNow()
        }
    }

    fun setNagIntervalMinutes(minutes: Int) {
        viewModelScope.launch {
            prefsRepo.setStackReminderNagIntervalMin(minutes)
            refreshNow()
        }
    }

    fun setNagMaxMinutes(minutes: Int) {
        viewModelScope.launch {
            prefsRepo.setStackReminderNagMaxMin(minutes)
            refreshNow()
        }
    }

    fun setSnoozeMinutes(minutes: Int) {
        viewModelScope.launch {
            prefsRepo.setStackReminderSnoozeMin(minutes)
            refreshNow()
        }
    }

    fun setReminderSoundPreset(preset: StackReminderSoundPreset) {
        viewModelScope.launch {
            prefsRepo.setStackReminderSoundPreset(preset)
        }
    }

    fun setReminderUseAlarmVolume(enabled: Boolean) {
        viewModelScope.launch {
            prefsRepo.setStackReminderUseAlarmVolume(enabled)
        }
    }

    fun setReminderInsistentRing(enabled: Boolean) {
        viewModelScope.launch {
            prefsRepo.setStackReminderInsistentRing(enabled)
        }
    }

    fun takeActiveReminderSession(session: ActiveStackReminderUi) {
        viewModelScope.launch {
            val targets = session.itemIds.indices.map { idx ->
                val itemId = session.itemIds[idx]
                val schedId = session.scheduleIds.getOrNull(idx)?.takeIf { it > 0L }
                itemId to schedId
            }
            if (targets.isNotEmpty()) {
                supplementRepository.logBatch(targets)
            }
            reminderScheduler.cancelActiveSession(session.minuteOfDay)
            refreshNow()
        }
    }

    fun snoozeActiveReminderSession(minuteOfDay: Int) {
        viewModelScope.launch {
            reminderScheduler.snoozeActiveSession(minuteOfDay)
            refreshNow()
        }
    }

    fun dismissActiveReminderSession(minuteOfDay: Int) {
        viewModelScope.launch {
            reminderScheduler.cancelActiveSession(minuteOfDay)
            refreshNow()
        }
    }

    fun scheduleTestReminder() {
        reminderScheduler.scheduleTestReminderIn5Sec()
        _events.tryEmit(StackSnackbarEvent.TestReminderScheduled)
    }

    fun scanSupplementBottleUri(uri: Uri, isUk: Boolean, tempCaptureFile: File? = null) {
        if (aiStackFlow.value.isScanningBottle) {
            PrivateCameraCapture.cleanupTempCapture(tempCaptureFile)
            return
        }
        viewModelScope.launch {
            aiStackFlow.value = aiStackFlow.value.copy(isScanningBottle = true, bottleScanError = null)
            val path = try {
                emrAttachmentStorage.importUriToVault(uri)
            } finally {
                PrivateCameraCapture.cleanupTempCapture(tempCaptureFile)
            }
            if (path == null) {
                aiStackFlow.value = aiStackFlow.value.copy(
                    isScanningBottle = false,
                    bottleScanError = if (isUk) "Не вдалося відкрити фото" else "Could not read image"
                )
                return@launch
            }
            try {
                aiCoachRepository.scanSupplementBottleLabel(path, isUk)
                    .onSuccess { draft ->
                        aiStackFlow.value = aiStackFlow.value.copy(
                            isScanningBottle = false,
                            scannedDraft = draft,
                            bottleScanError = null
                        )
                    }
                    .onFailure { err ->
                        aiStackFlow.value = aiStackFlow.value.copy(
                            isScanningBottle = false,
                            bottleScanError = err.message ?: "Scan error"
                        )
                    }
            } finally {
                emrAttachmentStorage.deleteAttachment(path)
            }
        }
    }

    fun dismissScannedBottle() {
        aiStackFlow.value = aiStackFlow.value.copy(scannedDraft = null, bottleScanError = null)
    }

    fun searchSupplementWeb(query: String, isUk: Boolean) {
        if (aiStackFlow.value.isSearchingWeb) return
        viewModelScope.launch {
            aiStackFlow.value = aiStackFlow.value.copy(isSearchingWeb = true, webSearchError = null)
            val stackNames = uiState.value.shelfItems.map { it.withSchedules.item.nameEn }
            val today = LocalDate.now()
            val activeMeds = runCatching {
                medicalRecordsRepository.observePrescriptions().firstOrNull()
                    .orEmpty()
                    .filter { it.deletedAt == null && (it.endDate == null || !it.endDate.isBefore(today)) }
                    .map { it.medicationName }
            }.getOrDefault(emptyList())
            val allergies = runCatching {
                medicalRecordsRepository.observeAllergies().firstOrNull()
                    .orEmpty()
                    .filter { it.deletedAt == null }
                    .map { it.substanceName }
            }.getOrDefault(emptyList())

            aiCoachRepository.checkSupplementWithWebSearch(
                query = query,
                stackNames = stackNames,
                activeMedNames = activeMeds,
                allergyNames = allergies,
                isUk = isUk
            ).onSuccess { res ->
                aiStackFlow.value = aiStackFlow.value.copy(
                    isSearchingWeb = false,
                    webSearchResult = res,
                    webSearchError = null
                )
            }.onFailure { err ->
                aiStackFlow.value = aiStackFlow.value.copy(
                    isSearchingWeb = false,
                    webSearchError = err.message ?: "Search error"
                )
            }
        }
    }

    fun dismissWebSearchResult() {
        aiStackFlow.value = aiStackFlow.value.copy(webSearchResult = null, webSearchError = null)
    }

    private data class CoreStackBundle(
        val allActive: List<SupplementWithSchedules>,
        val logs14d: List<SupplementLogEntity>,
        val prefs: UserPreferences,
        val todayNutrition: com.gymtracker.app.data.repo.DailyNutritionSummary,
        val recentFoodCaf: List<com.gymtracker.app.data.db.FoodLogEntity>
    )

    private data class WorkoutWeightBundle(
        val bws: List<com.gymtracker.app.data.db.BodyWeightEntity>,
        val scaleMap: Map<LocalDate, com.gymtracker.app.data.scale.ScaleReadingSnapshot>,
        val workouts: List<com.gymtracker.app.data.db.WorkoutFull>,
        val activeWorkout: com.gymtracker.app.data.db.WorkoutFull?
    )

    private data class StackAiState(
        val isScanningBottle: Boolean = false,
        val scannedDraft: ParsedSupplementBottleDraft? = null,
        val bottleScanError: String? = null,
        val isSearchingWeb: Boolean = false,
        val webSearchResult: WebSearchAdviceResult? = null,
        val webSearchError: String? = null
    )

    private data class VitalsWithLiveHr(
        val vitals: List<com.gymtracker.app.data.db.DailyVitalsEntity>,
        val todayHrSamples: List<HcHrSample>,
        val dailyHrByDate: Map<LocalDate, DailyHrCacheEntry>,
        val hcWorkoutWindowsToday: List<Pair<Instant, Instant>>
    )

    private data class ContextHealthBundle(
        val vitals: List<com.gymtracker.app.data.db.DailyVitalsEntity>,
        val todayHrSamples: List<HcHrSample>,
        val dailyHrByDate: Map<LocalDate, DailyHrCacheEntry>,
        val hcWorkoutWindowsToday: List<Pair<Instant, Instant>>,
        val labs: List<com.gymtracker.app.data.db.LabReportWithMarkers>,
        val events: List<com.gymtracker.app.data.db.HealthEventEntity>,
        val pain: List<com.gymtracker.app.data.db.BodyPainLogEntity>,
        val prescriptions: List<com.gymtracker.app.data.db.MedicalPrescriptionEntity>,
        val bws: List<com.gymtracker.app.data.db.BodyWeightEntity>,
        val scaleMap: Map<LocalDate, com.gymtracker.app.data.scale.ScaleReadingSnapshot>,
        val workouts: List<com.gymtracker.app.data.db.WorkoutFull>,
        val activeWorkout: com.gymtracker.app.data.db.WorkoutFull? = null
    )

    companion object {
        const val MIN_DAY_OFFSET: Int = -7
    }
}
