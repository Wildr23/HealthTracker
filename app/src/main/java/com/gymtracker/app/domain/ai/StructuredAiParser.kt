package com.gymtracker.app.domain.ai

import com.gymtracker.app.data.ai.AiModelRouter
import com.gymtracker.app.data.db.ReportPeriodType
import com.gymtracker.app.data.db.SupplementCategory
import com.gymtracker.app.data.prefs.AiCoachMood
import com.gymtracker.app.domain.AdaptiveEnergyStatus
import com.gymtracker.app.domain.GymReadinessDecision
import com.gymtracker.app.domain.IngredientTag
import com.gymtracker.app.domain.MesocyclePhase
import com.gymtracker.app.domain.PrEngine
import com.gymtracker.app.domain.RecoveryMuscleGroup
import com.gymtracker.app.domain.holistic.HolisticHealthSnapshot
import com.gymtracker.app.domain.holistic.HolisticLabStatus
import com.gymtracker.app.domain.holistic.NormalizedDoseUnit
import com.gymtracker.app.domain.holistic.PlainVolumeStatus
import com.gymtracker.app.domain.holistic.StackOptimizationActionType
import com.gymtracker.app.domain.holistic.StackOptimizationItem
import com.gymtracker.app.domain.holistic.StackOptimizationType
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

// =============================================================================
// Phase 5.1 — Strict StructuredWorkoutRecap (schemaVersion = 2)
// =============================================================================

@Serializable
enum class WorkoutRecapCardCategory {
    PERFORMANCE,
    CARDIO_SAFETY,
    NEXT_SESSION
}

@Serializable
data class WorkoutRecapGoalImpact(
    val exerciseName: String,
    val summary: String,
    val currentE1rmKg: Double? = null,
    val targetWeightKg: Double? = null,
    val progressPercent: Int? = null
)

@Serializable
data class WorkoutRecapCard(
    val category: WorkoutRecapCardCategory,
    val title: String,
    val bullets: List<String> = emptyList()
)

@Serializable
data class WorkoutRecapNextTarget(
    val exerciseSlug: String,
    val exerciseName: String? = null,
    val targetWeightKg: Double? = null,
    val targetReps: String = "",
    val note: String? = null
)

@Serializable
data class StructuredWorkoutRecap(
    val schemaVersion: Int = 2,
    val workoutId: Long = 0L,
    val verdict: String = "",
    val moodUsed: String = AiCoachMood.SUPPORTIVE.name,
    val goalImpact: WorkoutRecapGoalImpact? = null,
    val cards: List<WorkoutRecapCard> = emptyList(),
    val nextTargets: List<WorkoutRecapNextTarget> = emptyList(),
    val usedAi: Boolean = false,
    val modelUsed: String? = null
)

// =============================================================================
// Phase 5.2 — Strict StructuredPeriodicReport (schemaVersion = 2)
// =============================================================================

@Serializable
enum class ReportPillar {
    TRAINING,
    SLEEP_RECOVERY,
    STACK_ADHERENCE,
    LABS_OPTIMIZATION
}

@Serializable
enum class ReportSectionStatus {
    GOOD,
    CAUTION,
    ATTENTION
}

@Serializable
data class StructuredReportSection(
    val pillar: ReportPillar,
    val status: ReportSectionStatus,
    val headline: String,
    val bullets: List<String> = emptyList()
)

@Serializable
data class StructuredReportActionItem(
    val title: String,
    val detail: String = "",
    val targetRoute: String = "RECOVERY" // GYM_GOALS | STACK | FOOD | LABS | SLEEP | RECOVERY
)

@Serializable
data class StructuredPeriodicReport(
    val schemaVersion: Int = 2,
    val periodLabel: String = "",
    val overallScoreLabel: String = "",
    val executiveVerdict: String = "",
    val sections: List<StructuredReportSection> = emptyList(),
    val actionPlan: List<StructuredReportActionItem> = emptyList(),
    val disclaimer: String? = null,
    val usedAi: Boolean = false,
    val modelUsed: String? = null,
    val offlineReason: String? = null
)

// =============================================================================
// P0 Hard Clinical Boundary Policy for AiCoachMood
// =============================================================================

data class AiPromptSpec(
    val systemPrompt: String,
    val userPrompt: String,
    val jsonMode: Boolean,
    val relaxedSafety: Boolean,
    val effectiveMood: AiCoachMood?
)

/**
 * Enforces the hard clinical boundary for `AiCoachMood`:
 * - Periodic Reports (Training + Sleep + Stack + Blood Labs) -> ALWAYS 100% objective/clinical, mood NEVER injected, `relaxedSafety = false`.
 * - Pre-Workout Safety Briefings (Readiness + Sleep/HR Nadir + Pain + Load) -> ALWAYS 100% objective/clinical, mood NEVER injected, `relaxedSafety = false`.
 * - Post-Workout Recaps -> `AiCoachMood` strictly scoped to gym motivation (`verdict` & `PERFORMANCE` tone only); `CARDIO_SAFETY` and `NEXT_SESSION` / `nextTargets` stay strictly clinical & numeric.
 */
object AiClinicalPromptPolicy {

    fun buildPeriodicReportPrompt(
        periodType: ReportPeriodType,
        metricsJson: String,
        cycleNote: String,
        isUk: Boolean
    ): AiPromptSpec {
        val lang = if (isUk) "Ukrainian (українською мовою)" else "English"
        val ukPurityRule = if (isUk) {
            " UKRAINIAN LANGUAGE PURITY: Strictly forbid raw internal enum keys (RED_RECOVERY, GREEN_PUSH, AMBER_AUTOREGULATE, RAPID_LOSS_LBM_RISK, ON_TRACK, INSUFFICIENT_DATA, LOSING_TOO_SLOW, GAINING_TOO_FAST, GAINING_TOO_SLOW, PLATEAU), untranslated English words (e.g. baseline — use «базовий рівень»), and Russianisms (e.g. возобновлення, восстановлення — use «відновлення»; углеводи — use «вуглеводи»; ужин — use «вечеря»)."
        } else ""
        val nutritionGuidance = " NUTRITION & SLEEP RULES: " +
            "Protein is a macronutrient evaluated STRICTLY from `nutritionSummary` (`avgDailyTotalProteinG` in g/day and `proteinGPerKgLbm` in g/kg LBM, or `proteinGPerKgBodyWeight`) — NEVER treat protein powder as a mandatory supplement or report low Stack protein adherence. " +
            "Evaluate calorie adherence (`avgDailyKcal` vs `targetKcal`) and `adaptiveEnergy` TDEE/weight-trend status. " +
            "If BOTH late meals (`lateMealNightsCount` > 0 or late `avgLastMealTimeLocal`) AND late nocturnal HR nadir (`sleepHrNadirPct` > 0.72 or `avgLateMealNadirPct` > `avgEarlyMealNadirPct`) occur, explicitly correlate late eating with delayed nocturnal cardiac recovery. " +
            "Use `targetRoute`: \"FOOD\" for any nutrition, calorie, total-protein, or meal-timing action plan items."
        val sysPrompt = "You are an evidence-based sports physiologist and clinical wellness analyst. " +
            "Write concisely, objectively, and neutrally in $lang. " +
            "CRITICAL CLINICAL BOUNDARY: Maintain a 100% objective, clinical tone across all training, sleep, recovery, nutrition, supplement, and blood lab sections. " +
            "Never use slang, profanity, or hype. Do NOT diagnose diseases or prescribe drugs." +
            nutritionGuidance +
            ukPurityRule +
            " Return ONLY valid JSON matching schemaVersion=2:\n" +
            """{"schemaVersion":2,"periodLabel":"...","overallScoreLabel":"...","executiveVerdict":"Max 2 concise sentences.","sections":[{"pillar":"TRAINING","status":"GOOD|CAUTION|ATTENTION","headline":"...","bullets":["..."]},{"pillar":"SLEEP_RECOVERY","status":"GOOD|CAUTION|ATTENTION","headline":"...","bullets":["..."]},{"pillar":"STACK_ADHERENCE","status":"GOOD|CAUTION|ATTENTION","headline":"...","bullets":["..."]},{"pillar":"LABS_OPTIMIZATION","status":"GOOD|CAUTION|ATTENTION","headline":"...","bullets":["..."]}],"actionPlan":[{"title":"<=12 words","detail":"<=20 words","targetRoute":"GYM_GOALS|STACK|FOOD|LABS|SLEEP|RECOVERY"}]}"""
        val userPrompt = "Analyze this anonymized ${periodType.name} holistic health snapshot JSON ($cycleNote) and return the strict 4-pillar StructuredPeriodicReport v2 JSON covering TRAINING, SLEEP_RECOVERY (including late-meal vs nocturnal HR nadir correlation when present), STACK_ADHERENCE (nutritionSummary total daily protein in g/day & g/kg LBM, calories/TDEE, plus micronutrient/ergogenic stack adherence: creatine, vitamins, minerals, caffeine), and LABS_OPTIMIZATION (flagged markers + safety-verified stack adjustments).\n\nJSON:\n$metricsJson"

        return AiPromptSpec(
            systemPrompt = sysPrompt,
            userPrompt = userPrompt,
            jsonMode = true,
            relaxedSafety = false,
            effectiveMood = null
        )
    }

