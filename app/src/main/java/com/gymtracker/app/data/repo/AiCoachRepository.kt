package com.gymtracker.app.data.repo

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.pdf.PdfRenderer
import android.media.ExifInterface
import android.os.ParcelFileDescriptor
import com.gymtracker.app.data.ai.AiModelRouter
import com.gymtracker.app.data.ai.AiTaskRole
import com.gymtracker.app.data.ai.GroundingSource
import com.gymtracker.app.data.db.BodyWeightDao
import com.gymtracker.app.data.db.DailyVitalsDao
import com.gymtracker.app.data.db.ExerciseDao
import com.gymtracker.app.data.db.ExerciseType
import com.gymtracker.app.data.db.OneRmFormula
import com.gymtracker.app.data.db.PeriodicReportDao
import com.gymtracker.app.data.db.PeriodicReportEntity
import com.gymtracker.app.data.db.ReportPeriodType
import com.gymtracker.app.data.db.RoutineDayWithExercises
import com.gymtracker.app.data.db.SetType
import com.gymtracker.app.data.db.SupplementCategory
import com.gymtracker.app.data.db.SupplementUnit
import com.gymtracker.app.data.db.SyncState
import com.gymtracker.app.data.db.WorkoutDao
import com.gymtracker.app.data.prefs.AiCoachMood
import com.gymtracker.app.data.prefs.UserPreferencesRepository
import com.gymtracker.app.data.scale.ScaleReadingsRepository
import com.gymtracker.app.domain.AiPayloadBuilder
import com.gymtracker.app.domain.CaffeineDose
import com.gymtracker.app.domain.CaffeineHalfLifeEngine
import com.gymtracker.app.domain.EffectiveLoadCalculator
import com.gymtracker.app.domain.MesocycleState
import com.gymtracker.app.domain.MuscleRecoveryEngine
import com.gymtracker.app.domain.OneRmEngine
import com.gymtracker.app.domain.PrEngine
import com.gymtracker.app.domain.PreWorkoutFuelingEngine
import com.gymtracker.app.domain.ReadinessEngine
import com.gymtracker.app.domain.RecoveryMuscleGroup
import com.gymtracker.app.domain.StackDayClock
import com.gymtracker.app.domain.TargetBadgeTag
import com.gymtracker.app.domain.TrainingInsightsEngine
import com.gymtracker.app.domain.TrainingPeriodizationEngine
import com.gymtracker.app.domain.WorkoutHealthContext
import com.gymtracker.app.domain.WorkoutHealthSafetyEngine
import com.gymtracker.app.domain.WorkoutSetFilter
import com.gymtracker.app.domain.ai.AiClinicalPromptPolicy
import com.gymtracker.app.domain.ai.StructuredAiParser
import com.gymtracker.app.domain.ai.StructuredWorkoutRecap
import com.gymtracker.app.domain.ai.WorkoutRecapCard
import com.gymtracker.app.domain.ai.WorkoutRecapCardCategory
import com.gymtracker.app.domain.ai.WorkoutRecapGoalImpact
import com.gymtracker.app.domain.ai.WorkoutRecapNextTarget
import com.gymtracker.app.domain.holistic.HolisticHealthSnapshotBuilder
import com.gymtracker.app.domain.holistic.SupplementLabGapEngine
import com.gymtracker.app.work.CloudSyncWorker
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import java.io.ByteArrayOutputStream
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.roundToInt

data class PreWorkoutBriefing(
    val title: String,
    val readinessTag: String,
    val summaryMarkdown: String,
    val actionBullets: List<String>,
    val usedAi: Boolean,
    val modelUsed: String? = null,
    val effectiveMood: AiCoachMood? = null
)

@Serializable
data class ExerciseTechniqueGuide(
    val setupSteps: List<String> = emptyList(),
    val executionSteps: List<String> = emptyList(),
    val breathingCue: String = "",
    val commonMistakes: List<String> = emptyList(),
    val painTip: String? = null,
    val modelUsed: String? = null
)

@Serializable
data class ActiveExerciseAiTarget(
    val exerciseId: Long,
    val targetWeightKg: Double? = null,
    val targetRepsMin: Int = 8,
    val targetRepsMax: Int = 10,
    val targetSets: Int = 3,
    val targetRir: Int = 2,
    val badgeTag: String = TargetBadgeTag.HOLD_CONSOLIDATE.name,
    val shortReason: String = "",
    val safetyHeadline: String? = null,
    val extraRestSec: Int = 0,
    val suggestedSwapExerciseId: Long? = null,
    val suggestedSwapName: String? = null
)

@Serializable
data class ActiveWorkoutAiPlan(
    val workoutId: Long,
    val effectiveMood: String = AiCoachMood.SUPPORTIVE.name,
    val phaseLabel: String = "",
    val sessionHeadline: String = "",
    val usedAi: Boolean = false,
    val modelUsed: String? = null,
    val targets: List<ActiveExerciseAiTarget> = emptyList()
)

@Serializable
data class PostWorkoutAiRecap(
    val workoutId: Long,
    val effectiveMood: String = AiCoachMood.SUPPORTIVE.name,
    val verdict: String = "",
    val cnsAndHealth: String = "",
    val nextSessionBullets: List<String> = emptyList(),
    val usedAi: Boolean = false,
    val modelUsed: String? = null
)

data class ParsedSupplementBottleDraft(
    val nameEn: String,
    val nameUk: String,
    val category: SupplementCategory,
    val defaultDose: Double,
    val unit: SupplementUnit,
    val servingsRemaining: Double?,
    val caffeineMg: Int?,
    val notes: String?,
    val modelUsed: String
)

data class WebSearchAdviceResult(
    val markdown: String,
    val sources: List<GroundingSource>,
    val modelUsed: String
)

data class DeepMedicalAnalysisResult(
    val markdown: String,
    val modelUsed: String
)

