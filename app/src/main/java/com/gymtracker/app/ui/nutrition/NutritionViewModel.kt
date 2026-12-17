package com.gymtracker.app.ui.nutrition

import android.net.Uri
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gymtracker.app.data.ai.FoodAiParser
import com.gymtracker.app.data.ai.FoodParseStage
import com.gymtracker.app.data.ai.GeminiHttpException
import com.gymtracker.app.data.ai.ParsedFoodItem
import com.gymtracker.app.data.db.DailyVitalsEntity
import com.gymtracker.app.data.db.FoodLogEntity
import com.gymtracker.app.data.db.FoodLogSource
import com.gymtracker.app.data.db.MealType
import com.gymtracker.app.data.db.NutritionCatalogSeeder
import com.gymtracker.app.data.db.SavedFoodEntity
import com.gymtracker.app.data.db.WorkoutDao
import com.gymtracker.app.data.db.WorkoutFull
import com.gymtracker.app.data.health.CachedDailyActivity
import com.gymtracker.app.data.health.WatchActivityRepository
import com.gymtracker.app.data.prefs.NutritionGoalMode
import com.gymtracker.app.data.prefs.UserPreferences
import com.gymtracker.app.data.prefs.UserPreferencesRepository
import com.gymtracker.app.data.repo.DailyNutritionSummary
import com.gymtracker.app.data.repo.NutritionRepository
import com.gymtracker.app.data.repo.VitalsRepository
import com.gymtracker.app.data.scale.ScaleReadingSnapshot
import com.gymtracker.app.data.scale.ScaleReadingsRepository
import com.gymtracker.app.domain.AdaptiveEnergyRecommendation
import com.gymtracker.app.domain.DailyEnergyBalance
import com.gymtracker.app.domain.DailyEnergyBalanceCalculator
import com.gymtracker.app.domain.DayClockFlow
import com.gymtracker.app.domain.MealRecommendationEngine
import com.gymtracker.app.domain.MealRecommendationInput
import com.gymtracker.app.domain.MealRecommendationPlan
import com.gymtracker.app.domain.MealSuggestion
import com.gymtracker.app.domain.StackDayClock
import com.gymtracker.app.domain.StackProteinContribution
import com.gymtracker.app.ui.common.PrivateCameraCapture
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.util.UUID
import javax.inject.Inject
import javax.net.ssl.SSLException
import kotlin.math.roundToInt

enum class NutritionErrorKind {
    PARSE_EMPTY,
    IMAGE_READ_FAILED,
    AI_NETWORK_ERROR
}

enum class NutritionAiErrorKind {
    API_KEY_MISSING,
    API_KEY_INVALID,
    RATE_LIMITED,
    NETWORK_TIMEOUT,
    INVALID_ARGUMENT,
    SERVICE_UNAVAILABLE,
    EMPTY_IDEAS,
    GENERIC
}

data class NutritionAiError(
    val kind: NutritionAiErrorKind,
    val codeHint: String? = null
)

data class NutritionDraftItem(
    val key: String = UUID.randomUUID().toString(),
    val name: String,
    val grams: Double,
    val kcal: Double,
    val proteinG: Double,
    val fatG: Double,
    val carbsG: Double,
    val fiberG: Double = 0.0,
    val caffeineMg: Int = 0,
    val nameUk: String = "",
    val nameEn: String = "",
    val mealType: MealType = MealType.SNACK,
    val source: FoodLogSource = FoodLogSource.AI_TEXT,
    val matchedSavedFoodId: Long? = null,
    val baseGrams: Double = grams.coerceAtLeast(1.0),
    val baseKcal: Double = kcal,
    val baseProteinG: Double = proteinG,
    val baseFatG: Double = fatG,
    val baseCarbsG: Double = carbsG,
    val baseFiberG: Double = fiberG,
    val baseCaffeineMg: Int = caffeineMg
) {
    fun localizedName(isUk: Boolean): String =
        if (isUk) nameUk.ifBlank { name } else nameEn.ifBlank { name }

    fun scaledToGrams(newGrams: Double): NutritionDraftItem {
        val safeNew = newGrams.coerceAtLeast(1.0)
        val safeBase = baseGrams.coerceAtLeast(1.0)
        val ratio = safeNew / safeBase
        return copy(
            grams = round1(safeNew),
            kcal = round1(baseKcal * ratio),
            proteinG = round1(baseProteinG * ratio),
            fatG = round1(baseFatG * ratio),
            carbsG = round1(baseCarbsG * ratio),
            fiberG = round1(baseFiberG * ratio),
            caffeineMg = (baseCaffeineMg * ratio).roundToInt().coerceAtLeast(0)
        )
    }

    fun reanchored(): NutritionDraftItem = copy(
        baseGrams = grams.coerceAtLeast(1.0),
        baseKcal = kcal,
        baseProteinG = proteinG,
        baseFatG = fatG,
        baseCarbsG = carbsG,
        baseFiberG = fiberG,
        baseCaffeineMg = caffeineMg
    )

    fun toParsedFoodItem(): ParsedFoodItem = ParsedFoodItem(
        name = name.trim(),
        grams = grams.coerceAtLeast(1.0),
        kcal = kcal.coerceAtLeast(0.0),
        proteinG = proteinG.coerceAtLeast(0.0),
        fatG = fatG.coerceAtLeast(0.0),
        carbsG = carbsG.coerceAtLeast(0.0),
        fiberG = fiberG.coerceAtLeast(0.0),
        caffeineMg = caffeineMg.coerceAtLeast(0),
        nameUk = nameUk.trim().ifBlank { name.trim() },
        nameEn = nameEn.trim().ifBlank { name.trim() },
        mealType = mealType,
        source = source,
        matchedSavedFoodId = matchedSavedFoodId
    )

    companion object {
        fun fromParsed(item: ParsedFoodItem, fallbackMealType: MealType): NutritionDraftItem =
            NutritionDraftItem(
                name = item.name,
                grams = item.grams,
                kcal = item.kcal,
                proteinG = item.proteinG,
                fatG = item.fatG,
                carbsG = item.carbsG,
                fiberG = item.fiberG,
                caffeineMg = item.caffeineMg.coerceAtLeast(0),
                nameUk = item.nameUk.ifBlank { item.name },
                nameEn = item.nameEn.ifBlank { item.name },
                mealType = item.mealType ?: fallbackMealType,
                source = item.source,
                matchedSavedFoodId = item.matchedSavedFoodId
            )

        private fun round1(v: Double): Double = (v * 10.0).roundToInt() / 10.0
    }
}

