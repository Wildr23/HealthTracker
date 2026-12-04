package com.gymtracker.app.domain

import com.gymtracker.app.data.db.BodyPainLogEntity
import com.gymtracker.app.data.db.DailyVitalsEntity
import com.gymtracker.app.data.db.HealthEventEntity
import com.gymtracker.app.data.db.LabMarkerEntity
import com.gymtracker.app.data.db.LabReportWithMarkers
import com.gymtracker.app.data.db.MedicalPrescriptionEntity
import com.gymtracker.app.data.db.SupplementWithSchedules
import java.time.Instant
import java.util.Locale
import kotlin.math.roundToInt

enum class StackRecommendationCategory {
    ADD_CONSIDER,
    ADJUST_TIMING_DOSE,
    FIX_ADHERENCE_FOOD_FIRST
}

data class StackRecommendationCard(
    val id: String,
    val category: StackRecommendationCategory,
    val priority: AdvicePriority,
    val targetTag: IngredientTag?,
    val titleUk: String,
    val titleEn: String,
    val summaryUk: String,
    val summaryEn: String,
    val evidenceUk: String,
    val evidenceEn: String,
    val canApplyCreatineSplit: Boolean = false
)

data class StackRecommendationInput(
    val weightKg: Double,
    val bodyFatPercent: Double? = null,
    val leanBodyMassKg: Double? = null,
    val stack: List<SupplementWithSchedules> = emptyList(),
    val vitals: List<DailyVitalsEntity> = emptyList(),
    val readiness: DailyReadinessSnapshot? = null,
    val latestLabs: List<LabReportWithMarkers> = emptyList(),
    val healthEvents: List<HealthEventEntity> = emptyList(),
    val activePainLogs: List<BodyPainLogEntity> = emptyList(),
    val lastWorkoutAt: Instant? = null,
    val emrPrescriptions: List<MedicalPrescriptionEntity> = emptyList(),
    val adherence14dPercent: Int = 100,
    val hasScheduledStackItems: Boolean = false,
    val caffeineAnalysis: CaffeineAnalysis? = null,
    val dailyFoodProteinG: Double? = null,
    val dailyTotalProteinG: Double? = null,
    val targetProteinG: Int = 180,
    val dailyFiberG: Double? = null,
    val targetFiberG: Int = 30,
    val hasNutritionData: Boolean = false,
    val now: Instant = Instant.now()
)

/**
 * Focused, offline-first Stack recommendation engine reusing `PersonalizedDosingEngine`
 * and combining it with latest lab markers (Vitamin D, ALT, Creatinine, Lipids, Ferritin),
 * sleep/recovery trends, supplement adherence, and actual food protein/fiber intake
 * from `NutritionRepository`.
 *
 * Strictly informational wellness tone — no medical prescriptions.
 */
object StackRecommendationEngine {