    fun buildPreWorkoutBriefingPrompt(
        payloadJson: String,
        isUk: Boolean
    ): AiPromptSpec {
        val lang = if (isUk) "Ukrainian (українською мовою)" else "English"
        val ukPurityRule = if (isUk) {
            " UKRAINIAN LANGUAGE PURITY: Never output raw enum keys (FASTED, LOW_CARBS_RECENT, WELL_FUELED, RED_RECOVERY, GREEN_PUSH) or Russianisms (возобновлення, углеводи, ужин)."
        } else ""
        val sysPrompt = "You are an objective, evidence-based strength & recovery specialist writing a clinical pre-workout readiness, fueling & safety briefing in $lang. " +
            "CRITICAL CLINICAL BOUNDARY: Keep all readiness assessments, sleep/HR nadir warnings, pre-workout fueling/carb guidance, pain modifications, and weight/rep/deload numbers 100% objective and clinical. " +
            "Never use profanity, slang, or persona banter. Do NOT diagnose medical conditions." +
            ukPurityRule
        val userPrompt = "Generate a crisp, objective pre-workout briefing from this anonymized JSON:\n" +
            "1) 2-sentence readiness, sleep/HR nadir, fueling & load safety recommendation.\n" +
            "2) Heading `ACTION_ITEMS:` followed by 3–5 concrete exercise/load/fueling/safety bullets starting with `- ` (if `preWorkoutFueling` is present, include a concrete carb/hydration/caffeine fueling callout).\n\nJSON:\n$payloadJson"

        return AiPromptSpec(
            systemPrompt = sysPrompt,
            userPrompt = userPrompt,
            jsonMode = false,
            relaxedSafety = false,
            effectiveMood = null
        )
    }

    fun buildPostWorkoutRecapPrompt(
        payloadJson: String,
        effectiveMood: AiCoachMood,
        isUk: Boolean
    ): AiPromptSpec {
        val lang = if (isUk) "Ukrainian (українською мовою)" else "English"
        val persona = AiModelRouter.personaInstruction(effectiveMood, isUk)
        val ukPurityRule = if (isUk) {
            " UKRAINIAN LANGUAGE PURITY: Never output raw enum keys or Russianisms (возобновлення, углеводи, ужин — use «відновлення», «вуглеводи», «вечеря»)."
        } else ""
        val sysPrompt = "You are a strength coach generating a strict v2 JSON post-workout recap in $lang. " +
            "Apply the coach tone ONLY to `verdict` (single punchy sentence, max 22 words) and `PERFORMANCE` card motivation. " +
            "CRITICAL CLINICAL BOUNDARY: Keep `CARDIO_SAFETY` (HR, SpO2, sleep, pain, recovery, post-workout protein/carbs) and `NEXT_SESSION` / `nextTargets` (exact weights, reps, RIR) 100% objective, clinical, and unaltered by mood. " +
            "When `todayNutrition` is present, evaluate TOTAL protein (`totalProteinG` = food + Stack, never Stack powder alone) and remaining kcal/protein for post-workout recovery." +
            ukPurityRule +
            " Return ONLY valid JSON:\n" +
            """{"schemaVersion":2,"verdict":"<=22 words","moodUsed":"${effectiveMood.name}","goalImpact":{"exerciseName":"...","summary":"..."},"cards":[{"category":"PERFORMANCE","title":"...","bullets":["max 3 bullets, <=16 words each"]},{"category":"CARDIO_SAFETY","title":"...","bullets":["..."]},{"category":"NEXT_SESSION","title":"...","bullets":["..."]}],"nextTargets":[{"exerciseSlug":"...","targetWeightKg":100.0,"targetReps":"5x5","note":"..."}]}""" +
            " $persona"
        val userPrompt = "Summarize this completed workout JSON into StructuredWorkoutRecap v2:\n$payloadJson"

        return AiPromptSpec(
            systemPrompt = sysPrompt,
            userPrompt = userPrompt,
            jsonMode = true,
            relaxedSafety = effectiveMood == AiCoachMood.BRATISHKA_HARDCORE,
            effectiveMood = effectiveMood
        )
    }
}

// =============================================================================
// Parser + Legacy v1 Fallbacks + Deterministic Offline Builders
// =============================================================================