data class NutritionUiState(
    val logicalToday: LocalDate = StackDayClock.logicalToday(),
    val selectedDate: LocalDate = logicalToday,
    val selectedDayOffset: Int = 0,
    val summary: DailyNutritionSummary = NutritionViewModel.emptySummary(logicalToday),
    val logsByMeal: Map<MealType, List<FoodLogEntity>> = emptyMap(),
    val mealKcalDistribution: Map<MealType, Double> = emptyMap(),
    val savedFoods: List<SavedFoodEntity> = emptyList(),
    val nutritionGoalMode: NutritionGoalMode = NutritionGoalMode.MAINTAIN,
    val targetKcal: Int = 2400,
    val targetProteinG: Int = 180,
    val targetFatG: Int = 75,
    val targetCarbsG: Int = 250,
    val targetFiberG: Int = 30,
    val targetWeightKg: Double? = null,
    val targetWeeklyWeightDeltaKg: Double = 0.0,
    val hasGeminiKey: Boolean = false,
    val quickInputText: String = "",
    val selectedMealType: MealType = NutritionViewModel.defaultMealTypeForTime(LocalTime.now()),
    val isParsingText: Boolean = false,
    val parseStage: FoodParseStage? = null,
    val isScanningPhoto: Boolean = false,
    val parseErrorKind: NutritionErrorKind? = null,
    val parseErrorDetail: String? = null,
    val parseErrorAi: NutritionAiError? = null,
    val previewDrafts: List<NutritionDraftItem> = emptyList(),
    val previewUsedOfflineFallback: Boolean = false,
    val previewModelUsed: String? = null,
    val showPreviewSheet: Boolean = false,
    val canRestoreLastDraft: Boolean = false,
    val lastDismissedDraftCount: Int = 0,
    val adaptiveEnergy: AdaptiveEnergyRecommendation? = null,
    val isLoadingAdaptiveEnergy: Boolean = false,
    val isTrainingDay: Boolean = false,
    val energyBalance: DailyEnergyBalance? = null,
    val mealRecommendationPlan: MealRecommendationPlan? = null,
    val aiMealIdeas: List<MealSuggestion> = emptyList(),
    val isLoadingAiMealIdeas: Boolean = false,
    val aiMealIdeasError: NutritionAiError? = null
)