    fun evaluate(input: StackRecommendationInput): List<StackRecommendationCard> {
        val cards = mutableListOf<StackRecommendationCard>()
        val existingTags = input.stack.map { SupplementInteractionEngine.classify(it.item) }.toSet()

        val foodProteinMeetsTarget = input.hasNutritionData &&
            input.dailyFoodProteinG != null &&
            input.targetProteinG > 0 &&
            input.dailyFoodProteinG >= input.targetProteinG * 0.90

        val lowAdherence = input.hasScheduledStackItems && input.adherence14dPercent < 70

        // 1. Adherence-First Guard: suggest consistency before adding new supplements
        if (lowAdherence) {
            cards += StackRecommendationCard(
                id = "stack_fix_adherence",
                category = StackRecommendationCategory.FIX_ADHERENCE_FOOD_FIRST,
                priority = AdvicePriority.HIGH,
                targetTag = null,
                titleUk = "Спочатку стабільність стеку (${input.adherence14dPercent}%)",
                titleEn = "Stabilize stack consistency first (${input.adherence14dPercent}%)",
                summaryUk = "Регулярність прийому за 14 днів нижче 70%. Перш ніж додавати нові добавки, закріпи базовий графік того, що вже є у стеку.",
                summaryEn = "14-day adherence is below 70%. Build consistent daily timing with your current stack before adding new items.",
                evidenceUk = "Дисципліна за 14 дн.: ${input.adherence14dPercent}% (ціль ≥70%).",
                evidenceEn = "14-day adherence: ${input.adherence14dPercent}% (target >=70%)."
            )
        }

        // 2. Reuse PersonalizedDosingEngine (body scaling, Vitamin D, Testosterone, Creatinine, AST/ALT, Electrolytes, Readiness, Health Events, Joint Pain)
        val baseAdvices = PersonalizedDosingEngine.evaluate(
            weightKg = input.weightKg,
            bodyFatPercent = input.bodyFatPercent,
            leanBodyMassKg = input.leanBodyMassKg,
            stack = input.stack,
            vitals = input.vitals,
            readiness = input.readiness,
            latestLabs = input.latestLabs,
            healthEvents = input.healthEvents,
            activePainLogs = input.activePainLogs,
            lastWorkoutAt = input.lastWorkoutAt,
            now = input.now,
            emrPrescriptions = input.emrPrescriptions
        )

        for (advice in baseAdvices) {
            // Food-first guard: do NOT recommend adding protein powder if whole-food protein already hits target
            if (advice.id == "dose_protein_lbm" && foodProteinMeetsTarget) {
                continue
            }

            val category = mapAdviceCategory(advice, existingTags)
            cards += StackRecommendationCard(
                id = advice.id,
                category = category,
                priority = advice.priority,
                targetTag = advice.targetTag,
                titleUk = advice.titleUk,
                titleEn = advice.titleEn,
                summaryUk = advice.summaryUk,
                summaryEn = advice.summaryEn,
                evidenceUk = advice.reasonDataUk,
                evidenceEn = advice.reasonDataEn,
                canApplyCreatineSplit = advice.id == "dose_creatine_weight"
            )
        }

        // 3. Late caffeine timing adjustment (if projected bedtime caffeine is elevated)
        val caf = input.caffeineAnalysis
        if (caf != null && caf.totalTodayMg > 0 && caf.status == CaffeineSleepStatus.HIGH) {
            val bedMg = caf.projectedMgAtBedtime.roundToInt()
            cards += StackRecommendationCard(
                id = "timing_caffeine_cutoff",
                category = StackRecommendationCategory.ADJUST_TIMING_DOSE,
                priority = AdvicePriority.HIGH,
                targetTag = IngredientTag.CAFFEINE,
                titleUk = "Перенеси кофеїн раніше (~$bedMg мг до сну)",
                titleEn = "Move caffeine earlier (~$bedMg mg at bedtime)",
                summaryUk = "Прогнозований залишок кофеїну перед сном високий і може знижувати глибину сну. Спробуй змістити кофеїн на першу половину дня.",
                summaryEn = "Projected caffeine remaining at bedtime is elevated and may reduce sleep depth. Shift stimulant timing earlier in the day.",
                evidenceUk = "Сьогодні кофеїну: ${caf.totalTodayMg} мг • прогноз на сон: ~$bedMg мг.",
                evidenceEn = "Today's caffeine: ${caf.totalTodayMg} mg • projected at bedtime: ~$bedMg mg."
            )
        }

        // 4. Lab-driven checks not already emitted by PersonalizedDosingEngine (Ferritin & Lipids)
        val latestMarkers = buildLatestMarkerMap(input.latestLabs)
        val latestReportDate = input.latestLabs.maxOfOrNull { it.report.reportDate }

        val ferritin = latestMarkers["FERRITIN"]
        if (ferritin != null && ferritin.value < 50.0) {
            val valStr = String.format(Locale.US, "%.1f", ferritin.value)
            cards += StackRecommendationCard(
                id = "lab_ferritin_low",
                category = StackRecommendationCategory.ADD_CONSIDER,
                priority = if (ferritin.value < 30.0) AdvicePriority.HIGH else AdvicePriority.MEDIUM,
                targetTag = IngredientTag.IRON,
                titleUk = "Низький Феритин ($valStr ${ferritin.unit}) — перевір із лікарем",
                titleEn = "Low Ferritin ($valStr ${ferritin.unit}) — review with clinician",
                summaryUk = "Знижений запас заліза може впливати на витривалість і відновлення. Обговори з лікарем доцільність корекції залізом та харчові джерела.",
                summaryEn = "Lower iron stores can affect stamina and recovery. Discuss iron-rich foods and whether supplementation is appropriate with a clinician.",
                evidenceUk = "Аналіз${latestReportDate?.let { " ($it)" } ?: ""}: Феритин $valStr ${ferritin.unit} (оптимум для активних 50–150).",
                evidenceEn = "Lab${latestReportDate?.let { " ($it)" } ?: ""}: Ferritin $valStr ${ferritin.unit} (active reference ~50–150)."
            )
        }

        val trig = latestMarkers["TRIGLYCERIDES"]
        val hdl = latestMarkers["HDL"]
        val ldl = latestMarkers["LDL"]
        val lipidSignal = (trig != null && trig.value > 1.7) ||
            (hdl != null && hdl.value < 1.0) ||
            (ldl != null && ldl.value > 3.4)
        if (lipidSignal && IngredientTag.OMEGA_3 !in existingTags) {
            val lipidParts = buildList {
                trig?.takeIf { it.value > 1.7 }?.let { add("TG ${String.format(Locale.US, "%.2f", it.value)}") }
                hdl?.takeIf { it.value < 1.0 }?.let { add("HDL ${String.format(Locale.US, "%.2f", it.value)}") }
                ldl?.takeIf { it.value > 3.4 }?.let { add("LDL ${String.format(Locale.US, "%.2f", it.value)}") }
            }.joinToString(" • ")
            cards += StackRecommendationCard(
                id = "lab_lipids_omega3",
                category = StackRecommendationCategory.ADD_CONSIDER,
                priority = AdvicePriority.MEDIUM,
                targetTag = IngredientTag.OMEGA_3,
                titleUk = "Ліпідний профіль — розглянь Омега-3 (EPA/DHA)",
                titleEn = "Lipid profile — consider Omega-3 (EPA/DHA)",
                summaryUk = "Показники ліпідів поза оптимальним діапазоном. Жирна риба, розчинна клітковина та Омега-3 (EPA/DHA) підтримують ліпідний баланс.",
                summaryEn = "Lipid markers are outside optimal range. Fatty fish, soluble fiber, and Omega-3 (EPA/DHA) are commonly used to support lipid balance.",
                evidenceUk = "Ліпіди${latestReportDate?.let { " ($it)" } ?: ""}: $lipidParts.",
                evidenceEn = "Lipids${latestReportDate?.let { " ($it)" } ?: ""}: $lipidParts."
            )
        }

        // 5. Nutrition-aware Food-First checks (Fiber & Protein gap when not already covered)
        if (input.hasNutritionData && input.dailyFiberG != null && input.targetFiberG > 0) {
            if (input.dailyFiberG < input.targetFiberG * 0.65) {
                val curFib = input.dailyFiberG.roundToInt()
                cards += StackRecommendationCard(
                    id = "food_first_fiber",
                    category = StackRecommendationCategory.FIX_ADHERENCE_FOOD_FIRST,
                    priority = AdvicePriority.INFO,
                    targetTag = null,
                    titleUk = "Спочатку їжа: клітковина $curFib / ${input.targetFiberG} г",
                    titleEn = "Food first: fiber at $curFib / ${input.targetFiberG} g",
                    summaryUk = "Клітковина суттєво нижче цілі. Додай овочі, ягоди, бобові або вівсянку — і лише за потреби розглядай псиліум.",
                    summaryEn = "Daily fiber is well below target. Prioritize vegetables, berries, legumes, or oats before adding a fiber supplement like psyllium.",
                    evidenceUk = "З їжі сьогодні: $curFib г клітковини при цілі ${input.targetFiberG} г.",
                    evidenceEn = "Logged food fiber: $curFib g vs ${input.targetFiberG} g target."
                )
            }
        }

        if (input.hasNutritionData &&
            input.dailyTotalProteinG != null &&
            input.targetProteinG > 0 &&
            input.dailyTotalProteinG < input.targetProteinG * 0.70 &&
            cards.none { it.targetTag == IngredientTag.PROTEIN }
        ) {
            val curP = input.dailyTotalProteinG.roundToInt()
            val gapP = (input.targetProteinG - curP).coerceAtLeast(0)
            cards += StackRecommendationCard(
                id = "food_first_protein_gap",
                category = if (IngredientTag.PROTEIN in existingTags) {
                    StackRecommendationCategory.FIX_ADHERENCE_FOOD_FIRST
                } else {
                    StackRecommendationCategory.ADD_CONSIDER
                },
                priority = AdvicePriority.INFO,
                targetTag = IngredientTag.PROTEIN,
                titleUk = "Недобір білка: $curP / ${input.targetProteinG} г (−$gapP г)",
                titleEn = "Protein gap: $curP / ${input.targetProteinG} g (−$gapP g)",
                summaryUk = "Спочатку додай білковий прийом їжі (філе, риба, кисломолочний сир). Якщо не встигаєш добирати їжею, порція протеїну допоможе закрити залишок.",
                summaryEn = "Aim to close the gap with whole protein foods first (poultry, fish, cottage cheese); a protein shake can serve as a convenient backup.",
                evidenceUk = "Загальний білок (їжа + стек): $curP г при цілі ${input.targetProteinG} г.",
                evidenceEn = "Total protein (food + stack): $curP g vs ${input.targetProteinG} g target."
            )
        }

        return cards
            .distinctBy { it.id }
            .sortedWith(
                compareBy<StackRecommendationCard> { priorityRank(it.priority) }
                    .thenBy { categoryRank(it.category, lowAdherence) }
            )
            .take(6)
    }