object StructuredAiParser {

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        encodeDefaults = true
    }

    private val allowedRoutes = setOf("GYM_GOALS", "STACK", "FOOD", "LABS", "SLEEP", "RECOVERY")

    fun encodeWorkoutRecap(recap: StructuredWorkoutRecap): String = json.encodeToString(recap)

    fun encodePeriodicReport(report: StructuredPeriodicReport): String = json.encodeToString(report)

    /**
     * Parses v2 [StructuredWorkoutRecap], legacy v1 `PostWorkoutAiRecap`, or plain/malformed text safely.
     */
    fun parseWorkoutRecap(
        raw: String?,
        workoutId: Long = 0L,
        isUk: Boolean = false,
        usedAi: Boolean? = null,
        modelUsed: String? = null,
        fallbackMood: String = AiCoachMood.SUPPORTIVE.name
    ): StructuredWorkoutRecap? {
        val text = raw?.trim().orEmpty()
        if (text.isBlank()) return null

        val extracted = AiModelRouter.extractJsonObject(text)
        val obj = runCatching { json.parseToJsonElement(extracted) as? JsonObject }.getOrNull()
        if (obj != null) {
            val schemaVer = obj["schemaVersion"]?.jsonPrimitive?.intOrNull
            val hasV2Cards = obj["cards"] != null
            if (schemaVer == 2 || hasV2Cards) {
                val verdict = obj["verdict"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                val moodUsed = obj["moodUsed"]?.jsonPrimitive?.contentOrNull
                    ?: obj["effectiveMood"]?.jsonPrimitive?.contentOrNull
                    ?: fallbackMood
                val goalObj = obj["goalImpact"] as? JsonObject
                val goalImpact = goalObj?.let { g ->
                    val exName = g["exerciseName"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                    val summary = g["summary"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                    if (exName.isNotBlank() || summary.isNotBlank()) {
                        WorkoutRecapGoalImpact(
                            exerciseName = exName,
                            summary = summary,
                            currentE1rmKg = g["currentE1rmKg"]?.jsonPrimitive?.doubleOrNull,
                            targetWeightKg = g["targetWeightKg"]?.jsonPrimitive?.doubleOrNull,
                            progressPercent = g["progressPercent"]?.jsonPrimitive?.intOrNull
                        )
                    } else null
                }
                val cards = runCatching {
                    obj["cards"]?.jsonArray?.mapNotNull { el ->
                        val cObj = el.jsonObject
                        val cat = cObj["category"]?.jsonPrimitive?.contentOrNull?.let {
                            runCatching { WorkoutRecapCardCategory.valueOf(it.uppercase(Locale.US)) }.getOrNull()
                        } ?: return@mapNotNull null
                        val title = cObj["title"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                            .ifBlank { defaultCardTitle(cat, isUk) }
                        val bullets = cObj["bullets"]?.jsonArray
                            ?.mapNotNull { it.jsonPrimitive.contentOrNull?.trim()?.takeIf { s -> s.isNotBlank() } }
                            ?.take(3)
                            .orEmpty()
                        if (bullets.isEmpty()) return@mapNotNull null
                        WorkoutRecapCard(category = cat, title = title, bullets = bullets)
                    }.orEmpty()
                }.getOrDefault(emptyList())

                val nextTargets = runCatching {
                    obj["nextTargets"]?.jsonArray?.mapNotNull { el ->
                        val tObj = el.jsonObject
                        val slug = tObj["exerciseSlug"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                        val name = tObj["exerciseName"]?.jsonPrimitive?.contentOrNull?.trim()
                        val w = tObj["targetWeightKg"]?.jsonPrimitive?.doubleOrNull
                        val reps = tObj["targetReps"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                        val note = tObj["note"]?.jsonPrimitive?.contentOrNull?.trim()?.takeIf { it.isNotBlank() && it != "null" }
                        if (slug.isBlank() && name.isNullOrBlank()) return@mapNotNull null
                        WorkoutRecapNextTarget(
                            exerciseSlug = slug.ifBlank { name.orEmpty().lowercase(Locale.US).replace(" ", "_") },
                            exerciseName = name,
                            targetWeightKg = w,
                            targetReps = reps,
                            note = note
                        )
                    }.orEmpty()
                }.getOrDefault(emptyList())

                if (verdict.isNotBlank() || cards.isNotEmpty()) {
                    return StructuredWorkoutRecap(
                        schemaVersion = 2,
                        workoutId = obj["workoutId"]?.jsonPrimitive?.contentOrNull?.toLongOrNull() ?: workoutId,
                        verdict = clampWords(verdict.ifBlank { cards.first().bullets.firstOrNull().orEmpty() }, 28),
                        moodUsed = moodUsed,
                        goalImpact = goalImpact,
                        cards = cards,
                        nextTargets = nextTargets,
                        usedAi = usedAi ?: (obj["usedAi"]?.jsonPrimitive?.contentOrNull?.toBooleanStrictOrNull() ?: false),
                        modelUsed = modelUsed ?: obj["modelUsed"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() && it != "null" }
                    )
                }
            }

            // Legacy v1 PostWorkoutAiRecap JSON fallback
            val v1Verdict = obj["verdict"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
            val v1Cns = obj["cnsAndHealth"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
            val v1Bullets = runCatching {
                obj["nextSessionBullets"]?.jsonArray
                    ?.mapNotNull { it.jsonPrimitive.contentOrNull?.trim()?.takeIf { s -> s.isNotBlank() } }
                    ?.take(3)
                    .orEmpty()
            }.getOrDefault(emptyList())
            if (v1Verdict.isNotBlank() || v1Cns.isNotBlank() || v1Bullets.isNotEmpty()) {
                val cards = buildList {
                    if (v1Cns.isNotBlank()) {
                        add(
                            WorkoutRecapCard(
                                category = WorkoutRecapCardCategory.CARDIO_SAFETY,
                                title = defaultCardTitle(WorkoutRecapCardCategory.CARDIO_SAFETY, isUk),
                                bullets = listOf(v1Cns)
                            )
                        )
                    }
                    if (v1Bullets.isNotEmpty()) {
                        add(
                            WorkoutRecapCard(
                                category = WorkoutRecapCardCategory.NEXT_SESSION,
                                title = defaultCardTitle(WorkoutRecapCardCategory.NEXT_SESSION, isUk),
                                bullets = v1Bullets
                            )
                        )
                    }
                }
                return StructuredWorkoutRecap(
                    schemaVersion = 1,
                    workoutId = obj["workoutId"]?.jsonPrimitive?.contentOrNull?.toLongOrNull() ?: workoutId,
                    verdict = v1Verdict.ifBlank { v1Cns },
                    moodUsed = obj["effectiveMood"]?.jsonPrimitive?.contentOrNull ?: fallbackMood,
                    goalImpact = null,
                    cards = cards,
                    nextTargets = emptyList(),
                    usedAi = usedAi ?: (obj["usedAi"]?.jsonPrimitive?.contentOrNull?.toBooleanStrictOrNull() ?: false),
                    modelUsed = modelUsed ?: obj["modelUsed"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() && it != "null" }
                )
            }
        }

        // Malformed / plain-text / Markdown fallback
        val lines = text.lines().map { it.trim().removePrefix("- ").removePrefix("* ").removePrefix("• ").trim() }
            .filter { it.isNotBlank() && !it.startsWith("{") && !it.startsWith("}") }
        if (lines.isEmpty()) return null
        val verdictLine = lines.first()
        val extraBullets = lines.drop(1).take(3)
        return StructuredWorkoutRecap(
            schemaVersion = 1,
            workoutId = workoutId,
            verdict = verdictLine,
            moodUsed = fallbackMood,
            cards = if (extraBullets.isNotEmpty()) {
                listOf(
                    WorkoutRecapCard(
                        category = WorkoutRecapCardCategory.PERFORMANCE,
                        title = defaultCardTitle(WorkoutRecapCardCategory.PERFORMANCE, isUk),
                        bullets = extraBullets
                    )
                )
            } else emptyList(),
            usedAi = usedAi ?: false,
            modelUsed = modelUsed
        )
    }

    /**
     * Parses v2 [StructuredPeriodicReport] JSON, or gracefully converts legacy v1 Markdown + action items JSON.
     * When [offlineFallback] is supplied, any missing mandatory 4-pillar section is automatically backfilled.
     */
    fun parsePeriodicReport(
        rawSummary: String?,
        actionItemsJson: String? = null,
        startDate: LocalDate? = null,
        endDate: LocalDate? = null,
        periodType: ReportPeriodType = ReportPeriodType.WEEKLY,
        isUk: Boolean = false,
        usedAi: Boolean? = null,
        modelUsed: String? = null,
        offlineFallback: StructuredPeriodicReport? = null
    ): StructuredPeriodicReport {
        val text = rawSummary?.trim().orEmpty()
        val extracted = AiModelRouter.extractJsonObject(text)
        val obj = if (extracted.startsWith("{")) {
            runCatching { json.parseToJsonElement(extracted) as? JsonObject }.getOrNull()
        } else null

        if (obj != null && (obj["schemaVersion"]?.jsonPrimitive?.intOrNull == 2 || obj["sections"] != null)) {
            val parsedSections = runCatching {
                obj["sections"]?.jsonArray?.mapNotNull { el ->
                    val sObj = el.jsonObject
                    val pillar = sObj["pillar"]?.jsonPrimitive?.contentOrNull?.let { raw ->
                        parseReportPillar(raw)
                    } ?: return@mapNotNull null
                    val status = sObj["status"]?.jsonPrimitive?.contentOrNull?.let { raw ->
                        parseReportSectionStatus(raw)
                    } ?: ReportSectionStatus.GOOD
                    val headline = sObj["headline"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                        .ifBlank { defaultPillarTitle(pillar, isUk) }
                    val bullets = sObj["bullets"]?.jsonArray
                        ?.mapNotNull { it.jsonPrimitive.contentOrNull?.trim()?.takeIf { s -> s.isNotBlank() } }
                        ?.take(4)
                        .orEmpty()
                    StructuredReportSection(pillar = pillar, status = status, headline = headline, bullets = bullets)
                }.orEmpty()
            }.getOrDefault(emptyList())

            val parsedActions = runCatching {
                obj["actionPlan"]?.jsonArray?.mapNotNull { el ->
                    val aObj = el.jsonObject
                    val title = aObj["title"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                    if (title.isBlank()) return@mapNotNull null
                    val detail = aObj["detail"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                    val rawRoute = aObj["targetRoute"]?.jsonPrimitive?.contentOrNull?.trim()?.uppercase(Locale.US).orEmpty()
                    val route = if (rawRoute in allowedRoutes) rawRoute else "RECOVERY"
                    StructuredReportActionItem(title = title, detail = detail, targetRoute = route)
                }.orEmpty()
            }.getOrDefault(emptyList())

            val byPillar = parsedSections.associateBy { it.pillar }
            val fallbackByPillar = offlineFallback?.sections?.associateBy { it.pillar }.orEmpty()
            val completeSections = ReportPillar.entries.mapNotNull { pillar ->
                byPillar[pillar]?.takeIf { it.bullets.isNotEmpty() }
                    ?: fallbackByPillar[pillar]
                    ?: byPillar[pillar]
            }

            if (completeSections.isNotEmpty()) {
                val periodLabel = obj["periodLabel"]?.jsonPrimitive?.contentOrNull?.trim().takeIf { !it.isNullOrBlank() }
                    ?: offlineFallback?.periodLabel
                    ?: formatPeriodLabel(startDate, endDate, periodType, isUk)
                val overallScore = obj["overallScoreLabel"]?.jsonPrimitive?.contentOrNull?.trim().takeIf { !it.isNullOrBlank() }
                    ?: offlineFallback?.overallScoreLabel
                    ?: (if (isUk) "Огляд періоду" else "Period Summary")
                val execVerdict = obj["executiveVerdict"]?.jsonPrimitive?.contentOrNull?.trim().takeIf { !it.isNullOrBlank() }
                    ?: offlineFallback?.executiveVerdict
                    ?: completeSections.first().headline

                return StructuredPeriodicReport(
                    schemaVersion = 2,
                    periodLabel = periodLabel,
                    overallScoreLabel = overallScore,
                    executiveVerdict = execVerdict,
                    sections = completeSections,
                    actionPlan = parsedActions.ifEmpty { offlineFallback?.actionPlan.orEmpty() },
                    disclaimer = obj["disclaimer"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() && it != "null" }
                        ?: clinicalDisclaimer(isUk),
                    usedAi = usedAi ?: (obj["usedAi"]?.jsonPrimitive?.contentOrNull?.toBooleanStrictOrNull() ?: false),
                    modelUsed = modelUsed ?: obj["modelUsed"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() && it != "null" }
                )
            }
        }

        // If offline fallback is provided and Gemini returned malformed / unusable output, return clean v2 offline report
        if (offlineFallback != null && (text.isBlank() || text.startsWith("{"))) {
            return offlineFallback
        }

        // Legacy v1 Markdown + actionItemsJson conversion
        val legacyActions = parseLegacyActionItems(actionItemsJson)
        val cleanedLines = text
            .replace("### ", "")
            .replace("**", "")
            .lines()
            .map { it.trim().removePrefix("- ").removePrefix("* ").removePrefix("• ").trim() }
            .filter { it.isNotBlank() && !it.startsWith("{") && !it.startsWith("}") }

        val periodLabel = formatPeriodLabel(startDate, endDate, periodType, isUk)
        val exec = cleanedLines.firstOrNull()
            ?: (if (isUk) "Збережений звіт періоду." else "Saved period report.")
        val bullets = cleanedLines.drop(1).ifEmpty { listOf(exec) }.take(6)

        return StructuredPeriodicReport(
            schemaVersion = 1,
            periodLabel = periodLabel,
            overallScoreLabel = if (isUk) "Архівний звіт (v1)" else "Legacy Report (v1)",
            executiveVerdict = exec,
            sections = listOf(
                StructuredReportSection(
                    pillar = ReportPillar.TRAINING,
                    status = ReportSectionStatus.GOOD,
                    headline = if (isUk) "Зведення періоду" else "Period Summary",
                    bullets = bullets
                )
            ),
            actionPlan = legacyActions.map { act ->
                StructuredReportActionItem(title = act, detail = "", targetRoute = "RECOVERY")
            },
            disclaimer = clinicalDisclaimer(isUk),
            usedAi = usedAi ?: false,
            modelUsed = modelUsed
        )
    }

    /**
     * Deterministic offline builder producing a complete 4-pillar [StructuredPeriodicReport] v2
     * directly from [HolisticHealthSnapshot] + [SupplementLabGapEngine] items.
     */
    fun buildOfflineStructuredPeriodicReport(
        snapshot: HolisticHealthSnapshot,
        gapItems: List<StackOptimizationItem>,
        periodType: ReportPeriodType,
        isUk: Boolean
    ): StructuredPeriodicReport {
        val periodLabel = formatPeriodLabel(snapshot.startDate, snapshot.endDate, periodType, isUk)

        // 1. TRAINING pillar
        val isDeloadPhase = snapshot.training.mesocycle?.let {
            it.enabled && it.phase == MesocyclePhase.DELOAD
        } == true
        val overreached = snapshot.training.muscleVolumes.filter { it.plainStatus == PlainVolumeStatus.OVERREACHED }
        val underTarget = snapshot.training.muscleVolumes.filter { it.plainStatus == PlainVolumeStatus.UNDER_TARGET && it.mev > 0 }
        val trainingStatus = when {
            overreached.isNotEmpty() || (!isDeloadPhase && snapshot.training.regressing.isNotEmpty()) -> ReportSectionStatus.ATTENTION
            !isDeloadPhase && (snapshot.training.workoutCount == 0 || snapshot.training.plateaus.isNotEmpty()) -> ReportSectionStatus.CAUTION
            else -> ReportSectionStatus.GOOD
        }
        val tonsStr = String.format(Locale.US, "%.1f", snapshot.training.totalTonnageKg / 1000.0)
        val trainingBullets = buildList {
            add(
                if (isUk) "Тренувань: ${snapshot.training.workoutCount} • Робочих сетів: ${snapshot.training.totalWorkSets} • Тоннаж: $tonsStr т."
                else "Workouts: ${snapshot.training.workoutCount} • Work sets: ${snapshot.training.totalWorkSets} • Tonnage: $tonsStr t."
            )
            if (isDeloadPhase) {
                add(
                    if (isUk) "Активна фаза розвантаження (Deload) — знижений обсяг є плановим для відновлення ЦНС."
                    else "Active Deload phase — lower weekly set volume is intentional for CNS recovery."
                )
            }
            snapshot.training.progressing.firstOrNull()?.let { p ->
                val name = if (isUk) p.nameUk else p.nameEn
                add(
                    if (isUk) "Прогрес: $name +${String.format(Locale.US, "%.1f", p.deltaPercent)}% (${formatKgOneDecimal(p.latestE1rmKg)} кг e1RM)."
                    else "Progressing: $name +${String.format(Locale.US, "%.1f", p.deltaPercent)}% (${formatKgOneDecimal(p.latestE1rmKg)} kg e1RM)."
                )
            }
            if (overreached.isNotEmpty()) {
                val names = overreached.take(2).joinToString(", ") { localizedMuscleGroupName(it.group, isUk) }
                add(
                    if (isUk) "Перевищений обсяг: $names — контролюй відновлення або зменш на 2–3 сети."
                    else "High volume load: $names — watch recovery or trim 2–3 working sets."
                )
            } else if (!isDeloadPhase && snapshot.training.plateaus.isNotEmpty()) {
                val p = snapshot.training.plateaus.first()
                val name = if (isUk) p.nameUk else p.nameEn
                val sessWord = pluralUk(p.sessionsCount, "сесія", "сесії", "сесій")
                add(
                    if (isUk) "Плато: $name (${p.sessionsCount} $sessWord) — додай мікрокрок або паузні повторення."
                    else "Plateau: $name (${p.sessionsCount} sessions) — try micro-loading or tempo pauses."
                )
            }
            snapshot.training.exerciseGoals.firstOrNull()?.let { g ->
                val gName = if (isUk) g.nameUk else g.nameEn
                val pctPart = g.progressPercent?.let { "$it%" } ?: "—"
                add(
                    if (isUk) "Ціль: $gName → ${formatKgOneDecimal(g.targetWeightKg)} кг ($pctPart)."
                    else "Goal: $gName -> ${formatKgOneDecimal(g.targetWeightKg)} kg ($pctPart)."
                )
            }
        }.take(4)

        // 2. SLEEP_RECOVERY pillar
        val sv = snapshot.sleepVitals
        val lateNadir = (sv.avgSleepHrNadirPct ?: sv.latestSleepHrNadirPct ?: 0.0) > 0.72
        val heavyDebt = (sv.sleepDebt3dMinutes ?: 0) >= 180
        val sleepStatus = when {
            sv.gymDecision == GymReadinessDecision.RED_RECOVERY || heavyDebt || (sv.spo2MinNight != null && sv.spo2MinNight < 90.0) -> ReportSectionStatus.ATTENTION
            sv.gymDecision == GymReadinessDecision.AMBER_AUTOREGULATE || lateNadir || (sv.sleepDebt3dMinutes ?: 0) >= 90 -> ReportSectionStatus.CAUTION
            else -> ReportSectionStatus.GOOD
        }
        val sleepBullets = buildList {
            if (sv.avgSleepMinutes != null) {
                val h = sv.avgSleepMinutes / 60
                val m = sv.avgSleepMinutes % 60
                val debtPart = sv.sleepDebt3dMinutes?.takeIf { it > 0 }?.let {
                    if (isUk) " • 3-дн. борг сну: ${it} хв" else " • 3-day sleep debt: ${it} min"
                }.orEmpty()
                add(
                    if (isUk) "Середній сон: ${h} год ${m} хв$debtPart."
                    else "Average sleep: ${h}h ${m}m$debtPart."
                )
            } else {
                add(
                    if (isUk) "Немає синхронізованих даних сну за період — підключи Health Connect."
                    else "No synced sleep sessions in this period — sync Health Connect."
                )
            }
            sv.avgSleepHrNadirPct?.let { nadir ->
                val pct = (nadir * 100.0).roundToInt()
                val bpmUnit = if (isUk) "уд/хв" else "bpm"
                val minPart = sv.avgSleepHrMinNight?.let { " (${it.roundToInt()} $bpmUnit)" }.orEmpty()
                add(
                    if (isUk) "Мінімум нічного ЧСС: $pct% ночі$minPart."
                    else "Overnight HR nadir: $pct% of night$minPart."
                )
            }
            val vitalsParts = buildList {
                val bpmUnit = if (isUk) "уд/хв" else "bpm"
                sv.avgRhr?.let { r ->
                    val d = sv.rhrDeltaVsBaseline?.let { String.format(Locale.US, " (%+.1f)", it) }.orEmpty()
                    add("RHR $r $bpmUnit$d")
                }
                sv.avgRespRate?.let { rr ->
                    add(String.format(Locale.US, if (isUk) "Дихання %.1f/хв" else "RR %.1f/min", rr))
                }
                sv.spo2MinNight?.let { sp ->
                    add(String.format(Locale.US, if (isUk) "SpO₂ мін. %.1f%%" else "SpO₂ min %.1f%%", sp))
                }
            }
            if (vitalsParts.isNotEmpty()) {
                add(vitalsParts.joinToString(" • "))
            }
            val nut = snapshot.nutrition
            if (nut.lateMealNightsCount > 0 && lateNadir) {
                val nWord = pluralUk(nut.lateMealNightsCount, "ніч", "ночі", "ночей")
                val timePart = nut.avgLastMealTimeLocal?.let { " (сер. $it)" }.orEmpty()
                add(
                    if (isUk) "Пізні вечері (${nut.lateMealNightsCount} $nWord$timePart) збігаються з пізнім спадом нічного ЧСС."
                    else "Late meals (${nut.lateMealNightsCount} night(s)$timePart) coincide with late overnight HR nadir."
                )
            }
            snapshot.bodyComp.latestWeightKg?.let { w ->
                val kgUnit = if (isUk) "кг" else "kg"
                val d30Label = if (isUk) "30д" else "30d"
                val lbmPart = snapshot.bodyComp.latestLbmKg?.let {
                    String.format(Locale.US, " • LBM %.1f %s", it, kgUnit)
                }.orEmpty()
                val dPart = snapshot.bodyComp.weightDelta30dKg?.let {
                    String.format(Locale.US, " (%s %+.1f %s)", d30Label, it, kgUnit)
                }.orEmpty()
                add(
                    if (isUk) "Вага: ${String.format(Locale.US, "%.1f", w)} кг$lbmPart$dPart."
                    else "Weight: ${String.format(Locale.US, "%.1f", w)} kg$lbmPart$dPart."
                )
            }
        }.take(4)

        // 3. STACK_ADHERENCE pillar (Nutrition, Total Protein, Creatine, Vitamins, Caffeine)
        val stackAdh = snapshot.stack.overallAdherencePercent
        val nonProteinStackItems = snapshot.stack.items.filter {
            it.tag != IngredientTag.PROTEIN && it.category != SupplementCategory.PROTEIN
        }
        val lowAdhItems = nonProteinStackItems.filter { it.scheduledDays > 0 && it.adherencePercent < 70 }
        val nut = snapshot.nutrition
        val lowTotalProtein = nut.loggedDaysCount > 0 && (
            (nut.proteinGPerKgLbm != null && nut.proteinGPerKgLbm < 1.8 && (nut.proteinAdherencePercent ?: 100) < 90) ||
                (nut.proteinGPerKgLbm == null && nut.proteinGPerKgBodyWeight != null && nut.proteinGPerKgBodyWeight < 1.5) ||
                (nut.proteinAdherencePercent != null && nut.proteinAdherencePercent < 80)
            )
        val tdeeNeedsAttention = nut.adaptiveEnergy?.status in setOf(
            AdaptiveEnergyStatus.RAPID_LOSS_LBM_RISK,
            AdaptiveEnergyStatus.PLATEAU
        )
        val stackStatus = when {
            snapshot.stack.lateCaffeineNightsCount >= 3 || (stackAdh != null && stackAdh < 60) || tdeeNeedsAttention -> ReportSectionStatus.ATTENTION
            lowAdhItems.isNotEmpty() || snapshot.stack.lateCaffeineNightsCount > 0 || lowTotalProtein -> ReportSectionStatus.CAUTION
            else -> ReportSectionStatus.GOOD
        }
        val stackBullets = buildList {
            if (nut.loggedDaysCount > 0 && nut.avgDailyKcal != null && nut.avgDailyTotalProteinG != null) {
                val gPerKgPartUk = nut.proteinGPerKgLbm?.let {
                    String.format(Locale.US, " (%.1f г/кг LBM)", it)
                } ?: nut.proteinGPerKgBodyWeight?.let {
                    String.format(Locale.US, " (%.1f г/кг)", it)
                }.orEmpty()
                val gPerKgPartEn = nut.proteinGPerKgLbm?.let {
                    String.format(Locale.US, " (%.1f g/kg LBM)", it)
                } ?: nut.proteinGPerKgBodyWeight?.let {
                    String.format(Locale.US, " (%.1f g/kg)", it)
                }.orEmpty()
                val tdeePartUk = nut.adaptiveEnergy?.estimatedTdeeKcal?.let { " • TDEE ~$it ккал" }.orEmpty()
                val tdeePartEn = nut.adaptiveEnergy?.estimatedTdeeKcal?.let { " • est. TDEE ~$it kcal" }.orEmpty()
                add(
                    if (isUk) "Харчування (${nut.loggedDaysCount} дн.): ${nut.avgDailyKcal.roundToInt()}/${nut.targetKcal} ккал • Білок разом: ${nut.avgDailyTotalProteinG.roundToInt()} г$gPerKgPartUk$tdeePartUk."
                    else "Nutrition (${nut.loggedDaysCount}d): ${nut.avgDailyKcal.roundToInt()}/${nut.targetKcal} kcal • Total protein: ${nut.avgDailyTotalProteinG.roundToInt()} g$gPerKgPartEn$tdeePartEn."
                )
            }
            if (nonProteinStackItems.isEmpty()) {
                add(
                    if (isUk) "Активний стек добавок не налаштовано (креатин, базові вітаміни та мінерали)."
                    else "No active supplements configured (creatine, core vitamins & minerals)."
                )
            } else {
                val stapleSummary = listOf(
                    IngredientTag.CREATINE to (if (isUk) "Креатин" else "Creatine"),
                    IngredientTag.VITAMIN_D3 to "D3",
                    IngredientTag.OMEGA_3 to (if (isUk) "Омега-3" else "Omega-3"),
                    IngredientTag.MAGNESIUM to (if (isUk) "Магній" else "Magnesium"),
                    IngredientTag.ZINC to (if (isUk) "Цинк" else "Zinc")
                ).mapNotNull { (tag, label) ->
                    snapshot.stack.stapleByTag[tag]?.let { st ->
                        val doseStr = formatDoseValue(st.avgDailyDoseNormalized, st.normalizedUnit)
                        val unitStr = localizedDosePerDayUnit(st.normalizedUnit, isUk)
                        "$label ${st.adherencePercent}% ($doseStr $unitStr)"
                    }
                }
                if (stapleSummary.isNotEmpty()) {
                    add(stapleSummary.joinToString(" • "))
                } else {
                    add(
                        if (isUk) "Загальна дисципліна стеку: ${stackAdh ?: 0}% (${nonProteinStackItems.size} позицій)."
                        else "Overall stack adherence: ${stackAdh ?: 0}% (${nonProteinStackItems.size} items)."
                    )
                }
            }
            if (lowAdhItems.isNotEmpty()) {
                val names = lowAdhItems.take(2).joinToString(", ") {
                    "${if (isUk) it.nameUk else it.nameEn} (${it.adherencePercent}%)"
                }
                add(
                    if (isUk) "Пропуски прийому: $names — спочатку стабілізуй регулярність."
                    else "Consistency gaps: $names — stabilize daily adherence first."
                )
            }
            if (snapshot.stack.lateCaffeineNightsCount > 0) {
                val eveWord = pluralUk(snapshot.stack.lateCaffeineNightsCount, "вечір", "вечори", "вечорів")
                add(
                    if (isUk) "Пізній кофеїн (>50 мг на ніч): ${snapshot.stack.lateCaffeineNightsCount} $eveWord — перенеси прийом раніше."
                    else "Late caffeine (>50 mg at bedtime): ${snapshot.stack.lateCaffeineNightsCount} night(s) — move intake earlier."
                )
            }
            val lowStock = nonProteinStackItems.filter { it.isLowStock }
            if (lowStock.isNotEmpty()) {
                val names = lowStock.take(2).joinToString(", ") { if (isUk) it.nameUk else it.nameEn }
                add(
                    if (isUk) "Закінчується запас: $names."
                    else "Running low on stock: $names."
                )
            }
        }.take(4)

        // 4. LABS_OPTIMIZATION pillar (Blood Labs + Safety-Verified Stack Gaps)
        val outOfOpt = snapshot.labsMedical.markers.filter { it.status != HolisticLabStatus.OPTIMAL }
        val labsStatus = when {
            outOfOpt.size >= 3 || gapItems.any { it.type == StackOptimizationType.SAFETY_CAUTION } -> ReportSectionStatus.ATTENTION
            outOfOpt.isNotEmpty() || snapshot.labsMedical.isStale12m || gapItems.isNotEmpty() -> ReportSectionStatus.CAUTION
            else -> ReportSectionStatus.GOOD
        }
        val labsBullets = buildList {
            if (snapshot.labsMedical.markers.isEmpty()) {
                add(
                    if (isUk) "Аналізи крові ще не додані — завантаж чекап (Вітамін D, Феритин, B12, Ліпіди) для персоналізації."
                    else "No blood labs logged yet — add a checkup (Vitamin D, Ferritin, B12, Lipids) to personalize optimization."
                )
            } else {
                val dateStr = snapshot.labsMedical.latestReportDate?.toString().orEmpty()
                if (outOfOpt.isEmpty()) {
                    add(
                        if (isUk) "Усі ${snapshot.labsMedical.markers.size} маркерів крові ($dateStr) у межах оптимуму."
                        else "All ${snapshot.labsMedical.markers.size} blood markers ($dateStr) are within athlete optimum."
                    )
                } else {
                    val topMarkers = outOfOpt.take(3).joinToString(", ") { m ->
                        val mName = if (isUk) m.nameUk else m.nameEn
                        val dir = if (m.status == HolisticLabStatus.BELOW_OPT) "↓" else "↑"
                        "$mName $dir (${String.format(Locale.US, "%.1f", m.value)} ${m.canonicalUnit})"
                    }
                    add(
                        if (isUk) "Поза оптимумом (${outOfOpt.size}): $topMarkers."
                        else "Out of optimum (${outOfOpt.size}): $topMarkers."
                    )
                }
                if (snapshot.labsMedical.isStale6m) {
                    add(
                        if (isUk) "Останній аналіз був ${snapshot.labsMedical.reportAgeMonths} міс. тому — час запланувати контрольний чекап."
                        else "Latest lab panel is ${snapshot.labsMedical.reportAgeMonths} months old — consider a follow-up checkup."
                    )
                }
            }
            gapItems.take(2).forEach { gap ->
                add(if (isUk) "${gap.titleUk}: ${gap.reasonUk}" else "${gap.titleEn}: ${gap.reasonEn}")
            }
        }.take(4)

        val sections = listOf(
            StructuredReportSection(
                pillar = ReportPillar.TRAINING,
                status = trainingStatus,
                headline = if (isUk) "Тренування та Прогресія" else "Training & Progression",
                bullets = trainingBullets
            ),
            StructuredReportSection(
                pillar = ReportPillar.SLEEP_RECOVERY,
                status = sleepStatus,
                headline = if (isUk) "Сон, Нічний ЧСС та Відновлення" else "Sleep, HR Nadir & Recovery",
                bullets = sleepBullets
            ),
            StructuredReportSection(
                pillar = ReportPillar.STACK_ADHERENCE,
                status = stackStatus,
                headline = if (isUk) "Харчування, Стек та Кофеїн" else "Nutrition, Supplements & Caffeine",
                bullets = stackBullets
            ),
            StructuredReportSection(
                pillar = ReportPillar.LABS_OPTIMIZATION,
                status = labsStatus,
                headline = if (isUk) "Аналізи Крові та Безпечні Корекції" else "Blood Labs & Safe Stack Adjustments",
                bullets = labsBullets
            )
        )

        val actionPlan = buildList {
            gapItems.take(3).forEach { gap ->
                val route = when (gap.actionType) {
                    StackOptimizationActionType.ADD_TO_STACK,
                    StackOptimizationActionType.ADJUST_DOSE,
                    StackOptimizationActionType.OPEN_STACK -> "STACK"
                    StackOptimizationActionType.OPEN_LABS -> "LABS"
                    StackOptimizationActionType.OPEN_FOOD -> "FOOD"
                }
                add(
                    StructuredReportActionItem(
                        title = if (isUk) gap.titleUk else gap.titleEn,
                        detail = if (isUk) gap.reasonUk.take(120) else gap.reasonEn.take(120),
                        targetRoute = route
                    )
                )
            }
            if (overreached.isNotEmpty()) {
                val grp = localizedMuscleGroupName(overreached.first().group, isUk)
                add(
                    StructuredReportActionItem(
                        title = if (isUk) "Скороти обсяг ($grp) на 2–3 сети" else "Trim $grp volume by 2–3 sets",
                        detail = if (isUk) "Навантаження біля/вище MRV — бережи відновлення ЦНС." else "Volume near/above MRV — protect CNS recovery.",
                        targetRoute = "RECOVERY"
                    )
                )
            } else if (!isDeloadPhase && underTarget.isNotEmpty() && snapshot.training.workoutCount > 0) {
                val grp = localizedMuscleGroupName(underTarget.first().group, isUk)
                add(
                    StructuredReportActionItem(
                        title = if (isUk) "Додай 2–3 робочих сети ($grp)" else "Add 2–3 direct sets for $grp",
                        detail = if (isUk) "Поточний обсяг нижче мінімального порогу росту." else "Current sets are below minimum effective target.",
                        targetRoute = "GYM_GOALS"
                    )
                )
            }
            if (lowTotalProtein && gapItems.none { it.id.startsWith("gap_nutrition_protein") }) {
                add(
                    StructuredReportActionItem(
                        title = if (isUk) "Добери загальний білок до цілі (${nut.targetProteinG} г)" else "Raise total protein toward ${nut.targetProteinG} g",
                        detail = if (isUk) "Середній загальний білок (їжа + стек) нижче норми для відновлення м'язів." else "Average total protein (food + stack) is below muscle-recovery target.",
                        targetRoute = "FOOD"
                    )
                )
            } else if (nut.lateMealNightsCount >= 2 && lateNadir) {
                add(
                    StructuredReportActionItem(
                        title = if (isUk) "Перенеси вечерю за ≥2.5 год до сну" else "Move dinner >=2.5h before bedtime",
                        detail = if (isUk) "Пізні прийоми їжі затримують нічний спад ЧСС." else "Late meals are delaying your overnight HR nadir.",
                        targetRoute = "FOOD"
                    )
                )
            } else if (tdeeNeedsAttention) {
                add(
                    StructuredReportActionItem(
                        title = if (isUk) "Онови калорійність за адаптивним TDEE" else "Review adaptive TDEE calorie target",
                        detail = if (isUk) "Тренд ваги відхиляється від цілі — скоригуй норму у вкладці «Їжа»." else "Weight trend diverges from target — adjust daily kcal in Food tab.",
                        targetRoute = "FOOD"
                    )
                )
            }
            if (heavyDebt || lateNadir) {
                add(
                    StructuredReportActionItem(
                        title = if (isUk) "Вирівняй сон і відсікання кофеїну" else "Prioritize sleep debt & caffeine cutoff",
                        detail = if (isUk) "Ранній відбій і 0 кофеїну ввечері прискорюють нічний спад ЧСС." else "Earlier bedtime and no evening caffeine restore early HR nadir.",
                        targetRoute = "SLEEP"
                    )
                )
            }
            if (isEmpty()) {
                add(
                    StructuredReportActionItem(
                        title = if (isUk) "Тримай планову прогресію та сон ≥7.5 год" else "Maintain progression and >=7.5h sleep",
                        detail = if (isUk) "Усі 4 опори стабільні — додавай +1 повторення у базових вправах." else "All 4 pillars look stable — push +1 rep on key compounds.",
                        targetRoute = "GYM_GOALS"
                    )
                )
            }
        }.take(5)

        val attentionCount = sections.count { it.status == ReportSectionStatus.ATTENTION }
        val cautionCount = sections.count { it.status == ReportSectionStatus.CAUTION }
        val overallScoreLabel = when {
            attentionCount >= 2 -> if (isUk) "Потребує уваги • Перевір відновлення та аналізи" else "Needs Attention • Review Recovery & Labs"
            attentionCount == 1 -> if (isUk) "Робочий період • Є 1 зона уваги" else "Solid Period • 1 Area Needs Attention"
            cautionCount >= 2 -> if (isUk) "Стабільно • Є точки оптимізації" else "Steady • Optimization Opportunities"
            else -> if (isUk) "Сильний збалансований період" else "Strong Balanced Period"
        }

        val executiveVerdict = if (isUk) {
            val wCount = snapshot.training.workoutCount
            val wWord = pluralUk(wCount, "тренування", "тренування", "тренувань")
            val mCount = outOfOpt.size
            val mWord = pluralUk(mCount, "маркер", "маркери", "маркерів")
            "Виконано $wCount $wWord ($tonsStr т), готовність ${sv.readinessScore?.let { "$it%" } ?: "—"}, дисципліна стеку ${stackAdh?.let { "$it%" } ?: "—"}. " +
                if (outOfOpt.isNotEmpty()) "Зверни увагу на $mCount $mWord крові поза оптимумом та план дій нижче."
                else "Ключові біометричні та тренувальні показники під контролем."
        } else {
            val wCount = snapshot.training.workoutCount
            val wWord = if (wCount == 1) "workout" else "workouts"
            val mCount = outOfOpt.size
            val mWord = if (mCount == 1) "marker" else "markers"
            "Logged $wCount $wWord ($tonsStr t), readiness ${sv.readinessScore?.let { "$it%" } ?: "—"}, stack adherence ${stackAdh?.let { "$it%" } ?: "—"}. " +
                if (outOfOpt.isNotEmpty()) "Focus on $mCount out-of-optimum blood $mWord and the action plan below."
                else "Core training, recovery, and stack metrics are on track."
        }

        return StructuredPeriodicReport(
            schemaVersion = 2,
            periodLabel = periodLabel,
            overallScoreLabel = overallScoreLabel,
            executiveVerdict = executiveVerdict,
            sections = sections,
            actionPlan = actionPlan,
            disclaimer = clinicalDisclaimer(isUk),
            usedAi = false,
            modelUsed = null
        )
    }

    fun clinicalDisclaimer(isUk: Boolean): String = if (isUk) {
        "Інформаційна спортивна аналітика на базі твоїх даних — не є медичним діагнозом чи призначенням лікаря."
    } else {
        "Informational wellness & sports analytics from your logged data — not medical advice or a clinical diagnosis."
    }

    private fun parseLegacyActionItems(actionItemsJson: String?): List<String> {
        if (actionItemsJson.isNullOrBlank()) return emptyList()
        runCatching { json.decodeFromString<List<String>>(actionItemsJson) }.getOrNull()?.let { return it }
        return runCatching {
            json.decodeFromString<List<StructuredReportActionItem>>(actionItemsJson)
                .map { if (it.detail.isBlank()) it.title else "${it.title} — ${it.detail}" }
        }.getOrDefault(emptyList())
    }

    private fun formatPeriodLabel(
        startDate: LocalDate?,
        endDate: LocalDate?,
        periodType: ReportPeriodType,
        isUk: Boolean
    ): String {
        if (startDate != null && endDate != null) {
            val fmt = DateTimeFormatter.ofPattern("MMM d", if (isUk) Locale.forLanguageTag("uk-UA") else Locale.US)
            return "${fmt.format(startDate)} – ${fmt.format(endDate)}"
        }
        return when {
            isUk && periodType == ReportPeriodType.WEEKLY -> "Тижневий звіт"
            isUk -> "Місячний звіт"
            periodType == ReportPeriodType.WEEKLY -> "Weekly Report"
            else -> "Monthly Report"
        }
    }

    private fun defaultCardTitle(cat: WorkoutRecapCardCategory, isUk: Boolean): String = when (cat) {
        WorkoutRecapCardCategory.PERFORMANCE -> if (isUk) "Результати та Прогресія" else "Top Wins & Progression"
        WorkoutRecapCardCategory.CARDIO_SAFETY -> if (isUk) "Серце, ЦНС та Відновлення" else "Heart, CNS & Recovery"
        WorkoutRecapCardCategory.NEXT_SESSION -> if (isUk) "План на Наступну Сесію" else "Next Time Plan"
    }

    private fun defaultPillarTitle(pillar: ReportPillar, isUk: Boolean): String = when (pillar) {
        ReportPillar.TRAINING -> if (isUk) "Тренування" else "Training"
        ReportPillar.SLEEP_RECOVERY -> if (isUk) "Сон та Відновлення" else "Sleep & Recovery"
        ReportPillar.STACK_ADHERENCE -> if (isUk) "Харчування, Стек та Кофеїн" else "Nutrition, Supplements & Caffeine"
        ReportPillar.LABS_OPTIMIZATION -> if (isUk) "Аналізи та Корекції" else "Blood Labs & Safe Adjustments"
    }

    private fun clampWords(text: String, maxWords: Int): String {
        val words = text.trim().split(Regex("\\s+")).filter { it.isNotBlank() }
        return if (words.size <= maxWords) words.joinToString(" ")
        else words.take(maxWords).joinToString(" ") + "…"
    }

    private fun parseReportPillar(raw: String): ReportPillar? {
        val norm = raw.trim().uppercase(Locale.US).replace("-", "_").replace(" ", "_")
        return runCatching { ReportPillar.valueOf(norm) }.getOrNull() ?: when {
            norm.startsWith("TRAIN") || norm == "GYM" -> ReportPillar.TRAINING
            norm.startsWith("SLEEP") || norm.startsWith("RECOV") -> ReportPillar.SLEEP_RECOVERY
            norm.startsWith("STACK") || norm.startsWith("SUPP") -> ReportPillar.STACK_ADHERENCE
            norm.startsWith("LAB") || norm.startsWith("BLOOD") -> ReportPillar.LABS_OPTIMIZATION
            else -> null
        }
    }

    private fun parseReportSectionStatus(raw: String): ReportSectionStatus {
        val norm = raw.trim().uppercase(Locale.US)
        return runCatching { ReportSectionStatus.valueOf(norm) }.getOrNull() ?: when (norm) {
            "OK", "OPTIMAL", "STRONG", "ON_TRACK" -> ReportSectionStatus.GOOD
            "WARN", "WARNING", "MODERATE" -> ReportSectionStatus.CAUTION
            "ALERT", "CRITICAL", "HIGH", "LOW" -> ReportSectionStatus.ATTENTION
            else -> ReportSectionStatus.GOOD
        }
    }

    internal fun localizedMuscleGroupName(group: RecoveryMuscleGroup, isUk: Boolean): String = when (group) {
        RecoveryMuscleGroup.CHEST -> if (isUk) "Груди" else "Chest"
        RecoveryMuscleGroup.BACK -> if (isUk) "Спина" else "Back"
        RecoveryMuscleGroup.SHOULDERS -> if (isUk) "Плечі" else "Shoulders"
        RecoveryMuscleGroup.THIGHS -> if (isUk) "Стегна" else "Thighs"
        RecoveryMuscleGroup.GLUTES -> if (isUk) "Сідниці" else "Glutes"
        RecoveryMuscleGroup.BICEPS -> if (isUk) "Біцепс" else "Biceps"
        RecoveryMuscleGroup.TRICEPS -> if (isUk) "Трицепс" else "Triceps"
        RecoveryMuscleGroup.ABS -> if (isUk) "Прес" else "Abs"
        RecoveryMuscleGroup.CALVES -> if (isUk) "Литки" else "Calves"
        RecoveryMuscleGroup.FOREARMS -> if (isUk) "Передпліччя" else "Forearms"
    }

    private fun localizedDosePerDayUnit(unit: NormalizedDoseUnit, isUk: Boolean): String = when (unit) {
        NormalizedDoseUnit.G -> if (isUk) "г/д" else "g/d"
        NormalizedDoseUnit.MG -> if (isUk) "мг/д" else "mg/d"
        NormalizedDoseUnit.MCG -> if (isUk) "мкг/д" else "mcg/d"
        NormalizedDoseUnit.IU -> if (isUk) "МО/д" else "IU/d"
        NormalizedDoseUnit.ML -> if (isUk) "мл/д" else "ml/d"
        NormalizedDoseUnit.COUNT -> if (isUk) "порц./д" else "serv/d"
    }

    private fun formatDoseValue(value: Double, unit: NormalizedDoseUnit): String {
        val rounded1 = (value * 10.0).roundToInt() / 10.0
        return if (unit == NormalizedDoseUnit.IU || rounded1 % 1.0 == 0.0) {
            rounded1.roundToInt().toString()
        } else {
            String.format(Locale.US, "%.1f", rounded1)
        }
    }

    private fun formatKgOneDecimal(kg: Double): String {
        val rounded = (kg * 10.0).roundToInt() / 10.0
        return if (rounded % 1.0 == 0.0) {
            rounded.roundToInt().toString()
        } else {
            String.format(Locale.US, "%.1f", rounded)
        }
    }

    internal fun pluralUk(count: Int, one: String, few: String, many: String): String {
        val absN = kotlin.math.abs(count)
        val mod100 = absN % 100
        val mod10 = absN % 10
        return when {
            mod100 in 11..14 -> many
            mod10 == 1 -> one
            mod10 in 2..4 -> few
            else -> many
        }
    }
}