sealed interface NutritionSnackbarEvent {
    data class LoggedItems(val count: Int) : NutritionSnackbarEvent
    data class DeletedLog(val logId: Long) : NutritionSnackbarEvent
    data class AppliedRecommendedKcal(val kcal: Int) : NutritionSnackbarEvent
    data object GoalsSaved : NutritionSnackbarEvent
}

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class NutritionViewModel @Inject constructor(
    private val nutritionRepository: NutritionRepository,
    private val catalogSeeder: NutritionCatalogSeeder,
    private val foodAiParser: FoodAiParser,
    private val prefsRepo: UserPreferencesRepository,
    private val photoEncoder: FoodPhotoEncoder,
    private val workoutDao: WorkoutDao,
    private val vitalsRepository: VitalsRepository,
    private val watchActivityRepository: WatchActivityRepository,
    private val scaleReadingsRepository: ScaleReadingsRepository,
    private val dayClockFlow: DayClockFlow
) : ViewModel() {

    private val clockTick = MutableStateFlow(0L)
    private val selectedDayOffsetFlow = MutableStateFlow(0)
    private val inputStateFlow = MutableStateFlow(InputState())
    private val adaptiveStateFlow = MutableStateFlow(AdaptiveState())
    private val aiIdeasStateFlow = MutableStateFlow(AiMealIdeasState())
    private var activeParseJob: Job? = null

    private val _events = MutableSharedFlow<NutritionSnackbarEvent>(extraBufferCapacity = 4)
    val events = _events.asSharedFlow()

    private val dateTriggerFlow = combine(dayClockFlow.logicalToday, clockTick, selectedDayOffsetFlow) { logicalToday, _, rawOffset ->
        val clamped = rawOffset.coerceIn(MIN_DAY_OFFSET, 0)
        val selectedDate = logicalToday.plusDays(clamped.toLong())
        DateSelection(logicalToday, selectedDate, clamped)
    }

    private val dailySummaryFlow = dateTriggerFlow.flatMapLatest { sel ->
        nutritionRepository.observeDailySummary(sel.selectedDate)
    }

    private val trainingDayFlow = combine(
        dateTriggerFlow,
        workoutDao.observeActiveWorkout(),
        workoutDao.observeCompletedWorkoutsFull()
    ) { dateSel, active, completed ->
        val zone = ZoneId.systemDefault()
        val targetDate = dateSel.selectedDate
        val activeOnDate = active != null &&
            StackDayClock.logicalDateFor(active.workout.startedAt, zone) == targetDate
        val completedOnDate = completed.any { wf ->
            !wf.workout.excludedFromStats &&
                StackDayClock.logicalDateFor(wf.workout.startedAt, zone) == targetDate
        }
        activeOnDate || completedOnDate
    }

    private val energySourcesFlow = combine(
        watchActivityRepository.dailyHistory,
        vitalsRepository.observeVitals(30),
        scaleReadingsRepository.readingsByDate,
        workoutDao.observeCompletedWorkoutsFull()
    ) { dailyWatch, vitals30d, scaleReadings, completedWorkouts ->
        EnergySources(dailyWatch, vitals30d, scaleReadings, completedWorkouts)
    }

    private val auxStateFlow = combine(
        adaptiveStateFlow,
        aiIdeasStateFlow,
        trainingDayFlow,
        energySourcesFlow
    ) { adaptive, aiIdeas, isTrainingDay, energySources ->
        AuxBundle(adaptive, aiIdeas, isTrainingDay, energySources)
    }

    private val domainStateFlow = combine(
        dateTriggerFlow,
        dailySummaryFlow,
        nutritionRepository.observeSavedFoods(),
        prefsRepo.preferences,
        auxStateFlow
    ) { dateSel, summary, savedFoods, prefs, aux ->
        val adaptive = aux.adaptive
        val aiIdeas = aux.aiIdeas
        val isTrainingDay = aux.isTrainingDay
        val mealOrder = listOf(MealType.BREAKFAST, MealType.LUNCH, MealType.DINNER, MealType.SNACK)
        val grouped = mealOrder.associateWith { meal ->
            summary.foodLogs.filter { it.mealType == meal }
        }.filterValues { it.isNotEmpty() }

        val distribution = mealOrder.associateWith { meal ->
            summary.foodLogs.filter { it.mealType == meal }.sumOf { it.kcal }
        }

        val mealPlan = MealRecommendationEngine.recommend(
            MealRecommendationInput(
                remainingKcal = prefs.targetKcal - summary.totalKcal,
                remainingProteinG = prefs.targetProteinG - summary.totalProteinG,
                remainingFatG = prefs.targetFatG - summary.totalFatG,
                remainingCarbsG = prefs.targetCarbsG - summary.totalCarbsG,
                remainingFiberG = prefs.targetFiberG - summary.totalFiberG,
                targetKcal = prefs.targetKcal,
                targetProteinG = prefs.targetProteinG,
                currentTime = LocalTime.now(),
                isTrainingDay = isTrainingDay,
                savedFoods = savedFoods
            )
        )

        val zone = ZoneId.systemDefault()
        val selectedDate = dateSel.selectedDate
        val bmrKcal = DailyEnergyBalanceCalculator.resolveBmrKcalForDate(
            date = selectedDate,
            scaleReadingsByDate = aux.energySources.scaleReadings,
            prefs = prefs
        )
        val watchActiveKcal = aux.energySources.dailyWatch
            .firstOrNull { it.dateIso == selectedDate.toString() }
            ?.activeKcal?.takeIf { it > 0.0 }
            ?: aux.energySources.vitals30d
                .firstOrNull { it.date == selectedDate && it.deletedAt == null }
                ?.activeKcal?.takeIf { it > 0.0 }
        val gymDelta = DailyEnergyBalanceCalculator
            .smartGymDeltaByDate(aux.energySources.completedWorkouts, zone)[selectedDate] ?: 0.0
        val energyBalance = DailyEnergyBalanceCalculator.calculate(
            date = selectedDate,
            bmrKcal = bmrKcal,
            watchActiveKcal = watchActiveKcal,
            smartGymDeltaKcal = gymDelta,
            intakeKcal = summary.totalKcal
        )

        NutritionUiState(
            logicalToday = dateSel.logicalToday,
            selectedDate = dateSel.selectedDate,
            selectedDayOffset = dateSel.offset,
            summary = summary,
            logsByMeal = grouped,
            mealKcalDistribution = distribution,
            savedFoods = savedFoods,
            nutritionGoalMode = prefs.nutritionGoalMode,
            targetKcal = prefs.targetKcal,
            targetProteinG = prefs.targetProteinG,
            targetFatG = prefs.targetFatG,
            targetCarbsG = prefs.targetCarbsG,
            targetFiberG = prefs.targetFiberG,
            targetWeightKg = prefs.targetWeightKg,
            targetWeeklyWeightDeltaKg = prefs.targetWeeklyWeightDeltaKg,
            hasGeminiKey = !prefs.geminiApiKey.isNullOrBlank(),
            adaptiveEnergy = adaptive.recommendation,
            isLoadingAdaptiveEnergy = adaptive.isLoading,
            isTrainingDay = isTrainingDay,
            energyBalance = energyBalance,
            mealRecommendationPlan = mealPlan,
            aiMealIdeas = aiIdeas.ideas,
            isLoadingAiMealIdeas = aiIdeas.isLoading,
            aiMealIdeasError = aiIdeas.error
        )
    }.flowOn(Dispatchers.Default)

    val uiState: StateFlow<NutritionUiState> = combine(
        domainStateFlow,
        inputStateFlow
    ) { domain, input ->
        domain.copy(
            quickInputText = input.quickInputText,
            selectedMealType = input.selectedMealType,
            isParsingText = input.isParsingText,
            parseStage = input.parseStage,
            isScanningPhoto = input.isScanningPhoto,
            parseErrorKind = input.parseErrorKind,
            parseErrorDetail = input.parseErrorDetail,
            parseErrorAi = input.parseErrorAi,
            previewDrafts = input.previewDrafts,
            previewUsedOfflineFallback = input.previewUsedOfflineFallback,
            previewModelUsed = input.previewModelUsed,
            showPreviewSheet = input.showPreviewSheet,
            canRestoreLastDraft = !input.showPreviewSheet && input.lastDismissedDrafts.isNotEmpty(),
            lastDismissedDraftCount = input.lastDismissedDrafts.size
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), NutritionUiState())

    init {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { catalogSeeder.seedIfNeeded() }
                .onFailure { err -> Log.w(TAG, "catalogSeeder.seedIfNeeded failed: ${err.message}", err) }
        }
        refreshNow()
    }

    fun refreshNow() {
        dayClockFlow.refresh()
        clockTick.value++
        refreshAdaptiveEnergy()
    }

    fun setSelectedDayOffset(offset: Int) {
        val clamped = offset.coerceIn(MIN_DAY_OFFSET, 0)
        if (selectedDayOffsetFlow.value != clamped) {
            selectedDayOffsetFlow.value = clamped
        }
    }

    fun goToPreviousDay() = setSelectedDayOffset(selectedDayOffsetFlow.value - 1)
    fun goToNextDay() = setSelectedDayOffset(selectedDayOffsetFlow.value + 1)
    fun goToToday() = setSelectedDayOffset(0)

    fun setQuickInputText(text: String) {
        inputStateFlow.update { it.copy(quickInputText = text, parseErrorKind = null, parseErrorDetail = null, parseErrorAi = null) }
    }

    fun setSelectedMealType(mealType: MealType) {
        inputStateFlow.update { it.copy(selectedMealType = mealType) }
    }

    fun clearParseError() {
        inputStateFlow.update { it.copy(parseErrorKind = null, parseErrorDetail = null, parseErrorAi = null) }
    }

    fun cancelFoodParsing() {
        activeParseJob?.cancel()
        activeParseJob = null
        inputStateFlow.update {
            it.copy(
                isParsingText = false,
                isScanningPhoto = false,
                parseStage = null
            )
        }
    }

    fun calculateFromText() {
        val cur = inputStateFlow.value
        val trimmed = cur.quickInputText.trim()
        if (trimmed.isBlank() || cur.isParsingText || cur.isScanningPhoto) return

        activeParseJob?.cancel()
        activeParseJob = viewModelScope.launch {
            inputStateFlow.update {
                it.copy(
                    isParsingText = true,
                    parseStage = FoodParseStage.CHECKING_CATALOG,
                    parseErrorKind = null,
                    parseErrorDetail = null,
                    parseErrorAi = null
                )
            }
            val result = runCatching {
                foodAiParser.parseText(
                    input = trimmed,
                    defaultMealType = cur.selectedMealType,
                    onStageChanged = { stage ->
                        inputStateFlow.update { it.copy(parseStage = stage) }
                    }
                )
            }.onFailure { err ->
                if (err is kotlinx.coroutines.CancellationException) throw err
                Log.w(TAG, "calculateFromText threw: ${err.message}", err)
            }.getOrNull()

            if (result == null || result.items.isEmpty()) {
                val warn = result?.warning
                val kind = if (isAiOrNetworkError(warn)) {
                    NutritionErrorKind.AI_NETWORK_ERROR
                } else {
                    NutritionErrorKind.PARSE_EMPTY
                }
                Log.w(TAG, "calculateFromText failed kind=$kind detail=$warn")
                inputStateFlow.update {
                    it.copy(
                        isParsingText = false,
                        parseStage = null,
                        parseErrorKind = kind,
                        parseErrorDetail = conciseDetail(warn),
                        parseErrorAi = if (kind == NutritionErrorKind.AI_NETWORK_ERROR) {
                            classifyAiErrorMessage(warn)
                        } else {
                            null
                        }
                    )
                }
                return@launch
            }

            val drafts = result.items.map {
                NutritionDraftItem.fromParsed(it, cur.selectedMealType)
            }
            inputStateFlow.update {
                it.copy(
                    isParsingText = false,
                    parseStage = null,
                    previewDrafts = drafts,
                    previewUsedOfflineFallback = result.usedOfflineFallback,
                    previewModelUsed = result.modelUsed,
                    showPreviewSheet = true,
                    lastDismissedDrafts = drafts,
                    lastDismissedUsedOfflineFallback = result.usedOfflineFallback,
                    lastDismissedModelUsed = result.modelUsed,
                    parseErrorKind = null,
                    parseErrorDetail = null,
                    parseErrorAi = null
                )
            }
        }
    }

    fun scanFoodPhoto(uri: Uri, tempCaptureFile: File? = null) {
        val cur = inputStateFlow.value
        if (cur.isScanningPhoto || cur.isParsingText) {
            PrivateCameraCapture.cleanupTempCapture(tempCaptureFile)
            return
        }

        activeParseJob?.cancel()
        activeParseJob = viewModelScope.launch {
            inputStateFlow.update {
                it.copy(isScanningPhoto = true, parseStage = FoodParseStage.CALCULATING_AI, parseErrorKind = null, parseErrorDetail = null, parseErrorAi = null)
            }
            Log.d(TAG, "scanFoodPhoto started uri=$uri")
            val encoded = try {
                photoEncoder.encodeUriToJpeg(uri)
            } finally {
                PrivateCameraCapture.cleanupTempCapture(tempCaptureFile)
            }
            if (encoded is FoodPhotoEncodeResult.Failure) {
                Log.w(TAG, "scanFoodPhoto decode failed: ${encoded.reason}")
                inputStateFlow.update {
                    it.copy(
                        isScanningPhoto = false,
                        parseStage = null,
                        parseErrorKind = NutritionErrorKind.IMAGE_READ_FAILED,
                        parseErrorDetail = conciseDetail(encoded.reason),
                        parseErrorAi = null
                    )
                }
                return@launch
            }

            val success = encoded as FoodPhotoEncodeResult.Success
            Log.d(TAG, "scanFoodPhoto decoded ${success.width}x${success.height} (${success.bytes.size} bytes), calling FoodAiParser.parseVision")

            val hint = cur.quickInputText.trim().takeIf { it.isNotBlank() }
            val result = runCatching {
                foodAiParser.parseVision(
                    imageParts = listOf(success.mimeType to success.bytes),
                    userHint = hint,
                    defaultMealType = cur.selectedMealType
                )
            }.onFailure { err ->
                if (err is kotlinx.coroutines.CancellationException) throw err
                Log.w(TAG, "scanFoodPhoto parseVision threw: ${err.message}", err)
            }.getOrNull()

            if (result == null || result.items.isEmpty()) {
                val warn = result?.warning
                val kind = if (isAiOrNetworkError(warn)) {
                    NutritionErrorKind.AI_NETWORK_ERROR
                } else {
                    NutritionErrorKind.PARSE_EMPTY
                }
                Log.w(TAG, "scanFoodPhoto failed kind=$kind detail=$warn")
                inputStateFlow.update {
                    it.copy(
                        isScanningPhoto = false,
                        parseStage = null,
                        parseErrorKind = kind,
                        parseErrorDetail = conciseDetail(warn),
                        parseErrorAi = if (kind == NutritionErrorKind.AI_NETWORK_ERROR) {
                            classifyAiErrorMessage(warn)
                        } else {
                            null
                        }
                    )
                }
                return@launch
            }

            Log.d(TAG, "scanFoodPhoto recognized ${result.items.size} item(s) via ${result.modelUsed ?: "offline"}")
            val drafts = result.items.map {
                NutritionDraftItem.fromParsed(it, cur.selectedMealType)
            }
            inputStateFlow.update {
                it.copy(
                    isScanningPhoto = false,
                    parseStage = null,
                    previewDrafts = drafts,
                    previewUsedOfflineFallback = result.usedOfflineFallback,
                    previewModelUsed = result.modelUsed,
                    showPreviewSheet = true,
                    lastDismissedDrafts = drafts,
                    lastDismissedUsedOfflineFallback = result.usedOfflineFallback,
                    lastDismissedModelUsed = result.modelUsed,
                    parseErrorKind = null,
                    parseErrorDetail = null,
                    parseErrorAi = null
                )
            }
        }
    }

    fun updatePreviewDraft(key: String, updated: NutritionDraftItem) {
        inputStateFlow.update { st ->
            st.copy(previewDrafts = st.previewDrafts.map { if (it.key == key) updated else it })
        }
    }

    fun removePreviewDraft(key: String) {
        inputStateFlow.update { st ->
            val remaining = st.previewDrafts.filterNot { it.key == key }
            st.copy(
                previewDrafts = remaining,
                showPreviewSheet = remaining.isNotEmpty()
            )
        }
    }

    fun addEmptyPreviewDraft() {
        inputStateFlow.update { st ->
            st.copy(
                previewDrafts = st.previewDrafts + NutritionDraftItem(
                    name = "",
                    grams = 100.0,
                    kcal = 0.0,
                    proteinG = 0.0,
                    fatG = 0.0,
                    carbsG = 0.0,
                    fiberG = 0.0,
                    mealType = st.selectedMealType,
                    source = FoodLogSource.MANUAL
                )
            )
        }
    }

    fun dismissPreview() {
        inputStateFlow.update {
            it.copy(
                showPreviewSheet = false,
                lastDismissedDrafts = it.previewDrafts.ifEmpty { it.lastDismissedDrafts },
                lastDismissedUsedOfflineFallback = if (it.previewDrafts.isNotEmpty()) it.previewUsedOfflineFallback else it.lastDismissedUsedOfflineFallback,
                lastDismissedModelUsed = if (it.previewDrafts.isNotEmpty()) it.previewModelUsed else it.lastDismissedModelUsed,
                previewDrafts = emptyList(),
                previewUsedOfflineFallback = false,
                previewModelUsed = null
            )
        }
    }

    fun restoreLastAiDraft() {
        inputStateFlow.update { st ->
            if (st.lastDismissedDrafts.isEmpty()) return@update st
            st.copy(
                previewDrafts = st.lastDismissedDrafts,
                previewUsedOfflineFallback = st.lastDismissedUsedOfflineFallback,
                previewModelUsed = st.lastDismissedModelUsed,
                showPreviewSheet = true
            )
        }
    }

    fun confirmAndSavePreview(upsertToCatalog: Boolean = true) {
        val cur = inputStateFlow.value
        val valid = cur.previewDrafts.filter { it.name.isNotBlank() && it.grams > 0.0 }
        if (valid.isEmpty()) return

        val targetDate = uiState.value.selectedDate
        val defaultMeal = cur.selectedMealType

        viewModelScope.launch {
            val inserted = nutritionRepository.logFoodItems(
                items = valid.map { it.toParsedFoodItem() },
                logicalDate = targetDate,
                defaultMealType = defaultMeal,
                loggedAt = resolvedLoggedAt(targetDate),
                upsertToCatalog = upsertToCatalog
            )
            inputStateFlow.update {
                it.copy(
                    quickInputText = "",
                    showPreviewSheet = false,
                    previewDrafts = emptyList(),
                    previewUsedOfflineFallback = false,
                    previewModelUsed = null,
                    lastDismissedDrafts = emptyList(),
                    lastDismissedUsedOfflineFallback = false,
                    lastDismissedModelUsed = null
                )
            }
            if (inserted.isNotEmpty()) {
                _events.tryEmit(NutritionSnackbarEvent.LoggedItems(inserted.size))
                refreshAdaptiveEnergy()
            }
        }
    }

    fun logFromSavedFood(
        savedFoodId: Long,
        grams: Double,
        mealType: MealType = inputStateFlow.value.selectedMealType
    ) {
        val targetDate = uiState.value.selectedDate
        viewModelScope.launch {
            val id = nutritionRepository.logFromSavedFood(
                savedFoodId = savedFoodId,
                grams = grams.coerceAtLeast(1.0),
                logicalDate = targetDate,
                mealType = mealType,
                loggedAt = resolvedLoggedAt(targetDate)
            )
            if (id != null) {
                _events.tryEmit(NutritionSnackbarEvent.LoggedItems(1))
                refreshAdaptiveEnergy()
            }
        }
    }

    fun updateSavedFood(entity: SavedFoodEntity) {
        viewModelScope.launch {
            nutritionRepository.updateSavedFood(entity)
        }
    }

    fun deleteSavedFood(savedFoodId: Long) {
        viewModelScope.launch {
            nutritionRepository.deleteSavedFood(savedFoodId)
        }
    }

    fun addManualFood(
        name: String,
        grams: Double,
        kcal: Double,
        proteinG: Double,
        fatG: Double,
        carbsG: Double,
        fiberG: Double,
        mealType: MealType,
        upsertToCatalog: Boolean = true,
        caffeineMg: Int = 0,
        loggedAtOverride: Instant? = null,
        logicalDateOverride: LocalDate? = null
    ) {
        val trimmed = name.trim()
        if (trimmed.isBlank()) return
        val targetDate = logicalDateOverride ?: uiState.value.selectedDate
        viewModelScope.launch {
            val inserted = nutritionRepository.logFoodItems(
                items = listOf(
                    ParsedFoodItem(
                        name = trimmed,
                        grams = grams.coerceAtLeast(1.0),
                        kcal = kcal.coerceAtLeast(0.0),
                        proteinG = proteinG.coerceAtLeast(0.0),
                        fatG = fatG.coerceAtLeast(0.0),
                        carbsG = carbsG.coerceAtLeast(0.0),
                        fiberG = fiberG.coerceAtLeast(0.0),
                        caffeineMg = caffeineMg.coerceAtLeast(0),
                        nameUk = trimmed,
                        nameEn = trimmed,
                        mealType = mealType,
                        source = FoodLogSource.MANUAL
                    )
                ),
                logicalDate = targetDate,
                defaultMealType = mealType,
                loggedAt = loggedAtOverride ?: resolvedLoggedAt(targetDate),
                upsertToCatalog = upsertToCatalog
            )
            if (inserted.isNotEmpty()) {
                _events.tryEmit(NutritionSnackbarEvent.LoggedItems(inserted.size))
                refreshAdaptiveEnergy()
            }
        }
    }

    fun updateFoodLog(entity: FoodLogEntity) {
        viewModelScope.launch {
            nutritionRepository.updateFoodLog(entity)
            refreshAdaptiveEnergy()
        }
    }

    fun deleteFoodLog(id: Long) {
        viewModelScope.launch {
            nutritionRepository.deleteFoodLog(id)
            _events.tryEmit(NutritionSnackbarEvent.DeletedLog(id))
            refreshAdaptiveEnergy()
        }
    }

    fun restoreFoodLog(id: Long) {
        viewModelScope.launch {
            nutritionRepository.restoreFoodLog(id)
            refreshAdaptiveEnergy()
        }
    }

    fun saveNutritionGoals(
        goalMode: NutritionGoalMode,
        targetKcal: Int,
        targetProteinG: Int,
        targetFatG: Int,
        targetCarbsG: Int,
        targetFiberG: Int,
        targetWeightKg: Double?,
        targetWeeklyWeightDeltaKg: Double
    ) {
        viewModelScope.launch {
            prefsRepo.setNutritionTargets(
                goalMode = goalMode,
                targetKcal = targetKcal,
                targetProteinG = targetProteinG,
                targetFatG = targetFatG,
                targetCarbsG = targetCarbsG,
                targetFiberG = targetFiberG,
                targetWeightKg = targetWeightKg,
                targetWeeklyWeightDeltaKg = targetWeeklyWeightDeltaKg
            )
            _events.tryEmit(NutritionSnackbarEvent.GoalsSaved)
            refreshAdaptiveEnergy()
        }
    }

    fun applyRecommendedKcal() {
        val rec = adaptiveStateFlow.value.recommendation?.recommendedKcal ?: return
        viewModelScope.launch {
            prefsRepo.setTargetKcal(rec)
            _events.tryEmit(NutritionSnackbarEvent.AppliedRecommendedKcal(rec))
            refreshAdaptiveEnergy()
        }
    }

    fun refreshAdaptiveEnergy() {
        viewModelScope.launch {
            adaptiveStateFlow.update { it.copy(isLoading = true) }
            val result = runCatching {
                nutritionRepository.computeAdaptiveEnergy(
                    referenceDate = StackDayClock.logicalToday()
                )
            }.getOrNull()
            adaptiveStateFlow.value = AdaptiveState(
                recommendation = result,
                isLoading = false
            )
        }
    }

    fun generateAiMealIdeas(isUk: Boolean) {
        if (aiIdeasStateFlow.value.isLoading) return
        val st = uiState.value
        val plan = st.mealRecommendationPlan
        val nextSlot = plan?.nextMealSlot ?: MealRecommendationEngine.inferNextMealSlot(LocalTime.now())
        val isLateNight = plan?.isLateNight ?: MealRecommendationEngine.isLateNight(LocalTime.now())

        viewModelScope.launch {
            aiIdeasStateFlow.update { it.copy(isLoading = true, error = null) }
            foodAiParser.suggestMealsWithAi(
                remainingKcal = st.targetKcal - st.summary.totalKcal,
                remainingProteinG = st.targetProteinG - st.summary.totalProteinG,
                remainingFatG = st.targetFatG - st.summary.totalFatG,
                remainingCarbsG = st.targetCarbsG - st.summary.totalCarbsG,
                remainingFiberG = st.targetFiberG - st.summary.totalFiberG,
                nextMealSlot = nextSlot,
                isTrainingDay = st.isTrainingDay,
                isLateNight = isLateNight,
                isUk = isUk
            ).onSuccess { ideas ->
                aiIdeasStateFlow.value = AiMealIdeasState(
                    ideas = ideas,
                    isLoading = false,
                    error = null
                )
            }.onFailure { err ->
                aiIdeasStateFlow.update {
                    it.copy(
                        isLoading = false,
                        error = classifyAiError(err)
                    )
                }
            }
        }
    }

    fun openMealSuggestionInPreview(suggestion: MealSuggestion, isUk: Boolean) {
        val localizedName = if (isUk) suggestion.nameUk else suggestion.nameEn
        val source = when {
            suggestion.fromCatalog -> FoodLogSource.CATALOG
            suggestion.isAiIdea -> FoodLogSource.AI_TEXT
            else -> FoodLogSource.MANUAL
        }
        val draft = NutritionDraftItem(
            name = localizedName,
            grams = suggestion.grams,
            kcal = suggestion.kcal,
            proteinG = suggestion.proteinG,
            fatG = suggestion.fatG,
            carbsG = suggestion.carbsG,
            fiberG = suggestion.fiberG,
            mealType = suggestion.mealType,
            source = source,
            matchedSavedFoodId = suggestion.savedFoodId
        )
        inputStateFlow.update {
            it.copy(
                selectedMealType = suggestion.mealType,
                previewDrafts = listOf(draft),
                previewUsedOfflineFallback = !suggestion.isAiIdea,
                previewModelUsed = null,
                showPreviewSheet = true,
                parseErrorKind = null,
                parseErrorDetail = null
            )
        }
    }

    fun logMealSuggestionDirectly(suggestion: MealSuggestion, isUk: Boolean) {
        val savedId = suggestion.savedFoodId
        if (savedId != null) {
            logFromSavedFood(
                savedFoodId = savedId,
                grams = suggestion.grams,
                mealType = suggestion.mealType
            )
            return
        }
        val localizedName = if (isUk) suggestion.nameUk else suggestion.nameEn
        val targetDate = uiState.value.selectedDate
        val source = if (suggestion.isAiIdea) FoodLogSource.AI_TEXT else FoodLogSource.MANUAL
        viewModelScope.launch {
            val inserted = nutritionRepository.logFoodItems(
                items = listOf(
                    ParsedFoodItem(
                        name = localizedName,
                        grams = suggestion.grams.coerceAtLeast(1.0),
                        kcal = suggestion.kcal.coerceAtLeast(0.0),
                        proteinG = suggestion.proteinG.coerceAtLeast(0.0),
                        fatG = suggestion.fatG.coerceAtLeast(0.0),
                        carbsG = suggestion.carbsG.coerceAtLeast(0.0),
                        fiberG = suggestion.fiberG.coerceAtLeast(0.0),
                        mealType = suggestion.mealType,
                        source = source
                    )
                ),
                logicalDate = targetDate,
                defaultMealType = suggestion.mealType,
                loggedAt = resolvedLoggedAt(targetDate),
                upsertToCatalog = true
            )
            if (inserted.isNotEmpty()) {
                _events.tryEmit(NutritionSnackbarEvent.LoggedItems(inserted.size))
                refreshAdaptiveEnergy()
            }
        }
    }

    private fun resolvedLoggedAt(logicalDate: LocalDate): Instant =
        StackDayClock.defaultTakenAtForLogicalDate(
            selectedLogicalDate = logicalDate,
            scheduledTime = null,
            now = Instant.now(),
            zoneId = ZoneId.systemDefault()
        )

    private data class DateSelection(
        val logicalToday: LocalDate,
        val selectedDate: LocalDate,
        val offset: Int
    )

    private data class InputState(
        val quickInputText: String = "",
        val selectedMealType: MealType = NutritionViewModel.defaultMealTypeForTime(LocalTime.now()),
        val isParsingText: Boolean = false,
        val parseStage: FoodParseStage? = null,
        val isScanningPhoto: Boolean = false,
        val parseErrorKind: NutritionErrorKind? = null,
        val parseErrorDetail: String? = null,
        val parseErrorAi: NutritionAiError? = null,
        val previewDrafts: List<NutritionDraftItem> = emptyList(),
        val previewUsedOfflineFallback: Boolean = false,
        val previewModelUsed: String? = null,
        val showPreviewSheet: Boolean = false,
        val lastDismissedDrafts: List<NutritionDraftItem> = emptyList(),
        val lastDismissedUsedOfflineFallback: Boolean = false,
        val lastDismissedModelUsed: String? = null
    )

    private data class AdaptiveState(
        val recommendation: AdaptiveEnergyRecommendation? = null,
        val isLoading: Boolean = false
    )

    private data class AiMealIdeasState(
        val ideas: List<MealSuggestion> = emptyList(),
        val isLoading: Boolean = false,
        val error: NutritionAiError? = null
    )

    private data class EnergySources(
        val dailyWatch: List<CachedDailyActivity>,
        val vitals30d: List<DailyVitalsEntity>,
        val scaleReadings: Map<LocalDate, ScaleReadingSnapshot>,
        val completedWorkouts: List<WorkoutFull>
    )

    private data class AuxBundle(
        val adaptive: AdaptiveState,
        val aiIdeas: AiMealIdeasState,
        val isTrainingDay: Boolean,
        val energySources: EnergySources
    )

    companion object {
        private const val TAG = "NutritionViewModel"
        const val MIN_DAY_OFFSET: Int = -30

        private val ROUTER_MODEL_HTTP_REGEX = Regex("""([A-Za-z0-9._-]+)\s*->\s*HTTP\s*(\d{3})""")
        private val HTTP_CODE_REGEX = Regex("""HTTP\s*(\d{3})""")

        internal fun classifyAiError(error: Throwable?): NutritionAiError {
            if (error == null) return NutritionAiError(NutritionAiErrorKind.GENERIC)
            var geminiEx: GeminiHttpException? = null
            var isNetwork = false
            var cur: Throwable? = error
            while (cur != null) {
                if (cur is GeminiHttpException && geminiEx == null) {
                    geminiEx = cur
                }
                if (cur is UnknownHostException ||
                    cur is ConnectException ||
                    cur is SocketTimeoutException ||
                    cur is SSLException
                ) {
                    isNetwork = true
                }
                cur = cur.cause
            }

            if (geminiEx != null) {
                val hint = listOfNotNull(
                    geminiEx.modelId?.takeIf { it.isNotBlank() },
                    "HTTP ${geminiEx.httpCode}"
                ).joinToString(" • ").ifBlank { null }
                val kind = when {
                    geminiEx.isAuthOrKeyError -> NutritionAiErrorKind.API_KEY_INVALID
                    geminiEx.httpCode == 429 -> NutritionAiErrorKind.RATE_LIMITED
                    geminiEx.httpCode == 400 -> NutritionAiErrorKind.INVALID_ARGUMENT
                    geminiEx.httpCode == 404 || geminiEx.httpCode == 500 || geminiEx.httpCode == 503 ->
                        NutritionAiErrorKind.SERVICE_UNAVAILABLE
                    else -> NutritionAiErrorKind.GENERIC
                }
                return NutritionAiError(kind = kind, codeHint = hint)
            }

            if (isNetwork) {
                return NutritionAiError(NutritionAiErrorKind.NETWORK_TIMEOUT)
            }

            return classifyAiErrorMessage(error.message)
        }

        internal fun classifyAiErrorMessage(rawMessage: String?): NutritionAiError {
            val msg = rawMessage?.trim().orEmpty()
            if (msg.isBlank()) return NutritionAiError(NutritionAiErrorKind.GENERIC)
            val low = msg.lowercase()

            val routerMatch = ROUTER_MODEL_HTTP_REGEX.findAll(msg).lastOrNull()
            val codeFromMsg = routerMatch?.groupValues?.getOrNull(2)?.toIntOrNull()
                ?: HTTP_CODE_REGEX.find(msg)?.groupValues?.getOrNull(1)?.toIntOrNull()
            val modelFromMsg = routerMatch?.groupValues?.getOrNull(1)?.takeIf { it.isNotBlank() }
            val hint = when {
                modelFromMsg != null && codeFromMsg != null -> "$modelFromMsg • HTTP $codeFromMsg"
                codeFromMsg != null -> "HTTP $codeFromMsg"
                else -> null
            }

            val kind = when {
                low.contains("not configured") || low.contains("api key is empty") ->
                    NutritionAiErrorKind.API_KEY_MISSING
                low.contains("api_key_invalid") ||
                    low.contains("api key not valid") ||
                    low.contains("api key expired") ||
                    codeFromMsg == 401 ||
                    codeFromMsg == 403 ->
                    NutritionAiErrorKind.API_KEY_INVALID
                low.contains("no meal ideas") || low.contains("підібрати ідеї страв") ->
                    NutritionAiErrorKind.EMPTY_IDEAS
                codeFromMsg == 429 || low.contains("quota") || low.contains("resource_exhausted") || low.contains("rate limit") ->
                    NutritionAiErrorKind.RATE_LIMITED
                low.contains("timeout") ||
                    low.contains("timed out") ||
                    low.contains("unknownhost") ||
                    low.contains("connect") ||
                    low.contains("ssl") ->
                    NutritionAiErrorKind.NETWORK_TIMEOUT
                codeFromMsg == 400 || low.contains("invalid argument") || low.contains("invalid_argument") ->
                    NutritionAiErrorKind.INVALID_ARGUMENT
                codeFromMsg == 404 || codeFromMsg == 500 || codeFromMsg == 503 || low.contains("unavailable") || low.contains("overloaded") ->
                    NutritionAiErrorKind.SERVICE_UNAVAILABLE
                else -> NutritionAiErrorKind.GENERIC
            }
            return NutritionAiError(kind = kind, codeHint = hint)
        }

        private fun isAiOrNetworkError(warning: String?): Boolean {
            if (warning.isNullOrBlank()) return false
            val low = warning.lowercase()
            return low.contains("http") ||
                low.contains("api key") ||
                low.contains("gemini") ||
                low.contains("timeout") ||
                low.contains("timed out") ||
                low.contains("unknownhost") ||
                low.contains("connect") ||
                low.contains("i/o error") ||
                low.contains("socket") ||
                low.contains("failed for role")
        }

        private fun conciseDetail(raw: String?): String? =
            raw?.trim()?.replace(Regex("\\s+"), " ")?.takeIf { it.isNotBlank() }?.take(140)

        fun defaultMealTypeForTime(time: LocalTime): MealType = when {
            time.hour in 4..10 -> MealType.BREAKFAST
            time.hour in 11..15 -> MealType.LUNCH
            time.hour in 16..20 -> MealType.DINNER
            else -> MealType.SNACK
        }

        fun scaleSavedFoodMacros(food: SavedFoodEntity, grams: Double): ScaledSavedFoodPreview {
            val safeGrams = grams.coerceAtLeast(1.0)
            val factor = safeGrams / 100.0
            return ScaledSavedFoodPreview(
                grams = round1(safeGrams),
                kcal = round1(food.kcalPer100g * factor),
                proteinG = round1(food.proteinPer100g * factor),
                fatG = round1(food.fatPer100g * factor),
                carbsG = round1(food.carbsPer100g * factor),
                fiberG = round1(food.fiberPer100g * factor),
                caffeineMg = (food.caffeineMg * factor).roundToInt().coerceAtLeast(0)
            )
        }

        internal fun emptySummary(date: LocalDate): DailyNutritionSummary = DailyNutritionSummary(
            logicalDate = date,
            foodLogs = emptyList(),
            foodKcal = 0.0,
            foodProteinG = 0.0,
            foodFatG = 0.0,
            foodCarbsG = 0.0,
            foodFiberG = 0.0,
            foodCaffeineMg = 0,
            stackProteinContribution = StackProteinContribution(),
            totalKcal = 0.0,
            totalProteinG = 0.0,
            totalFatG = 0.0,
            totalCarbsG = 0.0,
            totalFiberG = 0.0
        )

        private fun round1(v: Double): Double = (v * 10.0).roundToInt() / 10.0
    }
}

data class ScaledSavedFoodPreview(
    val grams: Double,
    val kcal: Double,
    val proteinG: Double,
    val fatG: Double,
    val carbsG: Double,
    val fiberG: Double,
    val caffeineMg: Int = 0
)