@Singleton
class AiCoachRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val periodicReportDao: PeriodicReportDao,
    private val exerciseDao: ExerciseDao,
    private val workoutDao: WorkoutDao,
    private val aiModelRouter: AiModelRouter,
    private val prefsRepo: UserPreferencesRepository,
    private val workoutRepository: WorkoutRepository,
    private val dailyVitalsDao: DailyVitalsDao,
    private val labsRepository: LabsRepository,
    private val healthJournalRepository: HealthJournalRepository,
    private val medicalRecordsRepository: MedicalRecordsRepository,
    private val supplementRepository: SupplementRepository,
    private val scaleReadingsRepository: ScaleReadingsRepository,
    private val bodyWeightDao: BodyWeightDao,
    private val nutritionRepository: NutritionRepository,
    private val vitalsRepository: VitalsRepository
) {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    fun observeReports(): Flow<List<PeriodicReportEntity>> = periodicReportDao.observeAll()

    suspend fun deleteReport(id: Long) = withContext(Dispatchers.IO) {
        periodicReportDao.softDelete(id, Instant.now())
        CloudSyncWorker.enqueueDebouncedIncremental(context)
    }

    suspend fun generatePeriodicReport(
        periodType: ReportPeriodType,
        isUk: Boolean
    ): Result<PeriodicReportEntity> = withContext(Dispatchers.IO) {
        runCatching {
            val prefs = prefsRepo.getOnce()
            val zone = ZoneId.systemDefault()
            val now = Instant.now()
            val today = LocalDate.now(zone)
            val periodDays = if (periodType == ReportPeriodType.WEEKLY) 7 else 30

            val completed = workoutRepository.observeCompletedWorkouts().first()
                .filter { !it.workout.excludedFromStats && !it.workout.isInProgress && it.workout.deletedAt == null }
            val vitals = dailyVitalsDao.getAllOnce().filter { it.deletedAt == null }
            val scaleMap = scaleReadingsRepository.readingsByDate.first()
            val bodyWeights = bodyWeightDao.getAllAsc().filter { it.deletedAt == null && !it.flaggedOutlier }
            val logs = supplementRepository.observeLogsSince(now.minusSeconds(90L * 86400L)).first()
            val stack = supplementRepository.observeAllActiveStack().first()
            val pain = healthJournalRepository.observeActivePainLogs(72).first()
            val events = healthJournalRepository.observeEvents().first()
            val labs = labsRepository.observeReportsWithMarkers().first()
            val prescriptions = medicalRecordsRepository.observePrescriptions().first()
            val cases = medicalRecordsRepository.observeCases().first()
            val allergies = medicalRecordsRepository.observeAllergies().first()
            val allExercises = exerciseDao.getAllOnce()
            val foodLogs = nutritionRepository.getFoodLogsRangeOnce(today.minusDays(90), today)

            val injuredMap = prefs.injuredMuscles.mapNotNull { (k, iso) ->
                val grp = runCatching { RecoveryMuscleGroup.valueOf(k) }.getOrNull() ?: return@mapNotNull null
                val d = runCatching { LocalDate.parse(iso) }.getOrNull() ?: today
                grp to d
            }.toMap()
            val bwKg = scaleMap.entries.maxByOrNull { it.key }?.value?.weightKg
                ?: bodyWeights.lastOrNull()?.kg
                ?: prefs.defaultBodyWeightKg
            val latestScale = scaleMap.entries.maxByOrNull { it.key }?.value

            val latestVit = vitals.maxByOrNull { it.date }
            val latestSleep = latestVit?.sleepMinutes
            val latestEff = latestVit?.sleepEfficiencyPct
            val latestRest = latestVit?.let {
                val act = (it.sleepDeepMinutes ?: 0) + (it.sleepLightMinutes ?: 0) + (it.sleepRemMinutes ?: 0)
                if (act > 0 && it.sleepDeepMinutes != null && it.sleepRemMinutes != null) {
                    (it.sleepDeepMinutes + it.sleepRemMinutes) * 100.0 / act
                } else null
            }
            val recovery = MuscleRecoveryEngine.computeRecoveryState(
                completedWorkouts = completed,
                now = now,
                injuredMuscles = injuredMap,
                sleepMinutesLastNight = latestSleep,
                formula = prefs.preferredFormula,
                bodyweightKg = bwKg,
                sleepEfficiencyPct = latestEff,
                restorativeSharePct = latestRest,
                spo2Odi3 = latestVit?.spo2Odi3
            )
            val holisticSnapshot = HolisticHealthSnapshotBuilder.build(
                completedWorkouts = completed,
                vitals = vitals,
                scaleReadings = scaleMap,
                bodyWeights = bodyWeights,
                supplementStack = stack,
                supplementLogs = logs,
                labReports = labs,
                healthEvents = events,
                painLogs = pain,
                prescriptions = prescriptions,
                medicalCases = cases,
                allergies = allergies,
                allExercises = allExercises,
                exerciseGoalsKg = prefs.exerciseGoalsKg,
                trainingCycleConfig = prefs.trainingCycleConfig,
                preferredFormula = prefs.preferredFormula,
                defaultBodyWeightKg = bwKg,
                bedtimeMinutesOfDay = prefs.bedtimeMinutesOfDay,
                caffeineHalfLifeHours = prefs.caffeineHalfLifeHours,
                caffeineSleepThresholdMg = prefs.caffeineSleepThresholdMg,
                foodLogs = foodLogs,
                nutritionGoalMode = prefs.nutritionGoalMode,
                targetKcal = prefs.targetKcal,
                targetProteinG = prefs.targetProteinG,
                targetWeeklyWeightDeltaKg = prefs.targetWeeklyWeightDeltaKg,
                isMale = prefs.isMale,
                periodDays = periodDays,
                now = now,
                zoneId = zone
            )
            val gapItems = SupplementLabGapEngine.evaluate(holisticSnapshot)
            val snapshot = TrainingInsightsEngine.analyzeFromHolistic(
                holistic = holisticSnapshot,
                completedWorkouts = completed,
                vitals = vitals,
                scaleReadings = scaleMap,
                bodyWeights = bodyWeights,
                supplementLogs = logs,
                supplementStack = stack,
                activePainLogs = pain,
                now = now,
                zoneId = zone
            )

            val mesocycle = holisticSnapshot.training.mesocycle ?: TrainingPeriodizationEngine.resolveMesocycleState(
                config = prefs.trainingCycleConfig,
                today = today,
                readinessPercent = recovery.overallReadinessPercent
            )

            val ageYears = (today.year - prefs.birthYear).coerceIn(14, 95)
            val metricsJson = AiPayloadBuilder.buildPeriodicMetricsJson(
                snapshot = snapshot,
                periodType = periodType,
                vitals = vitals,
                recovery = recovery,
                labs = labs,
                stack = stack,
                ageYears = ageYears,
                isMale = prefs.isMale,
                heightCm = prefs.heightCm,
                weightKg = bwKg,
                fatPercent = latestScale?.fatPercent ?: bodyWeights.lastOrNull()?.fatPercent,
                lbmKg = latestScale?.leanBodyMassKg,
                holisticSnapshot = holisticSnapshot,
                stackOptimizations = gapItems
            )

            val cycleNote = if (mesocycle.enabled) {
                "Active mesocycle: focus=${mesocycle.focus.name}, week=${mesocycle.weekNumber}/${mesocycle.totalWeeks}, phase=${mesocycle.phase.name}, " +
                    "priorityExercise=${mesocycle.priorityExerciseNameEn ?: "none"}, goalKg=${mesocycle.priorityGoalKg ?: "none"}."
            } else ""

            val offlineStructured = StructuredAiParser.buildOfflineStructuredPeriodicReport(
                snapshot = holisticSnapshot,
                gapItems = gapItems,
                periodType = periodType,
                isUk = isUk
            )

            // P0 Clinical Boundary: Periodic reports (Training + Sleep + Stack + Labs) NEVER use AiCoachMood or relaxedSafety=true.
            val apiKey = prefs.geminiApiKey?.takeIf { it.isNotBlank() }
            val finalReport = if (apiKey != null) {
                val promptSpec = AiClinicalPromptPolicy.buildPeriodicReportPrompt(
                    periodType = periodType,
                    metricsJson = metricsJson,
                    cycleNote = cycleNote,
                    isUk = isUk
                )
                val routedResult = aiModelRouter.generateText(
                    role = AiTaskRole.DEEP_ANALYSIS,
                    systemPrompt = promptSpec.systemPrompt,
                    userPrompt = promptSpec.userPrompt,
                    jsonMode = promptSpec.jsonMode,
                    relaxedSafety = promptSpec.relaxedSafety,
                    temperature = 0.25,
                    maxOutputTokens = 8192
                )
                val failureReason = routedResult.exceptionOrNull()?.message?.take(120)
                routedResult.onFailure { err ->
                    android.util.Log.w("AiCoachRepository", "generatePeriodicReport Gemini call failed; falling back to offline builder: ${err.message}", err)
                }
                val routed = routedResult.getOrNull()

                if (routed != null && routed.text.isNotBlank()) {
                    val parsed = StructuredAiParser.parsePeriodicReport(
                        rawSummary = routed.text,
                        startDate = snapshot.startDate,
                        endDate = snapshot.endDate,
                        periodType = periodType,
                        isUk = isUk,
                        usedAi = true,
                        modelUsed = routed.modelUsed,
                        offlineFallback = offlineStructured
                    )
                    if (!parsed.usedAi) {
                        android.util.Log.w(
                            "AiCoachRepository",
                            "generatePeriodicReport Gemini output from ${routed.modelUsed} could not be parsed as v2 JSON (len=${routed.text.length}); fell back to offline builder."
                        )
                        parsed.copy(
                            offlineReason = if (isUk) "Некоректна відповідь AI" else "Invalid AI JSON response"
                        )
                    } else {
                        parsed
                    }
                } else {
                    offlineStructured.copy(
                        offlineReason = failureReason
                            ?: if (isUk) "AI тимчасово недоступний" else "AI unavailable"
                    )
                }
            } else {
                offlineStructured.copy(
                    offlineReason = if (isUk) "API-ключ не налаштовано" else "API key not configured"
                )
            }

            val encodedReportJson = StructuredAiParser.encodePeriodicReport(finalReport)
            val actionSummaries = finalReport.actionPlan.map { act ->
                if (act.detail.isBlank()) act.title else "${act.title} — ${act.detail}"
            }

            val existing = periodicReportDao.getAllOnce().firstOrNull {
                it.deletedAt == null &&
                    it.periodType == periodType &&
                    it.startDate == snapshot.startDate &&
                    it.endDate == snapshot.endDate
            }
            val savedEntity = if (existing != null) {
                val updated = existing.copy(
                    metricsJson = metricsJson,
                    aiSummaryMarkdown = encodedReportJson,
                    actionItemsJson = Json.encodeToString(actionSummaries),
                    createdAt = now,
                    updatedAt = now,
                    syncState = SyncState.PENDING_UPLOAD
                )
                periodicReportDao.update(updated)
                updated
            } else {
                val entity = PeriodicReportEntity(
                    periodType = periodType,
                    startDate = snapshot.startDate,
                    endDate = snapshot.endDate,
                    metricsJson = metricsJson,
                    aiSummaryMarkdown = encodedReportJson,
                    actionItemsJson = Json.encodeToString(actionSummaries),
                    createdAt = now,
                    updatedAt = now,
                    syncState = SyncState.PENDING_UPLOAD
                )
                val newId = periodicReportDao.insert(entity)
                entity.copy(id = newId)
            }
            CloudSyncWorker.enqueueDebouncedIncremental(context)
            savedEntity
        }
    }

    suspend fun generatePreWorkoutBriefing(
        day: RoutineDayWithExercises?,
        isUk: Boolean
    ): Result<PreWorkoutBriefing> = withContext(Dispatchers.IO) {
        runCatching {
            val prefs = prefsRepo.getOnce()
            val zone = ZoneId.systemDefault()
            val now = Instant.now()
            val today = LocalDate.now(zone)
            val completed = workoutRepository.observeCompletedWorkouts().first()
                .filter { !it.workout.excludedFromStats && !it.workout.isInProgress && it.workout.deletedAt == null }
            val vitals = dailyVitalsDao.getAllOnce().filter { it.deletedAt == null }.sortedBy { it.date }
            val latestVitals = vitals.lastOrNull()
            val bodyWeights = bodyWeightDao.getAllAsc()
            val scaleMap = scaleReadingsRepository.readingsByDate.first()
            val bwKg = scaleMap.entries.maxByOrNull { it.key }?.value?.weightKg
                ?: EffectiveLoadCalculator.resolveBodyWeightForDate(today, bodyWeights, prefs.defaultBodyWeightKg)
            val pain = healthJournalRepository.observeActivePainLogs(72).first()
            val events = healthJournalRepository.observeEvents().first()
            val logs = supplementRepository.observeLogsSince(now.minusSeconds(14L * 86400L)).first()
            val stack = supplementRepository.observeAllActiveStack().first()
            val labs = labsRepository.observeReportsWithMarkers().first()
            val prescriptions = medicalRecordsRepository.observePrescriptions().first()
            val cases = medicalRecordsRepository.observeCases().first()
            val allergies = medicalRecordsRepository.observeAllergies().first()
            val allExercises = exerciseDao.getAllOnce()
            val logicalToday = StackDayClock.logicalDateFor(now, zone)
            val foodLogs14d = nutritionRepository.getFoodLogsRangeOnce(logicalToday.minusDays(14), logicalToday)
            val todayNutrition = nutritionRepository.getDailySummaryOnce(logicalToday, zone)
            val yesterdayNutrition = nutritionRepository.getDailySummaryOnce(logicalToday.minusDays(1), zone)

            val since36h = now.minusSeconds(36 * 3600L)
            val recentCafDoses = CaffeineHalfLifeEngine.buildUnifiedDoses(
                supplementLogs = logs.filter { it.deletedAt == null && !it.takenAt.isBefore(since36h) },
                supplementItems = stack.map { it.item },
                foodLogs = foodLogs14d.filter { it.deletedAt == null && it.caffeineMg > 0 && !it.loggedAt.isBefore(since36h) },
                isUk = isUk
            )
            val cafAnalysis = CaffeineHalfLifeEngine.analyze(
                doses = recentCafDoses,
                now = now,
                bedtimeMinutesOfDay = prefs.bedtimeMinutesOfDay,
                halfLifeHours = prefs.caffeineHalfLifeHours,
                sleepThresholdMg = prefs.caffeineSleepThresholdMg,
                zoneId = zone
            )
            val fuelingContext = PreWorkoutFuelingEngine.buildContext(
                todaySummary = todayNutrition,
                yesterdaySummary = yesterdayNutrition,
                activeCaffeineMgNow = cafAnalysis.activeMgNow,
                caffeineSleepStatus = cafAnalysis.status,
                targetKcal = prefs.targetKcal,
                targetCarbsG = prefs.targetCarbsG,
                hasNutritionTrackingHistory = foodLogs14d.isNotEmpty(),
                now = now
            )

            val holisticSnapshot = HolisticHealthSnapshotBuilder.build(
                completedWorkouts = completed,
                vitals = vitals,
                scaleReadings = scaleMap,
                bodyWeights = bodyWeights,
                supplementStack = stack,
                supplementLogs = logs,
                labReports = labs,
                healthEvents = events,
                painLogs = pain,
                prescriptions = prescriptions,
                medicalCases = cases,
                allergies = allergies,
                allExercises = allExercises,
                exerciseGoalsKg = prefs.exerciseGoalsKg,
                trainingCycleConfig = prefs.trainingCycleConfig,
                preferredFormula = prefs.preferredFormula,
                defaultBodyWeightKg = bwKg,
                bedtimeMinutesOfDay = prefs.bedtimeMinutesOfDay,
                caffeineHalfLifeHours = prefs.caffeineHalfLifeHours,
                caffeineSleepThresholdMg = prefs.caffeineSleepThresholdMg,
                foodLogs = foodLogs14d,
                nutritionGoalMode = prefs.nutritionGoalMode,
                targetKcal = prefs.targetKcal,
                targetProteinG = prefs.targetProteinG,
                targetWeeklyWeightDeltaKg = prefs.targetWeeklyWeightDeltaKg,
                isMale = prefs.isMale,
                periodDays = 7,
                now = now,
                zoneId = zone
            )

            val injuredMap = prefs.injuredMuscles.mapNotNull { (k, iso) ->
                val grp = runCatching { RecoveryMuscleGroup.valueOf(k) }.getOrNull() ?: return@mapNotNull null
                val d = runCatching { LocalDate.parse(iso) }.getOrNull() ?: today
                grp to d
            }.toMap()
            val latestRestPre = latestVitals?.let {
                val act = (it.sleepDeepMinutes ?: 0) + (it.sleepLightMinutes ?: 0) + (it.sleepRemMinutes ?: 0)
                if (act > 0 && it.sleepDeepMinutes != null && it.sleepRemMinutes != null) {
                    (it.sleepDeepMinutes + it.sleepRemMinutes) * 100.0 / act
                } else null
            }
            val recovery = MuscleRecoveryEngine.computeRecoveryState(
                completedWorkouts = completed,
                now = now,
                injuredMuscles = injuredMap,
                sleepMinutesLastNight = latestVitals?.sleepMinutes,
                formula = prefs.preferredFormula,
                bodyweightKg = bwKg,
                sleepEfficiencyPct = latestVitals?.sleepEfficiencyPct,
                restorativeSharePct = latestRestPre,
                spo2Odi3 = latestVitals?.spo2Odi3
            )

            // Fixed: supports both WEIGHTED and BODYWEIGHT + expanded 1..30 reps
            val bestE1rms = mutableMapOf<Long, Double>()
            for (wf in completed) {
                val wDate = wf.workout.startedAt.atZone(zone).toLocalDate()
                val sessionBw = EffectiveLoadCalculator.resolveBodyWeightForDate(wDate, bodyWeights, prefs.defaultBodyWeightKg)
                for (we in wf.exercises) {
                    if (we.exercise.type == ExerciseType.CARDIO) continue
                    val best = we.sets
                        .filter {
                            it.setType != SetType.WARMUP &&
                                WorkoutSetFilter.isCompletedForStats(wf.workout, it) &&
                                (it.reps ?: 0) in 1..OneRmEngine.MAX_REPS
                        }
                        .mapNotNull {
                            val effW = EffectiveLoadCalculator.effectiveWeightKg(we.exercise.type, it.weightKg, sessionBw)
                            if (effW <= 0.0) null else OneRmEngine.calculate(effW, it.reps!!, prefs.preferredFormula, it.rpe)?.e1rmKg
                        }
                        .maxOrNull() ?: continue
                    if (best > (bestE1rms[we.exercise.id] ?: 0.0)) bestE1rms[we.exercise.id] = best
                }
            }

            val payloadJson = AiPayloadBuilder.buildPreWorkoutPayloadJson(
                day = day,
                recovery = recovery,
                latestVitals = latestVitals,
                activePainLogs = pain,
                exerciseBestE1rms = bestE1rms,
                holisticSnapshot = holisticSnapshot,
                fueling = fuelingContext
            )
            val offlineDraft = AiPayloadBuilder.buildOfflinePreWorkoutBriefing(
                day = day,
                recovery = recovery,
                latestVitals = latestVitals,
                activePainLogs = pain,
                exerciseBestE1rms = bestE1rms,
                payloadJson = payloadJson,
                isUk = isUk,
                fueling = fuelingContext
            )

            // P0 Clinical Boundary: Pre-workout safety & readiness briefings NEVER inject AiCoachMood or relaxedSafety=true.
            val apiKey = prefs.geminiApiKey?.takeIf { it.isNotBlank() }
            if (apiKey != null) {
                val promptSpec = AiClinicalPromptPolicy.buildPreWorkoutBriefingPrompt(
                    payloadJson = payloadJson,
                    isUk = isUk
                )
                val routed = aiModelRouter.generateText(
                    role = AiTaskRole.FAST_TEXT,
                    systemPrompt = promptSpec.systemPrompt,
                    userPrompt = promptSpec.userPrompt,
                    jsonMode = promptSpec.jsonMode,
                    relaxedSafety = promptSpec.relaxedSafety,
                    temperature = 0.25,
                    maxOutputTokens = 1024
                ).getOrNull()
                if (routed != null && routed.text.isNotBlank()) {
                    val parsed = AiPayloadBuilder.parseGeminiReportResponse(routed.text, payloadJson)
                    return@runCatching PreWorkoutBriefing(
                        title = offlineDraft.title,
                        readinessTag = offlineDraft.readinessTag,
                        summaryMarkdown = parsed.summaryMarkdown,
                        actionBullets = parsed.actionItems.ifEmpty { offlineDraft.actionBullets },
                        usedAi = true,
                        modelUsed = routed.modelUsed,
                        effectiveMood = null
                    )
                }
            }

            PreWorkoutBriefing(
                title = offlineDraft.title,
                readinessTag = offlineDraft.readinessTag,
                summaryMarkdown = offlineDraft.summaryMarkdown,
                actionBullets = offlineDraft.actionBullets,
                usedAi = false,
                effectiveMood = null
            )
        }
    }

    /**
     * Builds (or loads cached) native in-workout target plan for [workoutId].
     * Always computes deterministic offline targets via [TrainingPeriodizationEngine] + [WorkoutHealthSafetyEngine],
     * then optionally enriches reasons/swaps via a single FAST_TEXT JSON call and caches in `workouts.aiPlanJson`.
     */
    suspend fun buildOrRefreshActiveWorkoutPlan(
        workoutId: Long,
        isUk: Boolean,
        forceRefresh: Boolean = false
    ): ActiveWorkoutAiPlan? = withContext(Dispatchers.IO) {
        val wf = workoutDao.getWorkoutFullOnce(workoutId) ?: return@withContext null
        if (!forceRefresh && !wf.workout.aiPlanJson.isNullOrBlank()) {
            val cached = runCatching { json.decodeFromString<ActiveWorkoutAiPlan>(wf.workout.aiPlanJson) }.getOrNull()
            if (cached != null && cached.targets.isNotEmpty()) return@withContext cached
        }

        val prefs = prefsRepo.getOnce()
        val zone = ZoneId.systemDefault()
        val now = Instant.now()
        val today = LocalDate.now(zone)
        val allExercises = exerciseDao.getAllOnce()
        val completed = workoutRepository.observeCompletedWorkouts().first()
            .filter { !it.workout.excludedFromStats && !it.workout.isInProgress && it.workout.deletedAt == null }
        val vitals = dailyVitalsDao.getAllOnce().filter { it.deletedAt == null }.sortedBy { it.date }
        val bodyWeights = bodyWeightDao.getAllAsc()
        val bwKg = EffectiveLoadCalculator.resolveBodyWeightForDate(today, bodyWeights, prefs.defaultBodyWeightKg)
        val allPain = healthJournalRepository.observeAllPainLogs().first()
        val events = healthJournalRepository.observeEvents().first()
        val prescriptions = medicalRecordsRepository.observePrescriptions().first()
        val cases = medicalRecordsRepository.observeCases().first()
        val labs = labsRepository.observeReportsWithMarkers().first()

        val injuredGroups = prefs.injuredMuscles.keys.mapNotNull {
            runCatching { RecoveryMuscleGroup.valueOf(it) }.getOrNull()
        }.toSet()
        val readinessSnap = ReadinessEngine.computeUnifiedReadiness(
            vitalsAsc = vitals,
            healthEvents = events,
            completedWorkouts = completed,
            todayHrSamples = vitalsRepository.todayHrSamples.value.map { com.gymtracker.app.domain.LiveDaytimeHrSample(it.time, it.bpm) },
            dailyHrAvgByDate = vitalsRepository.dailyHrByDate.value.mapValues { it.value.avgBpm },
            hcWorkoutWindowsToday = vitalsRepository.todayHcWorkoutWindows.value,
            today = today,
            zoneId = zone,
            now = now,
            medicalCases = cases
        )
        val respValues = vitals.mapNotNull { it.respiratoryRateAvg }
        val latestResp = vitals.lastOrNull { it.respiratoryRateAvg != null }?.respiratoryRateAvg
        val baseResp = respValues.dropLast(1).takeLast(14).takeIf { it.isNotEmpty() }?.average()

        // Collect last 3 non-blank notes per exercise from completed history
        val recentNotesMap = mutableMapOf<Long, MutableList<String>>()
        for (hist in completed.sortedByDescending { it.workout.startedAt }) {
            for (we in hist.exercises) {
                val n = we.workoutExercise.note?.trim().takeIf { !it.isNullOrBlank() } ?: continue
                val list = recentNotesMap.getOrPut(we.exercise.id) { mutableListOf() }
                if (list.size < 3) list += n
            }
        }

        val latestVitalRow = vitals.lastOrNull()
        val latestActSleep = latestVitalRow?.let {
            (it.sleepDeepMinutes ?: 0) + (it.sleepLightMinutes ?: 0) + (it.sleepRemMinutes ?: 0)
        } ?: 0
        val latestRestorativePct = if (latestActSleep > 0 && latestVitalRow?.sleepDeepMinutes != null && latestVitalRow.sleepRemMinutes != null) {
            (latestVitalRow.sleepDeepMinutes + latestVitalRow.sleepRemMinutes) * 100.0 / latestActSleep
        } else null
        val healthCtx = WorkoutHealthContext(
            today = today,
            now = now,
            allPainLogs = allPain,
            healthEvents = events,
            injuredMuscles = injuredGroups,
            prescriptions = prescriptions,
            medicalCases = cases,
            labReports = labs,
            readiness = readinessSnap,
            recentExerciseNotes = recentNotesMap,
            latestRespiratoryRate = latestResp,
            baselineRespiratoryRate = baseResp,
            latestSleepEfficiencyPct = readinessSnap.latestSleepEfficiencyPct ?: latestVitalRow?.sleepEfficiencyPct,
            latestSleepRestorativePct = readinessSnap.latestSleepRestorativePct ?: latestRestorativePct,
            latestSpo2Odi3 = readinessSnap.latestSpo2Odi3 ?: latestVitalRow?.spo2Odi3
        )

        val avgSleep3d = vitals.takeLast(3).mapNotNull { it.sleepMinutes?.toDouble() }.takeIf { it.isNotEmpty() }?.average()
        val activeHighPainCount = allPain.count {
            it.deletedAt == null && !it.loggedAt.isBefore(now.minusSeconds(72 * 3600L)) && it.painLevel1To10 >= 5
        }
        val priorityEx = prefs.trainingCycleConfig.priorityExerciseId?.let { pid ->
            allExercises.firstOrNull { it.id == pid }
        }
        val mesocycle = TrainingPeriodizationEngine.resolveMesocycleState(
            config = prefs.trainingCycleConfig,
            today = today,
            readinessPercent = readinessSnap.score0To100,
            avgSleep3dMinutes = avgSleep3d,
            highPainCount = activeHighPainCount,
            priorityExercise = priorityEx,
            priorityGoalKg = priorityEx?.let { prefs.exerciseGoalsKg[it.id] }
        )

        val effectiveMood = AiModelRouter.resolveEffectiveMood(
            configured = prefs.aiCoachMood,
            allowProfanityInRandom = prefs.aiAllowProfanityInRandom,
            seed = workoutId * 131L + today.toEpochDay()
        )

        val ordered = wf.exercises.sortedBy { it.workoutExercise.orderIndex }
        val offlineTargets = ordered.map { we ->
            val lastSets = workoutDao.getLastCompletedSetsForExercise(we.exercise.id)
            val bestE1rm = lastSets
                .filter { it.setType != SetType.WARMUP && (it.reps ?: 0) in 1..OneRmEngine.MAX_REPS }
                .mapNotNull {
                    val effW = EffectiveLoadCalculator.effectiveWeightKg(we.exercise.type, it.weightKg, bwKg)
                    if (effW <= 0.0) null else OneRmEngine.calculate(effW, it.reps!!, prefs.preferredFormula, it.rpe)?.e1rmKg
                }
                .maxOrNull()
            val safety = WorkoutHealthSafetyEngine.assessExercise(we.exercise, allExercises, healthCtx)
            val rec = TrainingPeriodizationEngine.computeExerciseTarget(
                exercise = we.exercise,
                plannedSetsCount = we.sets.size.coerceAtLeast(1),
                lastSessionWorkSets = lastSets,
                bestE1rmKg = bestE1rm,
                userBodyWeightKg = bwKg,
                mesocycle = mesocycle,
                priorityExercise = priorityEx,
                readinessPercent = readinessSnap.score0To100,
                safety = safety
            )
            val alt = safety.safeAlternatives.firstOrNull()
            ActiveExerciseAiTarget(
                exerciseId = we.exercise.id,
                targetWeightKg = rec.targetWeightKg,
                targetRepsMin = rec.targetRepsMin,
                targetRepsMax = rec.targetRepsMax,
                targetSets = rec.targetSets,
                targetRir = rec.targetRir,
                badgeTag = rec.badgeTag.name,
                shortReason = if (isUk) rec.reasonUk else rec.reasonEn,
                safetyHeadline = if (isUk) safety.headlineUk else safety.headlineEn,
                extraRestSec = safety.extraRestSec,
                suggestedSwapExerciseId = alt?.id,
                suggestedSwapName = alt?.let { if (isUk) it.nameUk else it.nameEn }
            )
        }

        val phaseLabel = localizedPhaseLabel(mesocycle, isUk)
        val readinessLabel = readinessSnap.score0To100?.let { "$it%" } ?: "—"
        val offlinePlan = ActiveWorkoutAiPlan(
            workoutId = workoutId,
            effectiveMood = effectiveMood.name,
            phaseLabel = phaseLabel,
            sessionHeadline = if (isUk) {
                "Готовність $readinessLabel • $phaseLabel"
            } else {
                "Readiness $readinessLabel • $phaseLabel"
            },
            usedAi = false,
            targets = offlineTargets
        )

        // Try 1 fast AI pass to personalize shortReason & sessionHeadline in the rolled coach mood
        val apiKey = prefs.geminiApiKey?.takeIf { it.isNotBlank() }
        val finalPlan = if (apiKey != null && offlineTargets.isNotEmpty()) {
            val payload = buildJsonObject {
                readinessSnap.score0To100?.let { put("readinessPct", JsonPrimitive(it)) }
                readinessSnap.latestSleepEfficiencyPct?.let { put("efficiencyPct", JsonPrimitive((it * 10.0).roundToInt() / 10.0)) }
                readinessSnap.latestSleepRestorativePct?.let { put("restorativeSleepPct", JsonPrimitive((it * 10.0).roundToInt() / 10.0)) }
                readinessSnap.latestSpo2Odi3?.let { put("odi3", JsonPrimitive((it * 10.0).roundToInt() / 10.0)) }
                readinessSnap.latestSleepStagesSource?.let { put("sleepStagesSource", JsonPrimitive(it)) }
                latestVitalRow?.sleepFragmentCount?.let { put("fragmentCount", JsonPrimitive(it)) }
                put("phase", JsonPrimitive(phaseLabel))
                put("focus", JsonPrimitive(mesocycle.focus.name))
                mesocycle.priorityExerciseNameEn?.let { put("priorityGoalExercise", JsonPrimitive(it)) }
                mesocycle.priorityGoalKg?.let { put("priorityGoalKg", JsonPrimitive(it)) }
                put("exercises", buildJsonArray {
                    offlineTargets.forEachIndexed { idx, t ->
                        val ex = ordered[idx].exercise
                        add(buildJsonObject {
                            put("exerciseId", JsonPrimitive(t.exerciseId))
                            put("name", JsonPrimitive(if (isUk) ex.nameUk else ex.nameEn))
                            t.targetWeightKg?.let { put("targetWeightKg", JsonPrimitive(it)) }
                            put("targetReps", JsonPrimitive("${t.targetRepsMin}-${t.targetRepsMax}"))
                            put("targetRir", JsonPrimitive(t.targetRir))
                            put("badge", JsonPrimitive(t.badgeTag))
                            put("baseReason", JsonPrimitive(t.shortReason))
                            t.safetyHeadline?.let { put("safetyFlag", JsonPrimitive(it)) }
                        })
                    }
                })
            }.toString()

            val lang = if (isUk) "Ukrainian" else "English"
            val persona = AiModelRouter.personaInstruction(effectiveMood, isUk)
            val sysPrompt = "You are a strength coach generating ultra-short native in-workout cues in $lang. " +
                "Return ONLY valid JSON matching {\"sessionHeadline\":\"...\",\"reasons\":[{\"exerciseId\":1,\"shortReason\":\"...\"}]}. " +
                "Keep each shortReason <= 110 chars, punchy, preserving all target numbers and safety warnings. $persona"
            val routed = aiModelRouter.generateText(
                role = AiTaskRole.FAST_TEXT,
                systemPrompt = sysPrompt,
                userPrompt = "Personalize cues for this workout plan JSON:\n$payload",
                jsonMode = true,
                relaxedSafety = effectiveMood == AiCoachMood.BRATISHKA_HARDCORE,
                maxOutputTokens = 1024
            ).getOrNull()

            if (routed != null) {
                runCatching {
                    val obj = json.parseToJsonElement(AiModelRouter.extractJsonObject(routed.text)).jsonObject
                    val headline = obj["sessionHeadline"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
                        ?: offlinePlan.sessionHeadline
                    val reasonMap = obj["reasons"]?.jsonArray?.mapNotNull { el ->
                        val rObj = el.jsonObject
                        val id = rObj["exerciseId"]?.jsonPrimitive?.longOrNull ?: return@mapNotNull null
                        val txt = rObj["shortReason"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                        id to txt
                    }?.toMap().orEmpty()
                    offlinePlan.copy(
                        sessionHeadline = headline,
                        usedAi = true,
                        modelUsed = routed.modelUsed,
                        targets = offlineTargets.map { t ->
                            t.copy(shortReason = reasonMap[t.exerciseId] ?: t.shortReason)
                        }
                    )
                }.getOrDefault(offlinePlan)
            } else {
                offlinePlan
            }
        } else {
            offlinePlan
        }

        workoutDao.updateAiPlanJson(workoutId, json.encodeToString(finalPlan))
        finalPlan
    }

    /**
     * Generates (or returns cached) structured v2 post-workout recap for [workoutId] in `workouts.aiRecapJson`.
     * Applies coach mood strictly to workout motivation (`verdict` & `PERFORMANCE`); clinical HR/CNS safety
     * and numeric next-session targets stay objective.
     */
    suspend fun generatePostWorkoutRecap(
        workoutId: Long,
        isUk: Boolean,
        forceRefresh: Boolean = false
    ): Result<StructuredWorkoutRecap> = withContext(Dispatchers.IO) {
        runCatching {
            val wf = workoutDao.getWorkoutFullOnce(workoutId) ?: error("Workout not found")
            if (!forceRefresh && !wf.workout.aiRecapJson.isNullOrBlank()) {
                val cached = StructuredAiParser.parseWorkoutRecap(
                    raw = wf.workout.aiRecapJson,
                    workoutId = workoutId,
                    isUk = isUk
                )
                if (cached != null && cached.verdict.isNotBlank()) return@runCatching cached
            }

            val prefs = prefsRepo.getOnce()
            val zone = ZoneId.systemDefault()
            val bodyWeights = bodyWeightDao.getAllAsc()
            val wDate = wf.workout.startedAt.atZone(zone).toLocalDate()
            val bwKg = EffectiveLoadCalculator.resolveBodyWeightForDate(wDate, bodyWeights, prefs.defaultBodyWeightKg)
            val allExercises = exerciseDao.getAllOnce()
            val priorityEx = prefs.trainingCycleConfig.priorityExerciseId?.let { pid ->
                allExercises.firstOrNull { it.id == pid }
            }
            val priorityGoalKg = priorityEx?.let { prefs.exerciseGoalsKg[it.id] }
            val latestVitals = dailyVitalsDao.getAllOnce().filter { it.deletedAt == null }.maxByOrNull { it.date }
            val activePain = healthJournalRepository.observeActivePainLogs(72).first()
                .filter { it.deletedAt == null && it.painLevel1To10 >= 4 }

            val cachedPlan = wf.workout.aiPlanJson?.let { raw ->
                runCatching { json.decodeFromString<ActiveWorkoutAiPlan>(raw) }.getOrNull()
            }
            val effectiveMood = cachedPlan?.effectiveMood?.let {
                runCatching { AiCoachMood.valueOf(it) }.getOrNull()
            } ?: AiModelRouter.resolveEffectiveMood(
                configured = prefs.aiCoachMood,
                allowProfanityInRandom = prefs.aiAllowProfanityInRandom,
                seed = workoutId * 131L + wDate.toEpochDay()
            )

            val orderedEx = wf.exercises.sortedBy { it.workoutExercise.orderIndex }.mapNotNull { we ->
                val doneSets = we.sets.filter { WorkoutSetFilter.isCompletedForStats(wf.workout, it) }.sortedBy { it.setIndex }
                if (doneSets.isEmpty()) null else we.copy(sets = doneSets)
            }
            val m = wf.metrics
            val tons = (m?.volumeKg ?: 0.0) / 1000.0
            val durMin = ((m?.durationSec ?: 0) / 60).coerceAtLeast(1)

            // Compute top sets, e1RM, goal impact & deterministic next targets
            val exSummaries = orderedEx.map { we ->
                val workSets = we.sets.filter { it.setType != SetType.WARMUP }
                val topSet = workSets.maxByOrNull {
                    EffectiveLoadCalculator.effectiveWeightKg(we.exercise.type, it.weightKg, bwKg) * (it.reps ?: 0)
                }
                val bestE1 = workSets
                    .filter { (it.reps ?: 0) in 1..OneRmEngine.MAX_REPS }
                    .mapNotNull {
                        val ew = EffectiveLoadCalculator.effectiveWeightKg(we.exercise.type, it.weightKg, bwKg)
                        if (ew <= 0.0) null else OneRmEngine.calculate(ew, it.reps!!, prefs.preferredFormula, it.rpe)?.e1rmKg
                    }.maxOrNull()
                Triple(we, topSet, bestE1)
            }

            val goalMatch = exSummaries.firstOrNull { (we, _, bestE1) ->
                bestE1 != null && (prefs.exerciseGoalsKg[we.exercise.id] ?: 0.0) > 0.0
            }
            val offlineGoalImpact = goalMatch?.let { (we, _, bestE1) ->
                val goalKg = prefs.exerciseGoalsKg[we.exercise.id]!!
                val cur = OneRmEngine.roundToTwoDecimals(bestE1!!)
                val rem = OneRmEngine.roundToTwoDecimals((goalKg - cur).coerceAtLeast(0.0))
                val pct = ((cur / goalKg) * 100.0).roundToInt().coerceIn(0, 100)
                val exName = if (isUk) we.exercise.nameUk else we.exercise.nameEn
                WorkoutRecapGoalImpact(
                    exerciseName = exName,
                    summary = if (isUk) {
                        if (rem <= 0.0) "Досягнуто ${PrEngine.formatKg(cur)} кг e1RM — ціль ${PrEngine.formatKg(goalKg)} кг виконано!"
                        else "${PrEngine.formatKg(cur)} кг e1RM — ще ${PrEngine.formatKg(rem)} кг до цілі ${PrEngine.formatKg(goalKg)} кг ($pct%)."
                    } else {
                        if (rem <= 0.0) "Hit ${PrEngine.formatKg(cur)} kg e1RM — ${PrEngine.formatKg(goalKg)} kg goal reached!"
                        else "Hit ${PrEngine.formatKg(cur)} kg e1RM — ${PrEngine.formatKg(rem)} kg away from ${PrEngine.formatKg(goalKg)} kg goal ($pct%)."
                    },
                    currentE1rmKg = cur,
                    targetWeightKg = goalKg,
                    progressPercent = pct
                )
            }

            val offlineNextTargets = exSummaries
                .filter { (we, topSet, _) -> we.exercise.type == ExerciseType.WEIGHTED && topSet?.weightKg != null && (topSet.reps ?: 0) > 0 }
                .take(3)
                .map { (we, topSet, _) ->
                    val w = topSet!!.weightKg!!
                    val reps = topSet.reps!!
                    val nextW = if (reps >= 8) w + 2.5 else w
                    val nextRepStr = if (reps >= 8) "${we.sets.count { it.setType != SetType.WARMUP }}x${(reps - 1).coerceAtLeast(5)}"
                    else "${we.sets.count { it.setType != SetType.WARMUP }}x${reps + 1}"
                    WorkoutRecapNextTarget(
                        exerciseSlug = we.exercise.slug,
                        exerciseName = if (isUk) we.exercise.nameUk else we.exercise.nameEn,
                        targetWeightKg = OneRmEngine.roundToTwoDecimals(nextW),
                        targetReps = nextRepStr,
                        note = if (isUk) "Тримай 1–2 RIR" else "Keep 1–2 RIR"
                    )
                }

            val perfBullets = buildList {
                add(
                    if (isUk) "${orderedEx.size} вправ • ${m?.totalSets ?: 0} сетів • ${String.format(Locale.US, "%.1f", tons)} т за $durMin хв."
                    else "${orderedEx.size} exercises • ${m?.totalSets ?: 0} sets • ${String.format(Locale.US, "%.1f", tons)} t in $durMin min."
                )
                exSummaries.firstOrNull { it.second != null }?.let { (we, topSet, bestE1) ->
                    val name = if (isUk) we.exercise.nameUk else we.exercise.nameEn
                    val e1Part = bestE1?.let { " (e1RM ${PrEngine.formatKg(it)} kg)" }.orEmpty()
                    add("$name: ${PrEngine.formatKg(topSet!!.weightKg ?: 0.0)} kg × ${topSet.reps ?: 0}$e1Part.")
                }
            }.take(3)

            val cardioBullets = buildList {
                if (m?.avgHr != null) {
                    val trimpPart = if (m.edwardsTrimp > 0.0) String.format(Locale.US, " • TRIMP %.1f", m.edwardsTrimp) else ""
                    add(
                        if (isUk) "Пульс: сер. ${m.avgHr} bpm (макс ${m.maxHr ?: "—"})$trimpPart."
                        else "Heart rate: avg ${m.avgHr} bpm (max ${m.maxHr ?: "—"})$trimpPart."
                    )
                } else {
                    add(
                        if (isUk) "Дані пульсу очікують синхронізації годинника."
                        else "Watch HR pending Health Connect sync."
                    )
                }
                if (activePain.isNotEmpty()) {
                    val zones = activePain.take(2).joinToString(", ") { "${it.bodyZone.name} ${it.painLevel1To10}/10" }
                    add(
                        if (isUk) "Активний дискомфорт ($zones) — контролюй навантаження 48 год."
                        else "Active soreness ($zones) — monitor joint load over the next 48h."
                    )
                } else {
                    add(
                        if (isUk) "Заклади 36–48 год відновлення та сон ≥7.5 год."
                        else "Allow 36–48h local recovery and target >=7.5h sleep."
                    )
                }
            }.take(3)

            val nextBullets = if (offlineNextTargets.isNotEmpty()) {
                offlineNextTargets.map { t ->
                    val wStr = t.targetWeightKg?.let { "${PrEngine.formatKg(it)} kg" }.orEmpty()
                    "${t.exerciseName ?: t.exerciseSlug}: $wStr ${t.targetReps}${t.note?.let { " ($it)" }.orEmpty()}"
                }
            } else {
                listOf(
                    if (isUk) "Наступна сесія: +1 повторення або +2.5 кг у першій базовій вправі."
                    else "Next session: push +1 rep or +2.5 kg on your lead compound lift."
                )
            }

            val offlineRecap = StructuredWorkoutRecap(
                schemaVersion = 2,
                workoutId = workoutId,
                verdict = if (isUk) {
                    "Солідна сесія: ${orderedEx.size} вправ, ${m?.totalSets ?: 0} сетів (${String.format(Locale.US, "%.1f", tons)} т за $durMin хв)."
                } else {
                    "Solid session: ${orderedEx.size} exercises, ${m?.totalSets ?: 0} sets (${String.format(Locale.US, "%.1f", tons)} t in $durMin min)."
                },
                moodUsed = effectiveMood.name,
                goalImpact = offlineGoalImpact,
                cards = listOf(
                    WorkoutRecapCard(
                        category = WorkoutRecapCardCategory.PERFORMANCE,
                        title = if (isUk) "Результати та Прогресія" else "Top Wins & Progression",
                        bullets = perfBullets
                    ),
                    WorkoutRecapCard(
                        category = WorkoutRecapCardCategory.CARDIO_SAFETY,
                        title = if (isUk) "Серце, ЦНС та Відновлення" else "Heart, CNS & Recovery",
                        bullets = cardioBullets
                    ),
                    WorkoutRecapCard(
                        category = WorkoutRecapCardCategory.NEXT_SESSION,
                        title = if (isUk) "План на Наступну Сесію" else "Next Time Plan",
                        bullets = nextBullets.take(3)
                    )
                ),
                nextTargets = offlineNextTargets,
                usedAi = false,
                modelUsed = null
            )

            val apiKey = prefs.geminiApiKey?.takeIf { it.isNotBlank() }
            val finalRecap = if (apiKey != null && orderedEx.isNotEmpty()) {
                val workoutLogicalDate = StackDayClock.logicalDateFor(wf.workout.startedAt, zone)
                val dayNutrition = runCatching {
                    nutritionRepository.getDailySummaryOnce(workoutLogicalDate, zone)
                }.getOrNull()
                val adaptiveEnergy = runCatching {
                    nutritionRepository.computeAdaptiveEnergy(workoutLogicalDate, zone)
                }.getOrNull()
                val payload = buildJsonObject {
                    put("title", JsonPrimitive(wf.workout.title ?: "Workout"))
                    put("durationMin", JsonPrimitive(durMin))
                    put("tonnageKg", JsonPrimitive((m?.volumeKg ?: 0.0).roundToInt()))
                    put("totalWorkSets", JsonPrimitive(m?.totalSets ?: 0))
                    m?.avgHr?.let { put("avgHrBpm", JsonPrimitive(it)) }
                    m?.maxHr?.let { put("maxHrBpm", JsonPrimitive(it)) }
                    if ((m?.edwardsTrimp ?: 0.0) > 0.0) put("trimp", JsonPrimitive((m!!.edwardsTrimp * 10.0).roundToInt() / 10.0))
                    latestVitals?.sleepMinutes?.let { put("lastNightSleepMin", JsonPrimitive(it)) }
                    latestVitals?.sleepHrNadirPct?.let { put("sleepHrNadirPct", JsonPrimitive((it * 1000.0).roundToInt() / 1000.0)) }
                    latestVitals?.sleepDebt3dMinutes?.let { put("sleepDebt3dMinutes", JsonPrimitive(it)) }
                    priorityEx?.let { put("priorityGoalExercise", JsonPrimitive(if (isUk) it.nameUk else it.nameEn)) }
                    priorityGoalKg?.let { put("priorityGoalKg", JsonPrimitive(it)) }
                    cachedPlan?.phaseLabel?.takeIf { it.isNotBlank() }?.let { put("cyclePhase", JsonPrimitive(it)) }
                    if (dayNutrition != null && (dayNutrition.foodLogs.isNotEmpty() || dayNutrition.stackProteinContribution.entries.isNotEmpty())) {
                        put("todayNutrition", buildJsonObject {
                            put("totalKcal", JsonPrimitive(dayNutrition.totalKcal))
                            put("targetKcal", JsonPrimitive(prefs.targetKcal))
                            put("foodProteinG", JsonPrimitive(dayNutrition.foodProteinG))
                            put("stackProteinG", JsonPrimitive(dayNutrition.stackProteinContribution.proteinG))
                            put("totalProteinG", JsonPrimitive(dayNutrition.totalProteinG))
                            put("targetProteinG", JsonPrimitive(prefs.targetProteinG))
                            put("totalCarbsG", JsonPrimitive(dayNutrition.totalCarbsG))
                            put("totalFatG", JsonPrimitive(dayNutrition.totalFatG))
                            adaptiveEnergy?.let { ae ->
                                put("adaptiveTdeeStatus", JsonPrimitive(ae.status.name))
                                ae.estimatedTdeeKcal?.let { put("estimatedTdeeKcal", JsonPrimitive(it)) }
                            }
                        })
                    }
                    if (activePain.isNotEmpty()) {
                        put("activePainZones", buildJsonArray {
                            activePain.forEach { p ->
                                add(buildJsonObject {
                                    put("bodyZone", JsonPrimitive(p.bodyZone.name))
                                    put("level1To10", JsonPrimitive(p.painLevel1To10))
                                })
                            }
                        })
                    }
                    put("executedExercisesInOrder", buildJsonArray {
                        exSummaries.forEach { (we, topSet, bestE1) ->
                            add(buildJsonObject {
                                put("slug", JsonPrimitive(we.exercise.slug))
                                put("name", JsonPrimitive(if (isUk) we.exercise.nameUk else we.exercise.nameEn))
                                put("sets", JsonPrimitive(we.sets.size))
                                topSet?.let {
                                    put("topSet", JsonPrimitive("${PrEngine.formatKg(it.weightKg ?: 0.0)}kg x ${it.reps ?: 0}"))
                                }
                                bestE1?.let { put("bestE1rmKg", JsonPrimitive(OneRmEngine.roundToTwoDecimals(it))) }
                                prefs.exerciseGoalsKg[we.exercise.id]?.let { put("goalKg", JsonPrimitive(it)) }
                            })
                        }
                    })
                }.toString()

                val promptSpec = AiClinicalPromptPolicy.buildPostWorkoutRecapPrompt(
                    payloadJson = payload,
                    effectiveMood = effectiveMood,
                    isUk = isUk
                )
                val routed = aiModelRouter.generateText(
                    role = AiTaskRole.FAST_TEXT,
                    systemPrompt = promptSpec.systemPrompt,
                    userPrompt = promptSpec.userPrompt,
                    jsonMode = promptSpec.jsonMode,
                    relaxedSafety = promptSpec.relaxedSafety,
                    maxOutputTokens = 1400
                ).getOrNull()

                if (routed != null && routed.text.isNotBlank()) {
                    val parsed = StructuredAiParser.parseWorkoutRecap(
                        raw = routed.text,
                        workoutId = workoutId,
                        isUk = isUk,
                        usedAi = true,
                        modelUsed = routed.modelUsed,
                        fallbackMood = effectiveMood.name
                    )
                    if (parsed != null && parsed.verdict.isNotBlank()) {
                        parsed.copy(
                            goalImpact = parsed.goalImpact ?: offlineGoalImpact,
                            cards = parsed.cards.ifEmpty { offlineRecap.cards },
                            nextTargets = parsed.nextTargets.ifEmpty { offlineNextTargets }
                        )
                    } else {
                        offlineRecap
                    }
                } else {
                    offlineRecap
                }
            } else {
                offlineRecap
            }

            workoutDao.updateAiRecapJson(workoutId, StructuredAiParser.encodeWorkoutRecap(finalRecap))
            finalRecap
        }
    }

    /**
     * Generates (or returns cached in Room `exercises.techniqueJsonUk/En`) concise exercise technique guide.
     */
    suspend fun getOrGenerateExerciseTechnique(
        exerciseId: Long,
        isUk: Boolean,
        forceRefresh: Boolean = false
    ): Result<ExerciseTechniqueGuide> = withContext(Dispatchers.IO) {
        runCatching {
            val ex = exerciseDao.getById(exerciseId) ?: error("Exercise not found")
            val cachedRaw = if (isUk) ex.techniqueJsonUk else ex.techniqueJsonEn
            if (!forceRefresh && !cachedRaw.isNullOrBlank()) {
                val parsed = runCatching { json.decodeFromString<ExerciseTechniqueGuide>(cachedRaw) }.getOrNull()
                if (parsed != null && parsed.executionSteps.isNotEmpty()) return@runCatching parsed
            }

            val prefs = prefsRepo.getOnce()
            val lang = if (isUk) "Ukrainian" else "English"
            val activePain = healthJournalRepository.observeActivePainLogs(72).first()
                .filter { it.deletedAt == null && it.painLevel1To10 >= 4 }
                .map { it.bodyZone.name }
                .distinct()

            val sysPrompt = "You are a certified strength & biomechanics coach. Write a concise, crystal-clear technique guide in $lang. " +
                "Return ONLY valid JSON: {\"setupSteps\":[\"...\"],\"executionSteps\":[\"...\"],\"breathingCue\":\"...\",\"commonMistakes\":[\"...\"],\"painTip\":\"optional or null\"}. " +
                "Keep setupSteps=2-3 short items, executionSteps=3-4 short items, commonMistakes=2-3 short items."
            val userPrompt = "Exercise: ${ex.nameEn} (${ex.nameUk}), type=${ex.type.name}, primaryMuscle=${ex.primaryMuscle.name}, secondary=${ex.secondaryMuscles.joinToString { it.name }}." +
                if (activePain.isNotEmpty()) " Athlete currently has mild discomfort in: ${activePain.joinToString()}. Include a short painTip if relevant." else ""

            val routed = aiModelRouter.generateText(
                role = AiTaskRole.FAST_TEXT,
                systemPrompt = sysPrompt,
                userPrompt = userPrompt,
                jsonMode = true,
                temperature = 0.25,
                maxOutputTokens = 1024
            ).getOrThrow()

            val obj = json.parseToJsonElement(AiModelRouter.extractJsonObject(routed.text)).jsonObject
            val guide = ExerciseTechniqueGuide(
                setupSteps = obj["setupSteps"]?.jsonArray?.mapNotNull { it.jsonPrimitive.contentOrNull }.orEmpty(),
                executionSteps = obj["executionSteps"]?.jsonArray?.mapNotNull { it.jsonPrimitive.contentOrNull }.orEmpty(),
                breathingCue = obj["breathingCue"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                commonMistakes = obj["commonMistakes"]?.jsonArray?.mapNotNull { it.jsonPrimitive.contentOrNull }.orEmpty(),
                painTip = obj["painTip"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() && it != "null" },
                modelUsed = routed.modelUsed
            )
            require(guide.executionSteps.isNotEmpty()) { "Empty technique guide returned" }
            val encoded = json.encodeToString(guide)
            if (isUk) exerciseDao.updateTechniqueJsonUk(exerciseId, encoded)
            else exerciseDao.updateTechniqueJsonEn(exerciseId, encoded)
            guide
        }
    }

    /**
     * Level-2 Vision OCR for medical labs & doctor visits.
     * Uses VISION_OCR (3.5/3.1 Flash Lite) by default, or DEEP_ANALYSIS (4 Hydrogen) when [useFlagship] is true.
     * Strictly clinical — NEVER applies coach mood!
     */
    suspend fun extractTextWithGeminiVision(
        filePath: String,
        useFlagship: Boolean = false
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val file = File(filePath)
            require(file.exists()) { "Attachment file not found" }

            val imageParts = encodeFileAsJpegs(file)
            require(imageParts.isNotEmpty()) { "Could not render document image for Gemini Vision" }

            val instruction = """
                Transcribe this medical document (lab report or doctor prescription/consultation) accurately into clean plain text so downstream parsers can read every biomarker, unit, date, clinic/lab name, diagnosis, and medication schedule.
                Rules:
                - Preserve exact numbers, units, and biomarker names on each line (e.g. "Вітамін D (25-OH D): 34.5 нг/мл" or "TSH: 1.85 mIU/L").
                - Preserve medication names, dosages (mg/ml), frequency (times/day), meal relation, and duration in days.
                - Output plain text lines only, no commentary or extra markdown wrapper.
            """.trimIndent()

            val role = if (useFlagship) AiTaskRole.DEEP_ANALYSIS else AiTaskRole.VISION_OCR
            aiModelRouter.generateVision(
                role = role,
                imageParts = imageParts,
                instruction = instruction
            ).getOrThrow().text
        }
    }

    /**
     * Scans a supplement/vitamin bottle label photo via VISION_OCR JSON mode to pre-fill StackScreen form.
     */
    suspend fun scanSupplementBottleLabel(
        filePath: String,
        isUk: Boolean
    ): Result<ParsedSupplementBottleDraft> = withContext(Dispatchers.IO) {
        runCatching {
            val file = File(filePath)
            require(file.exists()) { "Image file not found" }
            val imageParts = encodeFileAsJpegs(file)
            require(imageParts.isNotEmpty()) { "Could not decode supplement label image" }

            val instruction = """
                Read this supplement or vitamin bottle label and return ONLY valid JSON:
                {
                  "nameEn": "Short product + active ingredient in English",
                  "nameUk": "Short product + active ingredient in Ukrainian",
                  "category": "PROTEIN|CREATINE|PRE_WORKOUT|OMEGA_3|VITAMIN|MINERAL|MEDICATION|OTHER",
                  "defaultDose": 1.0,
                  "unit": "G|MG|MCG|IU|ML|CAPSULE|SCOOP",
                  "servingsRemaining": 60.0,
                  "caffeineMg": null,
                  "notes": "Short serving instruction or key actives"
                }
            """.trimIndent()

            val routed = aiModelRouter.generateVision(
                role = AiTaskRole.VISION_OCR,
                imageParts = imageParts,
                instruction = instruction,
                jsonMode = true
            ).getOrThrow()

            val obj = json.parseToJsonElement(AiModelRouter.extractJsonObject(routed.text)).jsonObject
            val cat = obj["category"]?.jsonPrimitive?.contentOrNull?.let {
                runCatching { SupplementCategory.valueOf(it.uppercase()) }.getOrNull()
            } ?: SupplementCategory.OTHER
            val unit = obj["unit"]?.jsonPrimitive?.contentOrNull?.let {
                runCatching { SupplementUnit.valueOf(it.uppercase()) }.getOrNull()
            } ?: SupplementUnit.CAPSULE

            ParsedSupplementBottleDraft(
                nameEn = obj["nameEn"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() } ?: "Supplement",
                nameUk = obj["nameUk"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() } ?: "Добавка",
                category = cat,
                defaultDose = obj["defaultDose"]?.jsonPrimitive?.doubleOrNull?.takeIf { it > 0.0 } ?: 1.0,
                unit = unit,
                servingsRemaining = obj["servingsRemaining"]?.jsonPrimitive?.doubleOrNull?.takeIf { it > 0.0 },
                caffeineMg = obj["caffeineMg"]?.jsonPrimitive?.intOrNull?.takeIf { it > 0 },
                notes = obj["notes"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() && it != "null" },
                modelUsed = routed.modelUsed
            )
        }
    }

    /**
     * Web Search Grounding via Gemini 2.5 Flash / 2.5 Flash Lite for supplement ingredients & drug interactions.
     * Strictly clinical — NEVER applies coach mood!
     */
    suspend fun checkSupplementWithWebSearch(
        query: String,
        stackNames: List<String>,
        activeMedNames: List<String>,
        allergyNames: List<String>,
        isUk: Boolean
    ): Result<WebSearchAdviceResult> = withContext(Dispatchers.IO) {
        runCatching {
            val lang = if (isUk) "Ukrainian" else "English"
            val sysPrompt = "You are a clinical pharmacology & sports nutrition research assistant. " +
                "Respond concisely in $lang using verified web search facts. Do NOT diagnose. " +
                "Always highlight clinically relevant interactions, timing separation, and upper safe limits."
            val userPrompt = buildString {
                appendLine("Query / Supplement to verify: $query")
                if (stackNames.isNotEmpty()) appendLine("Current supplement stack: ${stackNames.joinToString(", ")}")
                if (activeMedNames.isNotEmpty()) appendLine("Active medications: ${activeMedNames.joinToString(", ")}")
                if (allergyNames.isNotEmpty()) appendLine("Recorded allergies/intolerances: ${allergyNames.joinToString(", ")}")
                appendLine("Provide: 1) Active ingredients & evidence summary; 2) Interactions with current stack/medications; 3) Optimal timing & practical takeaway (max 6 short bullets).")
            }

            val routed = aiModelRouter.generateText(
                role = AiTaskRole.WEB_SEARCH,
                systemPrompt = sysPrompt,
                userPrompt = userPrompt,
                temperature = 0.2,
                maxOutputTokens = 1500
            ).getOrThrow()

            WebSearchAdviceResult(
                markdown = routed.text,
                sources = routed.sources,
                modelUsed = routed.modelUsed
            )
        }
    }

    /**
     * Deep clinical analysis of anonymized blood labs, vitals & active prescriptions for a doctor consultation.
     * Uses DEEP_ANALYSIS (Gemini 4 Hydrogen -> 3.8/3.6/3 Flash). Strictly clinical — NEVER applies coach mood!
     */
    suspend fun generateDeepMedicalAnalysis(isUk: Boolean): Result<DeepMedicalAnalysisResult> = withContext(Dispatchers.IO) {
        runCatching {
            val prefs = prefsRepo.getOnce()
            val today = LocalDate.now()
            val labs = labsRepository.observeReportsWithMarkers().first().take(3)
            val vitals = dailyVitalsDao.getAllOnce().filter { it.deletedAt == null }.sortedBy { it.date }.takeLast(30)
            val bws = bodyWeightDao.getAllAsc()
            val scaleMap = scaleReadingsRepository.readingsByDate.first()
            val canonicalWeightKg = com.gymtracker.app.domain.CanonicalBodyWeightResolver.resolveLatestKg(
                bodyWeights = bws,
                scaleReadingsByDate = scaleMap,
                fallbackKg = prefs.defaultBodyWeightKg
            )
            val rxs = medicalRecordsRepository.observePrescriptions().first()
                .filter { it.deletedAt == null && (it.endDate == null || !it.endDate.isBefore(today)) }
            val stack = supplementRepository.observeAllActiveStack().first()

            val payload = buildJsonObject {
                put("ageYears", JsonPrimitive((today.year - prefs.birthYear).coerceIn(14, 95)))
                put("sex", JsonPrimitive(if (prefs.isMale) "M" else "F"))
                put("heightCm", JsonPrimitive(prefs.heightCm))
                put("weightKg", JsonPrimitive(canonicalWeightKg))
                vitals.mapNotNull { it.restingHr?.toDouble() }.takeIf { it.isNotEmpty() }?.let {
                    put("avgRhr30d", JsonPrimitive(it.average().roundToInt()))
                }
                vitals.mapNotNull { it.sleepMinutes?.div(60.0) }.takeIf { it.isNotEmpty() }?.let {
                    put("avgSleepHours30d", JsonPrimitive((it.average() * 10.0).roundToInt() / 10.0))
                }
                vitals.mapNotNull { it.respiratoryRateAvg }.takeIf { it.isNotEmpty() }?.let {
                    put("avgRespRate30d", JsonPrimitive((it.average() * 10.0).roundToInt() / 10.0))
                }
                put("activeMedications", buildJsonArray {
                    rxs.forEach { add(JsonPrimitive("${it.medicationName} (${it.activeIngredient ?: ""})")) }
                })
                put("supplementStack", buildJsonArray {
                    stack.forEach { add(JsonPrimitive("${it.item.nameEn} ${it.item.defaultDose}${it.item.unit.name}")) }
                })
                put("recentLabs", buildJsonArray {
                    labs.forEach { rep ->
                        add(buildJsonObject {
                            put("date", JsonPrimitive(rep.report.reportDate.toString()))
                            put("markers", buildJsonArray {
                                rep.markers.filter { it.deletedAt == null }.forEach { m ->
                                    add(buildJsonObject {
                                        put("code", JsonPrimitive(m.markerCode))
                                        put("value", JsonPrimitive(m.value))
                                        put("unit", JsonPrimitive(m.unit))
                                        m.labRefMin?.let { put("refMin", JsonPrimitive(it)) }
                                        m.labRefMax?.let { put("refMax", JsonPrimitive(it)) }
                                    })
                                }
                            })
                        })
                    }
                })
            }.toString()

            val lang = if (isUk) "Ukrainian" else "English"
            val sysPrompt = "You are a clinical medical documentation assistant preparing a structured, strictly neutral summary for a physician visit in $lang. " +
                "Do NOT diagnose diseases or prescribe drugs. Highlight out-of-range markers, longitudinal trends, potential supplement/drug interactions, and 3-5 smart questions to ask the doctor."
            val routed = aiModelRouter.generateText(
                role = AiTaskRole.DEEP_ANALYSIS,
                systemPrompt = sysPrompt,
                userPrompt = "Prepare a concise structured doctor-visit analysis from this anonymized health JSON:\n$payload",
                temperature = 0.2,
                maxOutputTokens = 2500
            ).getOrThrow()

            DeepMedicalAnalysisResult(markdown = routed.text, modelUsed = routed.modelUsed)
        }
    }

    private fun localizedPhaseLabel(m: MesocycleState, isUk: Boolean): String {
        val phaseText = when (m.phase) {
            com.gymtracker.app.domain.MesocyclePhase.RAMP_UP -> if (isUk) "Втягування" else "Ramp-up"
            com.gymtracker.app.domain.MesocyclePhase.ACCUMULATION -> if (isUk) "Накопичення" else "Accumulation"
            com.gymtracker.app.domain.MesocyclePhase.INTENSIFICATION -> if (isUk) "Інтенсифікація" else "Intensification"
            com.gymtracker.app.domain.MesocyclePhase.DELOAD -> if (isUk) "Розвантаження" else "Deload"
        }
        return if (m.enabled) {
            if (isUk) "Т${m.weekNumber}/${m.totalWeeks}: $phaseText" else "W${m.weekNumber}/${m.totalWeeks}: $phaseText"
        } else {
            phaseText
        }
    }

    private fun encodeFileAsJpegs(file: File): List<Pair<String, ByteArray>> {
        if (file.extension.equals("pdf", ignoreCase = true)) {
            val pfd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
            return pfd.use {
                PdfRenderer(it).use { renderer ->
                    val pages = renderer.pageCount.coerceAtMost(2)
                    (0 until pages).mapNotNull { idx ->
                        var bmp: Bitmap? = null
                        try {
                            renderer.openPage(idx).use { page ->
                                val scale = (1600f / maxOf(page.width, page.height).coerceAtLeast(1)).coerceIn(1f, 3f)
                                val w = (page.width * scale).toInt().coerceIn(600, 1800)
                                val h = (page.height * scale).toInt().coerceIn(600, 2400)
                                bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                                Canvas(bmp!!).drawColor(Color.WHITE)
                                page.render(bmp!!, null, null, PdfRenderer.Page.RENDER_MODE_FOR_PRINT)
                            }
                            "image/jpeg" to compressJpeg(bmp!!)
                        } finally {
                            runCatching { bmp?.recycle() }
                        }
                    }
                }
            }
        }

        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        val maxDim = maxOf(bounds.outWidth, bounds.outHeight).coerceAtLeast(1)
        var sample = 1
        while (maxDim / sample > 2000) sample *= 2
        val raw = BitmapFactory.decodeFile(
            file.absolutePath,
            BitmapFactory.Options().apply { inSampleSize = sample }
        ) ?: return emptyList()

        val rotated = rotateByExifIfNeeded(file.absolutePath, raw)
        return try {
            listOf("image/jpeg" to compressJpeg(rotated))
        } finally {
            if (rotated !== raw) runCatching { rotated.recycle() }
            runCatching { raw.recycle() }
        }
    }

    private fun compressJpeg(bmp: Bitmap): ByteArray {
        val out = ByteArrayOutputStream()
        bmp.compress(Bitmap.CompressFormat.JPEG, 85, out)
        return out.toByteArray()
    }

    private fun rotateByExifIfNeeded(path: String, src: Bitmap): Bitmap {
        val exif = runCatching { ExifInterface(path) }.getOrNull() ?: return src
        val orientation = exif.getAttributeInt(
            ExifInterface.TAG_ORIENTATION,
            ExifInterface.ORIENTATION_NORMAL
        )
        val degrees = when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> 90f
            ExifInterface.ORIENTATION_ROTATE_180 -> 180f
            ExifInterface.ORIENTATION_ROTATE_270 -> 270f
            else -> 0f
        }
        if (degrees == 0f) return src
        val matrix = Matrix().apply { postRotate(degrees) }
        return Bitmap.createBitmap(src, 0, 0, src.width, src.height, matrix, true)
    }
}
