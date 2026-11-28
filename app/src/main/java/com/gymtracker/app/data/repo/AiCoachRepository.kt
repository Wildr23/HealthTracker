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
import com.gymtracker.app.data.ai.GeminiApiClient
import com.gymtracker.app.data.db.BodyWeightDao
import com.gymtracker.app.data.db.DailyVitalsDao
import com.gymtracker.app.data.db.ExerciseType
import com.gymtracker.app.data.db.OneRmFormula
import com.gymtracker.app.data.db.PeriodicReportDao
import com.gymtracker.app.data.db.PeriodicReportEntity
import com.gymtracker.app.data.db.ReportPeriodType
import com.gymtracker.app.data.db.RoutineDayWithExercises
import com.gymtracker.app.data.db.SetType
import com.gymtracker.app.data.db.SyncState
import com.gymtracker.app.data.prefs.UserPreferencesRepository
import com.gymtracker.app.data.scale.ScaleReadingsRepository
import com.gymtracker.app.domain.AiPayloadBuilder
import com.gymtracker.app.domain.MuscleRecoveryEngine
import com.gymtracker.app.domain.OneRmEngine
import com.gymtracker.app.domain.RecoveryMuscleGroup
import com.gymtracker.app.domain.TrainingInsightsEngine
import com.gymtracker.app.domain.WorkoutSetFilter
import com.gymtracker.app.work.CloudSyncWorker
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.ByteArrayOutputStream
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject
import javax.inject.Singleton

data class PreWorkoutBriefing(
    val title: String,
    val readinessTag: String,
    val summaryMarkdown: String,
    val actionBullets: List<String>,
    val usedAi: Boolean
)