    private fun mapAdviceCategory(
        advice: PersonalizedStackAdvice,
        existingTags: Set<IngredientTag>
    ): StackRecommendationCategory = when (advice.id) {
        "dose_creatine_weight" ->
            if (IngredientTag.CREATINE in existingTags) StackRecommendationCategory.ADJUST_TIMING_DOSE
            else StackRecommendationCategory.ADD_CONSIDER
        "dose_d3_weight" -> StackRecommendationCategory.ADJUST_TIMING_DOSE
        "vitals_recovery_sleep_guard" -> StackRecommendationCategory.ADJUST_TIMING_DOSE
        "lab_creatinine_cystatin_guard", "lab_ast_alt_workout_guard" -> StackRecommendationCategory.ADJUST_TIMING_DOSE
        "lab_low_testosterone_audit" -> StackRecommendationCategory.FIX_ADHERENCE_FOOD_FIRST
        "event_illness_protocol", "event_antibiotic_probiotic" -> StackRecommendationCategory.ADJUST_TIMING_DOSE
        else ->
            if (advice.targetTag != null && advice.targetTag in existingTags) {
                StackRecommendationCategory.ADJUST_TIMING_DOSE
            } else {
                StackRecommendationCategory.ADD_CONSIDER
            }
    }

    private fun priorityRank(priority: AdvicePriority): Int = when (priority) {
        AdvicePriority.HIGH -> 0
        AdvicePriority.MEDIUM -> 1
        AdvicePriority.INFO -> 2
    }

    private fun categoryRank(category: StackRecommendationCategory, lowAdherence: Boolean): Int =
        if (lowAdherence) {
            when (category) {
                StackRecommendationCategory.FIX_ADHERENCE_FOOD_FIRST -> 0
                StackRecommendationCategory.ADJUST_TIMING_DOSE -> 1
                StackRecommendationCategory.ADD_CONSIDER -> 2
            }
        } else {
            when (category) {
                StackRecommendationCategory.ADJUST_TIMING_DOSE -> 0
                StackRecommendationCategory.ADD_CONSIDER -> 1
                StackRecommendationCategory.FIX_ADHERENCE_FOOD_FIRST -> 2
            }
        }

    private fun buildLatestMarkerMap(reports: List<LabReportWithMarkers>): Map<String, LabMarkerEntity> {
        val sorted = reports.filter { it.report.deletedAt == null }.sortedByDescending { it.report.reportDate }
        val map = LinkedHashMap<String, LabMarkerEntity>()
        for (rep in sorted) {
            for (m in rep.markers) {
                if (m.deletedAt != null) continue
                val key = canonicalMarkerCode(m.markerCode)
                if (!map.containsKey(key)) map[key] = m
            }
        }
        return map
    }

    private fun canonicalMarkerCode(raw: String): String {
        val up = raw.trim().uppercase(Locale.US)
        return when {
            up.contains("VITAMIN_D") || up.contains("25_OH") || up == "VIT_D" -> "VITAMIN_D"
            up.contains("FERRITIN") -> "FERRITIN"
            up.contains("TRIGLYC") || up == "TG" -> "TRIGLYCERIDES"
            up == "HDL" || up.contains("HDL_CHOL") -> "HDL"
            up == "LDL" || up.contains("LDL_CHOL") -> "LDL"
            up.contains("CREATININE") -> "CREATININE"
            up == "ALT" || up == "ALAT" -> "ALT"
            up == "AST" || up == "ASAT" -> "AST"
            else -> up
        }
    }
}