@Singleton
class AiCoachRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val periodicReportDao: PeriodicReportDao,
    private val geminiApiClient: GeminiApiClient,
    private val prefsRepo: UserPreferencesRepository,
    private val workoutRepository: WorkoutRepository,
    private val dailyVitalsDao: DailyVitalsDao,
    private val labsRepository: LabsRepository,
    private val healthJournalRepository: HealthJournalRepository,
    private val supplementRepository: SupplementRepository,
    private val scaleReadingsRepository: ScaleReadingsRepository,
    private val bodyWeightDao: BodyWeightDao
) {
    fun observeReports(): Flow<List<PeriodicReportEntity>> = periodicReportDao.observeAll()

    suspend fun deleteReport(id: Long) = withContext(Dispatchers.IO) {
        periodicReportDao.softDelete(id, Instant.now())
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
            val labs = labsRepository.observeReportsWithMarkers().first()

            val injuredMap = prefs.injuredMuscles.mapNotNull { (k, iso) ->
                val grp = runCatching { RecoveryMuscleGroup.valueOf(k) }.getOrNull() ?: return@mapNotNull null
                val d = runCatching { LocalDate.parse(iso) }.getOrNull() ?: today
                grp to d
            }.toMap()
            val latestSleep = vitals.maxByOrNull { it.date }?.sleepMinutes
            val bwKg = scaleMap.entries.maxByOrNull { it.key }?.value?.weightKg
                ?: bodyWeights.lastOrNull()?.kg
                ?: prefs.defaultBodyWeightKg
            val latestScale = scaleMap.entries.maxByOrNull { it.key }?.value

            val recovery = MuscleRecoveryEngine.computeRecoveryState(
                completedWorkouts = completed,
                now = now,
                injuredMuscles = injuredMap,
                sleepMinutesLastNight = latestSleep,
                formula = prefs.preferredFormula,
                bodyweightKg = bwKg
            )
            val snapshot = TrainingInsightsEngine.analyze(
                completedWorkouts = completed,
                vitals = vitals,
                scaleReadings = scaleMap,
                bodyWeights = bodyWeights,
                supplementLogs = logs,
                supplementStack = stack,
                activePainLogs = pain,
                periodDays = periodDays,
                now = now,
                zoneId = zone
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
                lbmKg = latestScale?.leanBodyMassKg
            )

            val apiKey = prefs.geminiApiKey?.takeIf { it.isNotBlank() }
            val draft = if (apiKey != null) {
                val langInstruction = if (isUk) "Ukrainian (українською мовою)" else "English"
                val sysPrompt = "You are an evidence-based strength & conditioning coach and sports biohacking analyst. " +
                    "Write concisely in $langInstruction. Do NOT diagnose medical diseases. Give practical training, recovery, and nutrition/supplement adjustments based strictly on the provided anonymized JSON metrics."
                val userPrompt = "Analyze this ${periodType.name} training & recovery JSON and return:\n" +
                    "1) A concise Markdown summary (max 6 short bullets covering volume vs MEV/MAV/MRV, progression/plateaus, sleep/RHR, body comp, and flagged lab markers if any).\n" +
                    "2) Exact heading `ACTION_ITEMS:` followed by 3–5 concrete bullet points starting with `- `.\n\nJSON:\n$metricsJson"

                val aiText = runCatching {
                    geminiApiClient.generateText(apiKey, prefs.geminiModel, sysPrompt, userPrompt)
                }.getOrNull()

                if (!aiText.isNullOrBlank()) {
                    AiPayloadBuilder.parseGeminiReportResponse(aiText, metricsJson)
                } else {
                    AiPayloadBuilder.buildOfflineFallbackReport(
                        snapshot = snapshot,
                        periodType = periodType,
                        metricsJson = metricsJson,
                        recovery = recovery,
                        vitals = vitals,
                        isUk = isUk
                    )
                }
            } else {
                AiPayloadBuilder.buildOfflineFallbackReport(
                    snapshot = snapshot,
                    periodType = periodType,
                    metricsJson = metricsJson,
                    recovery = recovery,
                    vitals = vitals,
                    isUk = isUk
                )
            }

            val entity = PeriodicReportEntity(
                periodType = periodType,
                startDate = snapshot.startDate,
                endDate = snapshot.endDate,
                metricsJson = draft.metricsJson,
                aiSummaryMarkdown = draft.summaryMarkdown,
                actionItemsJson = Json.encodeToString(draft.actionItems),
                createdAt = now,
                updatedAt = now,
                syncState = SyncState.PENDING_UPLOAD
            )
            val newId = periodicReportDao.insert(entity)
            CloudSyncWorker.enqueueDebouncedIncremental(context)
            entity.copy(id = newId)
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
            val bwKg = bodyWeightDao.getLatestValid()?.kg ?: prefs.defaultBodyWeightKg
            val pain = healthJournalRepository.observeActivePainLogs(72).first()

            val injuredMap = prefs.injuredMuscles.mapNotNull { (k, iso) ->
                val grp = runCatching { RecoveryMuscleGroup.valueOf(k) }.getOrNull() ?: return@mapNotNull null
                val d = runCatching { LocalDate.parse(iso) }.getOrNull() ?: today
                grp to d
            }.toMap()
            val recovery = MuscleRecoveryEngine.computeRecoveryState(
                completedWorkouts = completed,
                now = now,
                injuredMuscles = injuredMap,
                sleepMinutesLastNight = latestVitals?.sleepMinutes,
                formula = prefs.preferredFormula,
                bodyweightKg = bwKg
            )

            val bestE1rms = mutableMapOf<Long, Double>()
            for (wf in completed) {
                for (we in wf.exercises) {
                    if (we.exercise.type != ExerciseType.WEIGHTED) continue
                    val best = we.sets
                        .filter {
                            it.setType != SetType.WARMUP &&
                                WorkoutSetFilter.isCompletedForStats(wf.workout, it) &&
                                (it.weightKg ?: 0.0) > 0.0 &&
                                (it.reps ?: 0) in 1..15
                        }
                        .mapNotNull {
                            OneRmEngine.calculate(it.weightKg!!, it.reps!!, OneRmFormula.EPLEY, it.rpe)?.e1rmKg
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
                exerciseBestE1rms = bestE1rms
            )
            val offlineDraft = AiPayloadBuilder.buildOfflinePreWorkoutBriefing(
                day = day,
                recovery = recovery,
                latestVitals = latestVitals,
                activePainLogs = pain,
                exerciseBestE1rms = bestE1rms,
                payloadJson = payloadJson,
                isUk = isUk
            )

            val apiKey = prefs.geminiApiKey?.takeIf { it.isNotBlank() }
            if (apiKey != null) {
                val langInstruction = if (isUk) "Ukrainian" else "English"
                val sysPrompt = "You are a concise strength coach giving a pre-workout briefing in $langInstruction. " +
                    "Use only the anonymized JSON metrics. Suggest concrete target working weights/reps or deload/exercise swap if pain or low sleep/recovery is present."
                val userPrompt = "Generate a crisp pre-workout briefing:\n" +
                    "1) 2-sentence readiness & load recommendation.\n" +
                    "2) Heading `ACTION_ITEMS:` followed by 3–5 concrete exercise/load bullets starting with `- `.\n\nJSON:\n$payloadJson"
                val aiRaw = runCatching {
                    geminiApiClient.generateText(apiKey, prefs.geminiModel, sysPrompt, userPrompt)
                }.getOrNull()
                if (!aiRaw.isNullOrBlank()) {
                    val parsed = AiPayloadBuilder.parseGeminiReportResponse(aiRaw, payloadJson)
                    return@runCatching PreWorkoutBriefing(
                        title = offlineDraft.title,
                        readinessTag = offlineDraft.readinessTag,
                        summaryMarkdown = parsed.summaryMarkdown,
                        actionBullets = parsed.actionItems.ifEmpty { offlineDraft.actionBullets },
                        usedAi = true
                    )
                }
            }

            PreWorkoutBriefing(
                title = offlineDraft.title,
                readinessTag = offlineDraft.readinessTag,
                summaryMarkdown = offlineDraft.summaryMarkdown,
                actionBullets = offlineDraft.actionBullets,
                usedAi = false
            )
        }
    }

    suspend fun extractTextWithGeminiVision(filePath: String): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val prefs = prefsRepo.getOnce()
            val apiKey = prefs.geminiApiKey?.takeIf { it.isNotBlank() }
                ?: error("Gemini API key is not configured")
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

            geminiApiClient.extractDocumentTextWithVision(
                apiKey = apiKey,
                model = prefs.geminiModel,
                imageParts = imageParts,
                instruction = instruction
            )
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
