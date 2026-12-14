package com.gymtracker.app.domain.holistic

import com.gymtracker.app.data.db.AllergyRecordEntity
import com.gymtracker.app.data.db.BodyZone
import com.gymtracker.app.data.db.SupplementCategory
import com.gymtracker.app.data.db.SupplementItemEntity
import com.gymtracker.app.data.db.SupplementScheduleEntity
import com.gymtracker.app.data.db.SupplementTrigger
import com.gymtracker.app.data.db.SupplementUnit
import com.gymtracker.app.data.db.SupplementWithSchedules
import com.gymtracker.app.domain.IngredientTag
import com.gymtracker.app.domain.InteractionKind
import com.gymtracker.app.domain.MarkerZone
import com.gymtracker.app.domain.MedicalSafetyEngine
import com.gymtracker.app.domain.MedicalSafetySeverity
import com.gymtracker.app.domain.SupplementInteractionEngine
import java.time.Instant
import java.time.LocalTime
import java.util.Locale
import kotlin.math.roundToInt

enum class StackOptimizationType {
    ADHERENCE_GAP,
    DOSE_ADJUST,
    NEW_CANDIDATE,
    SAFETY_CAUTION
}

enum class StackOptimizationActionType {
    ADD_TO_STACK,
    ADJUST_DOSE,
    OPEN_LABS,
    OPEN_STACK,
    OPEN_FOOD
}

enum class StackSafetyBadge {
    SAFETY_VERIFIED,
    SEPARATE_TIMING,
    DOCTOR_REVIEW_REQUIRED
}

data class StackOptimizationItem(
    val id: String,
    val type: StackOptimizationType,
    val targetTag: IngredientTag?,
    val titleEn: String,
    val titleUk: String,
    val reasonEn: String,
    val reasonUk: String,
    val evidenceChipsEn: List<String>,
    val evidenceChipsUk: List<String>,
    val safetyBadge: StackSafetyBadge,
    val safetyNoteEn: String? = null,
    val safetyNoteUk: String? = null,
    val actionType: StackOptimizationActionType,
    val suggestedDose: Double? = null,
    val suggestedUnit: SupplementUnit? = null,
    val priorityScore: Int = 50
)

/**
 * Pure Kotlin, 100% offline deterministic cross-module engine connecting:
 *  - Actual supplement adherence & unit-normalized daily doses (`supplement_logs`)
 *  - Blood lab markers normalized via `LabReferenceCatalog`
 *  - Sleep architecture, overnight HR nadir, sleep debt & late-caffeine incidents
 *  - Xiaomi Scale LBM/weight & training load/strength trends
 *  - Mandatory Safety Gate (`SupplementInteractionEngine` + `MedicalSafetyEngine` + allergies)
 */
object SupplementLabGapEngine {

    private val jointZones = setOf(
        BodyZone.LEFT_KNEE, BodyZone.RIGHT_KNEE,
        BodyZone.LEFT_SHOULDER, BodyZone.RIGHT_SHOULDER,
        BodyZone.LEFT_ELBOW, BodyZone.RIGHT_ELBOW,
        BodyZone.LEFT_WRIST, BodyZone.RIGHT_WRIST,
        BodyZone.LEFT_HIP, BodyZone.RIGHT_HIP
    )

    private data class CandidateDraft(
        val id: String,
        val type: StackOptimizationType,
        val targetTag: IngredientTag?,
        val candidateNameEn: String,
        val candidateNameUk: String,
        val category: SupplementCategory,
        val titleEn: String,
        val titleUk: String,
        val reasonEn: String,
        val reasonUk: String,
        val evidenceChipsEn: List<String>,
        val evidenceChipsUk: List<String>,
        val defaultSafetyBadge: StackSafetyBadge,
        val actionType: StackOptimizationActionType,
        val suggestedDose: Double? = null,
        val suggestedUnit: SupplementUnit? = null,
        val priorityScore: Int = 50
    )

    fun evaluate(snapshot: HolisticHealthSnapshot): List<StackOptimizationItem> {
        val drafts = mutableListOf<CandidateDraft>()
        val weightKg = (snapshot.bodyComp.latestWeightKg ?: 80.0).coerceIn(40.0, 220.0)
        val effectiveLbmKg = snapshot.bodyComp.latestLbmKg?.takeIf { it in 30.0..180.0 }
            ?: snapshot.bodyComp.latestFatPercent?.takeIf { it in 4.0..55.0 }?.let { weightKg * (1.0 - it / 100.0) }
            ?: (weightKg * 0.80)

        val markerByCode = snapshot.labsMedical.markers.associateBy { it.code }
        val stapleByTag = snapshot.stack.stapleByTag

        // =====================================================================
        // 1. VITAMIN D3 (+ K2 MK-7 / Magnesium cofactors)
        // =====================================================================
        val vitD = markerByCode["VITAMIN_D"]
        if (vitD != null && vitD.status == HolisticLabStatus.BELOW_OPT) {
            val d3Stack = stapleByTag[IngredientTag.VITAMIN_D3]
            val targetD3Iu = when {
                vitD.value < 30.0 && weightKg >= 90.0 -> 5000.0
                vitD.value < 30.0 || weightKg >= 90.0 -> 4000.0
                else -> 2000.0
            }
            val valStr = String.format(Locale.US, "%.1f", vitD.value)
            when {
                d3Stack != null && d3Stack.scheduledDays > 0 && d3Stack.adherencePercent < 70 -> {
                    drafts += CandidateDraft(
                        id = "gap_adherence_vit_d",
                        type = StackOptimizationType.ADHERENCE_GAP,
                        targetTag = IngredientTag.VITAMIN_D3,
                        candidateNameEn = "Vitamin D3",
                        candidateNameUk = "Вітамін D3",
                        category = SupplementCategory.VITAMIN,
                        titleEn = "Vitamin D3: fix consistency before raising dose",
                        titleUk = "Вітамін D3: налагодь регулярність перед підвищенням дози",
                        reasonEn = "25-OH Vitamin D is $valStr ${vitD.canonicalUnit} (below 50 optimum), while D3 was taken ${d3Stack.adherencePercent}% of scheduled days. Build daily consistency with a fat-containing meal first.",
                        reasonUk = "Вітамін D (25-OH) становить $valStr ${vitD.canonicalUnit} (нижче оптимуму 50), а прийом D3 був лише ${d3Stack.adherencePercent}% днів. Спочатку вийди на стабільний прийом із їжею.",
                        evidenceChipsEn = listOf("Vit D: $valStr ${vitD.canonicalUnit}", "Adherence: ${d3Stack.adherencePercent}%"),
                        evidenceChipsUk = listOf("Віт. D: $valStr ${vitD.canonicalUnit}", "Дисципліна: ${d3Stack.adherencePercent}%"),
                        defaultSafetyBadge = StackSafetyBadge.SAFETY_VERIFIED,
                        actionType = StackOptimizationActionType.OPEN_STACK,
                        priorityScore = 92
                    )
                }
                d3Stack == null -> {
                    val hasK2 = IngredientTag.VITAMIN_K2 in stapleByTag
                    val hasMg = IngredientTag.MAGNESIUM in stapleByTag
                    val cofactorNoteEn = buildList {
                        if (!hasK2) add("K2 MK-7 (100 mcg)")
                        if (!hasMg) add("Magnesium")
                    }.takeIf { it.isNotEmpty() }?.joinToString(" & ")?.let { " Pair with $it cofactors." }.orEmpty()
                    val cofactorNoteUk = buildList {
                        if (!hasK2) add("K2 MK-7 (100 мкг)")
                        if (!hasMg) add("Магнієм")
                    }.takeIf { it.isNotEmpty() }?.joinToString(" та ")?.let { " Додай кофактори: $it." }.orEmpty()

                    drafts += CandidateDraft(
                        id = "cand_vit_d3",
                        type = StackOptimizationType.NEW_CANDIDATE,
                        targetTag = IngredientTag.VITAMIN_D3,
                        candidateNameEn = "Vitamin D3",
                        candidateNameUk = "Вітамін D3",
                        category = SupplementCategory.VITAMIN,
                        titleEn = "Add Vitamin D3 (${targetD3Iu.roundToInt()} IU/day)",
                        titleUk = "Додати Вітамін D3 (${targetD3Iu.roundToInt()} МО/день)",
                        reasonEn = "25-OH Vitamin D is $valStr ${vitD.canonicalUnit} (athlete optimum 50–75). Morning dosing with dietary fat supports recovery and bone health.$cofactorNoteEn",
                        reasonUk = "Вітамін D (25-OH) — $valStr ${vitD.canonicalUnit} (спорт-оптимум 50–75). Ранковий прийом із жирами підтримує відновлення та кістки.$cofactorNoteUk",
                        evidenceChipsEn = listOf("Vit D: $valStr ${vitD.canonicalUnit}", "Weight: ${weightKg.roundToInt()} kg"),
                        evidenceChipsUk = listOf("Віт. D: $valStr ${vitD.canonicalUnit}", "Вага: ${weightKg.roundToInt()} кг"),
                        defaultSafetyBadge = if (vitD.exactZone == MarkerZone.BELOW_LAB) StackSafetyBadge.DOCTOR_REVIEW_REQUIRED else StackSafetyBadge.SAFETY_VERIFIED,
                        actionType = StackOptimizationActionType.ADD_TO_STACK,
                        suggestedDose = targetD3Iu,
                        suggestedUnit = SupplementUnit.IU,
                        priorityScore = 90
                    )
                }
                d3Stack.adherencePercent >= 70 && d3Stack.normalizedUnit == NormalizedDoseUnit.IU && d3Stack.avgDailyDoseNormalized < targetD3Iu * 0.8 -> {
                    drafts += CandidateDraft(
                        id = "adjust_vit_d3",
                        type = StackOptimizationType.DOSE_ADJUST,
                        targetTag = IngredientTag.VITAMIN_D3,
                        candidateNameEn = "Vitamin D3",
                        candidateNameUk = "Вітамін D3",
                        category = SupplementCategory.VITAMIN,
                        titleEn = "Review Vitamin D3 dose (~${targetD3Iu.roundToInt()} IU/day)",
                        titleUk = "Переглянути дозу Вітаміну D3 (~${targetD3Iu.roundToInt()} МО/день)",
                        reasonEn = "D3 adherence is solid (${d3Stack.adherencePercent}%), avg intake ~${d3Stack.avgDailyDoseNormalized.roundToInt()} IU/day, yet 25-OH D remains $valStr ${vitD.canonicalUnit}. Recheck Calcium & D3 after 8–12 weeks.",
                        reasonUk = "Регулярність D3 добра (${d3Stack.adherencePercent}%), середній прийом ~${d3Stack.avgDailyDoseNormalized.roundToInt()} МО/день, але 25-OH D лишається $valStr ${vitD.canonicalUnit}. Перевір кальцій і D3 через 8–12 тижнів.",
                        evidenceChipsEn = listOf("Vit D: $valStr ${vitD.canonicalUnit}", "Avg: ${d3Stack.avgDailyDoseNormalized.roundToInt()} IU/d"),
                        evidenceChipsUk = listOf("Віт. D: $valStr ${vitD.canonicalUnit}", "Сер.: ${d3Stack.avgDailyDoseNormalized.roundToInt()} МО/д"),
                        defaultSafetyBadge = StackSafetyBadge.SAFETY_VERIFIED,
                        actionType = StackOptimizationActionType.ADJUST_DOSE,
                        suggestedDose = targetD3Iu,
                        suggestedUnit = SupplementUnit.IU,
                        priorityScore = 82
                    )
                }
            }

            // Vitamin K2 MK-7 cofactor candidate if D3 >= 4000 IU (in stack or needed) and K2 missing
            if (IngredientTag.VITAMIN_K2 !in stapleByTag && targetD3Iu >= 4000.0) {
                drafts += CandidateDraft(
                    id = "cand_vit_k2",
                    type = StackOptimizationType.NEW_CANDIDATE,
                    targetTag = IngredientTag.VITAMIN_K2,
                    candidateNameEn = "Vitamin K2 (MK-7)",
                    candidateNameUk = "Вітамін K2 (MK-7)",
                    category = SupplementCategory.VITAMIN,
                    titleEn = "Pair Vitamin K2 MK-7 (100 mcg) with Vitamin D3",
                    titleUk = "Додати кофактор Вітамін K2 MK-7 (100 мкг) до D3",
                    reasonEn = "When correcting low Vitamin D ($valStr ${vitD.canonicalUnit}) with higher D3 dosing, K2 MK-7 directs calcium toward bone matrix.",
                    reasonUk = "Під час корекції низького Вітаміну D ($valStr ${vitD.canonicalUnit}) вищими дозами D3, K2 MK-7 направляє кальцій у кісткову тканину.",
                    evidenceChipsEn = listOf("Vit D: $valStr ${vitD.canonicalUnit}", "D3 cofactor"),
                    evidenceChipsUk = listOf("Віт. D: $valStr ${vitD.canonicalUnit}", "Кофактор D3"),
                    defaultSafetyBadge = StackSafetyBadge.SAFETY_VERIFIED,
                    actionType = StackOptimizationActionType.ADD_TO_STACK,
                    suggestedDose = 100.0,
                    suggestedUnit = SupplementUnit.MCG,
                    priorityScore = 68
                )
            }
        }

        // =====================================================================
        // 2. CREATINE (0.08–0.10 g/kg) & STRENGTH TRAJECTORY
        // =====================================================================
        val creatineStack = stapleByTag[IngredientTag.CREATINE]
        val targetCreatineG = ((weightKg * 0.09).coerceIn(5.0, 10.0) * 2.0).roundToInt() / 2.0
        val minOptimalCreatineG = (weightKg * 0.08).coerceIn(4.5, 9.0)
        val hasTraining = snapshot.training.workoutCount > 0 || snapshot.training.plateaus.isNotEmpty() || snapshot.training.progressing.isNotEmpty()
        if (hasTraining) {
            val strengthHintEn = when {
                snapshot.training.plateaus.isNotEmpty() -> " (${snapshot.training.plateaus.size} plateaued lift(s))"
                snapshot.training.progressing.isNotEmpty() -> " (${snapshot.training.progressing.size} progressing lift(s))"
                else -> ""
            }
            val strengthHintUk = when {
                snapshot.training.plateaus.isNotEmpty() -> " (плато у ${snapshot.training.plateaus.size} вправах)"
                snapshot.training.progressing.isNotEmpty() -> " (ріст у ${snapshot.training.progressing.size} вправах)"
                else -> ""
            }
            when {
                creatineStack != null && creatineStack.scheduledDays > 0 && creatineStack.adherencePercent < 80 -> {
                    drafts += CandidateDraft(
                        id = "gap_adherence_creatine",
                        type = StackOptimizationType.ADHERENCE_GAP,
                        targetTag = IngredientTag.CREATINE,
                        candidateNameEn = "Creatine Monohydrate",
                        candidateNameUk = "Креатин моногідрат",
                        category = SupplementCategory.CREATINE,
                        titleEn = "Creatine consistency at ${creatineStack.adherencePercent}%",
                        titleUk = "Регулярність Креатину — ${creatineStack.adherencePercent}%",
                        reasonEn = "Creatine works via muscle saturation and needs >=80% daily intake (~${String.format(Locale.US, "%.1f", targetCreatineG)} g/day at ${weightKg.roundToInt()} kg)$strengthHintEn.",
                        reasonUk = "Креатин працює за рахунок накопичення і потребує ≥80% щоденного прийому (~${String.format(Locale.US, "%.1f", targetCreatineG)} г/день при ${weightKg.roundToInt()} кг)$strengthHintUk.",
                        evidenceChipsEn = listOf("Adherence: ${creatineStack.adherencePercent}%", "Target: ${String.format(Locale.US, "%.1f", targetCreatineG)} g/d"),
                        evidenceChipsUk = listOf("Дисципліна: ${creatineStack.adherencePercent}%", "Ціль: ${String.format(Locale.US, "%.1f", targetCreatineG)} г/д"),
                        defaultSafetyBadge = StackSafetyBadge.SAFETY_VERIFIED,
                        actionType = StackOptimizationActionType.OPEN_STACK,
                        priorityScore = 76
                    )
                }
                creatineStack != null && creatineStack.adherencePercent >= 80 &&
                    creatineStack.normalizedUnit == NormalizedDoseUnit.G &&
                    creatineStack.avgDailyDoseNormalized < minOptimalCreatineG - 0.5 -> {
                    drafts += CandidateDraft(
                        id = "adjust_creatine_weight",
                        type = StackOptimizationType.DOSE_ADJUST,
                        targetTag = IngredientTag.CREATINE,
                        candidateNameEn = "Creatine Monohydrate",
                        candidateNameUk = "Креатин моногідрат",
                        category = SupplementCategory.CREATINE,
                        titleEn = "Scale Creatine to ${String.format(Locale.US, "%.1f", targetCreatineG)} g/day (0.08–0.10 g/kg)",
                        titleUk = "Оновити дозу Креатину до ${String.format(Locale.US, "%.1f", targetCreatineG)} г/день (0.08–0.10 г/кг)",
                        reasonEn = "Actual avg intake is ${String.format(Locale.US, "%.1f", creatineStack.avgDailyDoseNormalized)} g/day at ${weightKg.roundToInt()} kg$strengthHintEn. Splitting ~${String.format(Locale.US, "%.1f", targetCreatineG)} g/day improves saturation.",
                        reasonUk = "Фактичний середній прийом ${String.format(Locale.US, "%.1f", creatineStack.avgDailyDoseNormalized)} г/день при вазі ${weightKg.roundToInt()} кг$strengthHintUk. ~${String.format(Locale.US, "%.1f", targetCreatineG)} г/день краще насичує м'язи.",
                        evidenceChipsEn = listOf(
                            "Actual: ${String.format(Locale.US, "%.1f", creatineStack.avgDailyDoseNormalized)} g/d",
                            "Weight: ${weightKg.roundToInt()} kg"
                        ),
                        evidenceChipsUk = listOf(
                            "Факт: ${String.format(Locale.US, "%.1f", creatineStack.avgDailyDoseNormalized)} г/д",
                            "Вага: ${weightKg.roundToInt()} кг"
                        ),
                        defaultSafetyBadge = StackSafetyBadge.SAFETY_VERIFIED,
                        actionType = StackOptimizationActionType.ADJUST_DOSE,
                        suggestedDose = targetCreatineG,
                        suggestedUnit = SupplementUnit.G,
                        priorityScore = 72
                    )
                }
                creatineStack == null -> {
                    drafts += CandidateDraft(
                        id = "cand_creatine",
                        type = StackOptimizationType.NEW_CANDIDATE,
                        targetTag = IngredientTag.CREATINE,
                        candidateNameEn = "Creatine Monohydrate",
                        candidateNameUk = "Креатин моногідрат",
                        category = SupplementCategory.CREATINE,
                        titleEn = "Add Creatine Monohydrate (${String.format(Locale.US, "%.1f", targetCreatineG)} g/day)",
                        titleUk = "Додати Креатин моногідрат (${String.format(Locale.US, "%.1f", targetCreatineG)} г/день)",
                        reasonEn = "Evidence-backed staple for strength and lean mass recovery, scaled to 0.08–0.10 g/kg (${weightKg.roundToInt()} kg)$strengthHintEn.",
                        reasonUk = "Доказова база для сили та відновлення м'язів, розрахована на 0.08–0.10 г/кг (${weightKg.roundToInt()} кг)$strengthHintUk.",
                        evidenceChipsEn = listOf("Target: ${String.format(Locale.US, "%.1f", targetCreatineG)} g/d", "Workouts: ${snapshot.training.workoutCount}"),
                        evidenceChipsUk = listOf("Ціль: ${String.format(Locale.US, "%.1f", targetCreatineG)} г/д", "Тренувань: ${snapshot.training.workoutCount}"),
                        defaultSafetyBadge = StackSafetyBadge.SAFETY_VERIFIED,
                        actionType = StackOptimizationActionType.ADD_TO_STACK,
                        suggestedDose = targetCreatineG,
                        suggestedUnit = SupplementUnit.G,
                        priorityScore = 70
                    )
                }
            }
        }

        // =====================================================================
        // 3. DAILY PROTEIN ADEQUACY FROM NUTRITION (1.8–2.2 g/kg LBM / targetProteinG)
        //    Protein is a macronutrient evaluated strictly from logged Nutrition
        //    (whole food + optional linked Stack protein), never Stack checkbox adherence.
        // =====================================================================
        val nut = snapshot.nutrition
        val proteinLowTargetG = (effectiveLbmKg * 1.8).roundToInt()
        val proteinHighTargetG = (effectiveLbmKg * 2.2).roundToInt()
        val userProteinTargetG = nut.targetProteinG.coerceAtLeast(30)
        val lbmDropping = (snapshot.bodyComp.lbmDelta30dKg ?: 0.0) <= -0.3
        val lbmLabel = String.format(Locale.US, "%.1f", effectiveLbmKg)

        if (nut.loggedDaysCount > 0 && nut.avgDailyTotalProteinG != null) {
            val actualTotalG = nut.avgDailyTotalProteinG
            val actualPerKgLbm = actualTotalG / effectiveLbmKg
            val isBelowTarget = actualPerKgLbm < 1.8 && actualTotalG < userProteinTargetG * 0.90
            if (isBelowTarget) {
                val actualRounded = actualTotalG.roundToInt()
                val perKgStr = String.format(Locale.US, "%.1f", actualPerKgLbm)
                drafts += CandidateDraft(
                    id = "gap_nutrition_protein",
                    type = StackOptimizationType.ADHERENCE_GAP,
                    targetTag = null,
                    candidateNameEn = "Daily Protein",
                    candidateNameUk = "Денний білок",
                    category = SupplementCategory.OTHER,
                    titleEn = "Daily protein below target ($actualRounded / $userProteinTargetG g)",
                    titleUk = "Недобір білка ($actualRounded / $userProteinTargetG г/д)",
                    reasonEn = "Average total protein is $actualRounded g/day ($perKgStr g/kg LBM) vs $proteinLowTargetG–$proteinHighTargetG g/day (1.8–2.2 g/kg LBM at $lbmLabel kg LBM). Add protein-rich meals or a shake in the Food tab.",
                    reasonUk = "Середній загальний білок — $actualRounded г/день ($perKgStr г/кг LBM) при цілі $proteinLowTargetG–$proteinHighTargetG г/день (1.8–2.2 г/кг LBM для $lbmLabel кг LBM). Добери білок через їжу або коктейль у вкладці «Їжа».",
                    evidenceChipsEn = listOf("$actualRounded g/d ($perKgStr g/kg LBM)", "Target: $proteinLowTargetG–$proteinHighTargetG g/d"),
                    evidenceChipsUk = listOf("$actualRounded г/д ($perKgStr г/кг LBM)", "Ціль: $proteinLowTargetG–$proteinHighTargetG г/д"),
                    defaultSafetyBadge = StackSafetyBadge.SAFETY_VERIFIED,
                    actionType = StackOptimizationActionType.OPEN_FOOD,
                    priorityScore = if (lbmDropping) 82 else 68
                )
            }
        } else if (lbmDropping || snapshot.training.totalWorkSets >= 50) {
            drafts += CandidateDraft(
                id = "gap_nutrition_protein_untracked",
                type = StackOptimizationType.ADHERENCE_GAP,
                targetTag = null,
                candidateNameEn = "Daily Protein",
                candidateNameUk = "Денний білок",
                category = SupplementCategory.OTHER,
                titleEn = "Track daily protein ($proteinLowTargetG–$proteinHighTargetG g/day target)",
                titleUk = "Відстежуй білок (ціль $proteinLowTargetG–$proteinHighTargetG г/день)",
                reasonEn = "At $lbmLabel kg LBM (1.8–2.2 g/kg LBM)${if (lbmDropping) " with a 30d LBM dip" else ""}, no daily food or protein intake is logged yet. Log meals or shakes in the Food tab to verify protein adequacy.",
                reasonUk = "При $lbmLabel кг LBM (1.8–2.2 г/кг LBM)${if (lbmDropping) " на фоні зниження LBM за 30д" else ""} ще немає записів харчування. Додай прийоми їжі або коктейль у вкладці «Їжа», щоб контролювати норму білка.",
                evidenceChipsEn = listOf("LBM: $lbmLabel kg", "Target: $proteinLowTargetG–$proteinHighTargetG g/d"),
                evidenceChipsUk = listOf("LBM: $lbmLabel кг", "Ціль: $proteinLowTargetG–$proteinHighTargetG г/д"),
                defaultSafetyBadge = StackSafetyBadge.SAFETY_VERIFIED,
                actionType = StackOptimizationActionType.OPEN_FOOD,
                priorityScore = if (lbmDropping) 78 else 60
            )
        }

        // =====================================================================
        // 4. SLEEP, HR NADIR, MAGNESIUM, GLYCINE & LATE CAFFEINE
        // =====================================================================
        if (snapshot.stack.lateCaffeineNightsCount > 0) {
            val avgBedMg = snapshot.stack.lateCaffeineIncidents.map { it.projectedBedtimeMg }.average().roundToInt()
            val nadirHintEn = snapshot.stack.avgLateCaffeineNadirPct?.let {
                " • avg HR nadir ${(it * 100.0).roundToInt()}% of night"
            }.orEmpty()
            val nadirHintUk = snapshot.stack.avgLateCaffeineNadirPct?.let {
                " • сер. мінімум ЧСС на ${(it * 100.0).roundToInt()}% ночі"
            }.orEmpty()
            drafts += CandidateDraft(
                id = "caution_late_caffeine",
                type = StackOptimizationType.SAFETY_CAUTION,
                targetTag = IngredientTag.CAFFEINE,
                candidateNameEn = "Caffeine Cutoff",
                candidateNameUk = "Обмеження кофеїну",
                category = SupplementCategory.PRE_WORKOUT,
                titleEn = "Set an earlier caffeine cutoff (${snapshot.stack.lateCaffeineNightsCount} late night(s))",
                titleUk = "Перенеси кофеїн на ранок (${snapshot.stack.lateCaffeineNightsCount} пізн. вечор.)",
                reasonEn = "Projected bedtime caffeine exceeded 50 mg (avg ~$avgBedMg mg)$nadirHintEn. Move stimulants >=8–10h before bed or switch evening sessions to stim-free pre-workout.",
                reasonUk = "Залишок кофеїну перед сном перевищував 50 мг (сер. ~$avgBedMg мг)$nadirHintUk. Перенеси стимулятори за ≥8–10 год до сну або бери безкофеїновий передтрен.",
                evidenceChipsEn = listOf("${snapshot.stack.lateCaffeineNightsCount} late nights", "~$avgBedMg mg at bed"),
                evidenceChipsUk = listOf("${snapshot.stack.lateCaffeineNightsCount} пізн. ночей", "~$avgBedMg мг на ніч"),
                defaultSafetyBadge = StackSafetyBadge.SAFETY_VERIFIED,
                actionType = StackOptimizationActionType.OPEN_STACK,
                priorityScore = 85
            )
        }

        val mgMarker = markerByCode["MAGNESIUM"]
        val lowMgLab = mgMarker != null && mgMarker.status == HolisticLabStatus.BELOW_OPT
        val delayedNadir = (snapshot.sleepVitals.avgSleepHrNadirPct ?: snapshot.sleepVitals.latestSleepHrNadirPct ?: 0.0) > 0.68
        val poorSleepEfficiency = (snapshot.sleepVitals.avgSleepEfficiencyPct ?: 100.0) < 85.0
        val hasSleepDebt = (snapshot.sleepVitals.sleepDebt3dMinutes ?: 0) >= 90
        val sleepRecoveryNeed = lowMgLab || delayedNadir || poorSleepEfficiency || hasSleepDebt

        if (sleepRecoveryNeed) {
            val mgStack = stapleByTag[IngredientTag.MAGNESIUM]
            val evidenceEn = buildList {
                if (lowMgLab) add("Mg: ${String.format(Locale.US, "%.2f", mgMarker!!.value)} ${mgMarker.canonicalUnit}")
                snapshot.sleepVitals.avgSleepHrNadirPct?.takeIf { it > 0.68 }?.let { add("HR nadir: ${(it * 100).roundToInt()}%") }
                snapshot.sleepVitals.avgSleepEfficiencyPct?.takeIf { it < 85.0 }?.let { add("Sleep eff: ${it.roundToInt()}%") }
                snapshot.sleepVitals.sleepDebt3dMinutes?.takeIf { it >= 90 }?.let { add("3d debt: ${it}m") }
            }
            val evidenceUk = buildList {
                if (lowMgLab) add("Mg: ${String.format(Locale.US, "%.2f", mgMarker!!.value)} ${mgMarker.canonicalUnit}")
                snapshot.sleepVitals.avgSleepHrNadirPct?.takeIf { it > 0.68 }?.let { add("Мінімум ЧСС: ${(it * 100).roundToInt()}%") }
                snapshot.sleepVitals.avgSleepEfficiencyPct?.takeIf { it < 85.0 }?.let { add("Ефект. сну: ${it.roundToInt()}%") }
                snapshot.sleepVitals.sleepDebt3dMinutes?.takeIf { it >= 90 }?.let { add("Борг 3д: ${it} хв") }
            }

            when {
                mgStack != null && mgStack.scheduledDays > 0 && mgStack.adherencePercent < 70 -> {
                    drafts += CandidateDraft(
                        id = "gap_adherence_magnesium",
                        type = StackOptimizationType.ADHERENCE_GAP,
                        targetTag = IngredientTag.MAGNESIUM,
                        candidateNameEn = "Magnesium Glycinate",
                        candidateNameUk = "Магній гліцинат",
                        category = SupplementCategory.MINERAL,
                        titleEn = "Magnesium consistency at ${mgStack.adherencePercent}%",
                        titleUk = "Регулярність Магнію — ${mgStack.adherencePercent}%",
                        reasonEn = "Taken ${mgStack.adherencePercent}% of scheduled days while sleep/recovery or serum Magnesium needs support — fix bedtime consistency before raising dose.",
                        reasonUk = "Прийом лише ${mgStack.adherencePercent}% днів на фоні сигналу сну/відновлення чи сироваткового Магнію — налагодь стабільний вечірній прийом перед зміною дози.",
                        evidenceChipsEn = evidenceEn + "Adherence: ${mgStack.adherencePercent}%",
                        evidenceChipsUk = evidenceUk + "Дисципліна: ${mgStack.adherencePercent}%",
                        defaultSafetyBadge = StackSafetyBadge.SAFETY_VERIFIED,
                        actionType = StackOptimizationActionType.OPEN_STACK,
                        priorityScore = 84
                    )
                }
                mgStack == null -> {
                    drafts += CandidateDraft(
                        id = "cand_magnesium_glycinate",
                        type = StackOptimizationType.NEW_CANDIDATE,
                        targetTag = IngredientTag.MAGNESIUM,
                        candidateNameEn = "Magnesium Glycinate",
                        candidateNameUk = "Магній гліцинат",
                        category = SupplementCategory.MINERAL,
                        titleEn = "Add Magnesium Glycinate (300–400 mg bedtime)",
                        titleUk = "Додати Магній гліцинат (300–400 мг на ніч)",
                        reasonEn = "Supports overnight autonomic recovery, sleep depth, and Vitamin D activation when taken 30–60 min before bed.",
                        reasonUk = "Підтримує нічне вегетативне відновлення, якість сну та активацію Вітаміну D при прийомі за 30–60 хв до сну.",
                        evidenceChipsEn = evidenceEn.ifEmpty { listOf("Sleep recovery") },
                        evidenceChipsUk = evidenceUk.ifEmpty { listOf("Відновлення сну") },
                        defaultSafetyBadge = StackSafetyBadge.SAFETY_VERIFIED,
                        actionType = StackOptimizationActionType.ADD_TO_STACK,
                        suggestedDose = 350.0,
                        suggestedUnit = SupplementUnit.MG,
                        priorityScore = 80
                    )
                }
                mgStack.adherencePercent >= 80 && delayedNadir && IngredientTag.GLYCINE !in stapleByTag -> {
                    drafts += CandidateDraft(
                        id = "cand_glycine_sleep",
                        type = StackOptimizationType.NEW_CANDIDATE,
                        targetTag = IngredientTag.GLYCINE,
                        candidateNameEn = "Glycine",
                        candidateNameUk = "Гліцин",
                        category = SupplementCategory.OTHER,
                        titleEn = "Optional: Glycine (3 g) before bed",
                        titleUk = "Опційно: Гліцин (3 г) перед сном",
                        reasonEn = "Magnesium adherence is already strong (${mgStack.adherencePercent}%), yet overnight HR nadir remains delayed. 3 g Glycine before bed gently aids core cooling.",
                        reasonUk = "Регулярність Магнію вже висока (${mgStack.adherencePercent}%), але нічний мінімум ЧСС лишається пізнім. 3 г Гліцину перед сном м'яко допомагають засинанню.",
                        evidenceChipsEn = evidenceEn,
                        evidenceChipsUk = evidenceUk,
                        defaultSafetyBadge = StackSafetyBadge.SAFETY_VERIFIED,
                        actionType = StackOptimizationActionType.ADD_TO_STACK,
                        suggestedDose = 3.0,
                        suggestedUnit = SupplementUnit.G,
                        priorityScore = 62
                    )
                }
            }
        }

        // =====================================================================
        // 5. FERRITIN / IRON & VITAMIN B12 (with mandatory doctor-review note)
        // =====================================================================
        val ferritin = markerByCode["FERRITIN"]
        val hgb = markerByCode["HEMOGLOBIN"]
        if (ferritin != null && ferritin.status == HolisticLabStatus.BELOW_OPT) {
            val crp = markerByCode["HS_CRP"]
            val crpNoteEn = if (crp != null && crp.status == HolisticLabStatus.ABOVE_OPT) " Note: elevated hs-CRP can mask true iron stores." else ""
            val crpNoteUk = if (crp != null && crp.status == HolisticLabStatus.ABOVE_OPT) " Увага: підвищений hs-CRP може маскувати реальний рівень феритину." else ""
            val valStr = String.format(Locale.US, "%.1f", ferritin.value)
            val ironStack = stapleByTag[IngredientTag.IRON]
            if (ironStack != null && ironStack.scheduledDays > 0 && ironStack.adherencePercent < 70) {
                drafts += CandidateDraft(
                    id = "gap_adherence_iron",
                    type = StackOptimizationType.ADHERENCE_GAP,
                    targetTag = IngredientTag.IRON,
                    candidateNameEn = "Iron",
                    candidateNameUk = "Залізо",
                    category = SupplementCategory.MINERAL,
                    titleEn = "Iron consistency at ${ironStack.adherencePercent}% (confirm with clinician)",
                    titleUk = "Регулярність Заліза — ${ironStack.adherencePercent}% (узгодь із лікарем)",
                    reasonEn = "Ferritin is $valStr ${ferritin.canonicalUnit} (opt 70–200). Take prescribed iron away from coffee, dairy, Zinc, and Magnesium.$crpNoteEn",
                    reasonUk = "Феритин — $valStr ${ferritin.canonicalUnit} (оптимум 70–200). Приймай залізо окремо від кави, молочного, Цинку та Магнію.$crpNoteUk",
                    evidenceChipsEn = listOf("Ferritin: $valStr ${ferritin.canonicalUnit}", "Adherence: ${ironStack.adherencePercent}%"),
                    evidenceChipsUk = listOf("Феритин: $valStr ${ferritin.canonicalUnit}", "Дисципліна: ${ironStack.adherencePercent}%"),
                    defaultSafetyBadge = StackSafetyBadge.DOCTOR_REVIEW_REQUIRED,
                    actionType = StackOptimizationActionType.OPEN_LABS,
                    priorityScore = 88
                )
            } else if (ironStack == null) {
                drafts += CandidateDraft(
                    id = "cand_iron_ferritin",
                    type = StackOptimizationType.NEW_CANDIDATE,
                    targetTag = IngredientTag.IRON,
                    candidateNameEn = "Iron Bisglycinate",
                    candidateNameUk = "Залізо (бісгліцинат)",
                    category = SupplementCategory.MINERAL,
                    titleEn = "Low Ferritin ($valStr ${ferritin.canonicalUnit}) — clinician review for Iron",
                    titleUk = "Низький Феритин ($valStr ${ferritin.canonicalUnit}) — узгодь Залізо з лікарем",
                    reasonEn = "Ferritin is below athlete optimum (70–200 ${ferritin.canonicalUnit})${if (hgb?.status == HolisticLabStatus.BELOW_OPT) " alongside lower Hemoglobin" else ""}. Confirm CBC & iron dosing with a physician before starting Iron.$crpNoteEn",
                    reasonUk = "Феритин нижче спорт-оптимуму (70–200 ${ferritin.canonicalUnit})${if (hgb?.status == HolisticLabStatus.BELOW_OPT) " разом зі зниженим Гемоглобіном" else ""}. Узгодь дозу Заліза з лікарем перед початком курсу.$crpNoteUk",
                    evidenceChipsEn = listOf("Ferritin: $valStr ${ferritin.canonicalUnit}", "Doctor review"),
                    evidenceChipsUk = listOf("Феритин: $valStr ${ferritin.canonicalUnit}", "Консультація лікаря"),
                    defaultSafetyBadge = StackSafetyBadge.DOCTOR_REVIEW_REQUIRED,
                    actionType = StackOptimizationActionType.OPEN_LABS,
                    priorityScore = 88
                )
            }
        }

        val b12 = markerByCode["VITAMIN_B12"]
        val homocysteine = markerByCode["HOMOCYSTEINE"]
        if ((b12 != null && b12.status == HolisticLabStatus.BELOW_OPT) ||
            (homocysteine != null && homocysteine.status == HolisticLabStatus.ABOVE_OPT)
        ) {
            val bStack = stapleByTag[IngredientTag.B_COMPLEX]
            val chipEn = b12?.let { "B12: ${it.value.roundToInt()} ${it.canonicalUnit}" }
                ?: "Homocysteine: ${String.format(Locale.US, "%.1f", homocysteine!!.value)} ${homocysteine.canonicalUnit}"
            val chipUk = b12?.let { "B12: ${it.value.roundToInt()} ${it.canonicalUnit}" }
                ?: "Гомоцистеїн: ${String.format(Locale.US, "%.1f", homocysteine!!.value)} ${homocysteine.canonicalUnit}"
            if (bStack != null && bStack.scheduledDays > 0 && bStack.adherencePercent < 70) {
                drafts += CandidateDraft(
                    id = "gap_adherence_b12",
                    type = StackOptimizationType.ADHERENCE_GAP,
                    targetTag = IngredientTag.B_COMPLEX,
                    candidateNameEn = "Vitamin B12 / B-Complex",
                    candidateNameUk = "Вітамін B12 / B-комплекс",
                    category = SupplementCategory.VITAMIN,
                    titleEn = "B-Complex consistency at ${bStack.adherencePercent}%",
                    titleUk = "Регулярність B-комплексу — ${bStack.adherencePercent}%",
                    reasonEn = "$chipEn is outside athlete optimum while B-Complex adherence is ${bStack.adherencePercent}%. Stabilize morning intake with food.",
                    reasonUk = "$chipUk поза спорт-оптимумом, а регулярність B-комплексу ${bStack.adherencePercent}%. Налагодь ранковий прийом із їжею.",
                    evidenceChipsEn = listOf(chipEn, "Adherence: ${bStack.adherencePercent}%"),
                    evidenceChipsUk = listOf(chipUk, "Дисципліна: ${bStack.adherencePercent}%"),
                    defaultSafetyBadge = StackSafetyBadge.DOCTOR_REVIEW_REQUIRED,
                    actionType = StackOptimizationActionType.OPEN_STACK,
                    priorityScore = 79
                )
            } else if (bStack == null) {
                drafts += CandidateDraft(
                    id = "cand_b12",
                    type = StackOptimizationType.NEW_CANDIDATE,
                    targetTag = IngredientTag.B_COMPLEX,
                    candidateNameEn = "Vitamin B12 (Methylcobalamin)",
                    candidateNameUk = "Вітамін B12 (Метилкобаламін)",
                    category = SupplementCategory.VITAMIN,
                    titleEn = "Evaluate Vitamin B12 / B-Complex with clinician",
                    titleUk = "Розглянути Вітамін B12 / B-комплекс із лікарем",
                    reasonEn = "$chipEn signals suboptimal methylation/B12 status. Discuss morning methylcobalamin/B-complex dosing and pause Biotin 48h before thyroid retests.",
                    reasonUk = "$chipUk вказує на потребу підтримки B12/метилювання. Обговори ранковий метилкобаламін/B-комплекс із лікарем (пауза Біотину за 48 год до аналізу ТТГ).",
                    evidenceChipsEn = listOf(chipEn, "Doctor review"),
                    evidenceChipsUk = listOf(chipUk, "Консультація лікаря"),
                    defaultSafetyBadge = StackSafetyBadge.DOCTOR_REVIEW_REQUIRED,
                    actionType = StackOptimizationActionType.OPEN_LABS,
                    suggestedDose = 500.0,
                    suggestedUnit = SupplementUnit.MCG,
                    priorityScore = 77
                )
            }
        }

        // =====================================================================
        // 6. OMEGA-3 (Lipids / Joint Pain / High Volume) & COLLAGEN (Joint Pain)
        // =====================================================================
        val trig = markerByCode["TRIGLYCERIDES"]
        val hdl = markerByCode["HDL"]
        val highTrig = trig != null && trig.status == HolisticLabStatus.ABOVE_OPT
        val lowHdl = hdl != null && hdl.status == HolisticLabStatus.BELOW_OPT
        val significantJointPain = snapshot.labsMedical.activePainZones.filter { it.isSignificant && it.bodyZone in jointZones }
        val hasRecentInjury = snapshot.labsMedical.injuries90d.isNotEmpty()
        val omegaIndicated = highTrig || lowHdl || significantJointPain.isNotEmpty()

        if (omegaIndicated) {
            val omegaStack = stapleByTag[IngredientTag.OMEGA_3]
            val evEn = buildList {
                if (highTrig) add("TG: ${String.format(Locale.US, "%.2f", trig!!.value)} ${trig.canonicalUnit}")
                if (lowHdl) add("HDL: ${String.format(Locale.US, "%.2f", hdl!!.value)} ${hdl.canonicalUnit}")
                if (significantJointPain.isNotEmpty()) add("Joint pain: ${significantJointPain.first().maxPainLevel1To10}/10")
            }
            val evUk = buildList {
                if (highTrig) add("ТГ: ${String.format(Locale.US, "%.2f", trig!!.value)} ${trig.canonicalUnit}")
                if (lowHdl) add("ЛПВЩ: ${String.format(Locale.US, "%.2f", hdl!!.value)} ${hdl.canonicalUnit}")
                if (significantJointPain.isNotEmpty()) add("Біль у суглобі: ${significantJointPain.first().maxPainLevel1To10}/10")
            }

            when {
                omegaStack != null && omegaStack.scheduledDays > 0 && omegaStack.adherencePercent < 70 -> {
                    drafts += CandidateDraft(
                        id = "gap_adherence_omega3",
                        type = StackOptimizationType.ADHERENCE_GAP,
                        targetTag = IngredientTag.OMEGA_3,
                        candidateNameEn = "Omega-3 (EPA+DHA)",
                        candidateNameUk = "Омега-3 (EPA+DHA)",
                        category = SupplementCategory.OMEGA_3,
                        titleEn = "Omega-3 consistency at ${omegaStack.adherencePercent}%",
                        titleUk = "Регулярність Омега-3 — ${omegaStack.adherencePercent}%",
                        reasonEn = "Omega-3 was logged ${omegaStack.adherencePercent}% of days despite lipid/joint signals — take consistently with a main meal before increasing dose.",
                        reasonUk = "Омега-3 приймалась лише ${omegaStack.adherencePercent}% днів за наявності сигналів ліпідів/суглобів — стабілізуй прийом із їжею.",
                        evidenceChipsEn = evEn + "Adherence: ${omegaStack.adherencePercent}%",
                        evidenceChipsUk = evUk + "Дисципліна: ${omegaStack.adherencePercent}%",
                        defaultSafetyBadge = StackSafetyBadge.SAFETY_VERIFIED,
                        actionType = StackOptimizationActionType.OPEN_STACK,
                        priorityScore = 76
                    )
                }
                omegaStack == null -> {
                    drafts += CandidateDraft(
                        id = "cand_omega3",
                        type = StackOptimizationType.NEW_CANDIDATE,
                        targetTag = IngredientTag.OMEGA_3,
                        candidateNameEn = "Omega-3 (EPA+DHA)",
                        candidateNameUk = "Омега-3 (EPA+DHA)",
                        category = SupplementCategory.OMEGA_3,
                        titleEn = "Add Omega-3 (2 g EPA+DHA/day)",
                        titleUk = "Додати Омега-3 (2 г EPA+DHA/день)",
                        reasonEn = "Supports triglycerides, HDL balance, and joint recovery when taken with meals.",
                        reasonUk = "Підтримує рівень тригліцеридів, ЛПВЩ та відновлення суглобів при прийомі з їжею.",
                        evidenceChipsEn = evEn,
                        evidenceChipsUk = evUk,
                        defaultSafetyBadge = StackSafetyBadge.SAFETY_VERIFIED,
                        actionType = StackOptimizationActionType.ADD_TO_STACK,
                        suggestedDose = 2.0,
                        suggestedUnit = SupplementUnit.G,
                        priorityScore = 75
                    )
                }
                omegaStack.adherencePercent >= 80 && omegaStack.normalizedUnit == NormalizedDoseUnit.G && omegaStack.avgDailyDoseNormalized < 1.5 -> {
                    drafts += CandidateDraft(
                        id = "adjust_omega3",
                        type = StackOptimizationType.DOSE_ADJUST,
                        targetTag = IngredientTag.OMEGA_3,
                        candidateNameEn = "Omega-3 (EPA+DHA)",
                        candidateNameUk = "Омега-3 (EPA+DHA)",
                        category = SupplementCategory.OMEGA_3,
                        titleEn = "Raise Omega-3 toward 2–3 g EPA+DHA/day",
                        titleUk = "Підвищити Омега-3 до 2–3 г EPA+DHA/день",
                        reasonEn = "Adherence is strong (${omegaStack.adherencePercent}%), avg intake ${String.format(Locale.US, "%.1f", omegaStack.avgDailyDoseNormalized)} g/day. 2–3 g EPA+DHA is typical for triglyceride/joint support.",
                        reasonUk = "Дисципліна висока (${omegaStack.adherencePercent}%), середній прийом ${String.format(Locale.US, "%.1f", omegaStack.avgDailyDoseNormalized)} г/день. Для ліпідів/суглобів зазвичай потрібно 2–3 г EPA+DHA.",
                        evidenceChipsEn = evEn + "Avg: ${String.format(Locale.US, "%.1f", omegaStack.avgDailyDoseNormalized)} g/d",
                        evidenceChipsUk = evUk + "Сер.: ${String.format(Locale.US, "%.1f", omegaStack.avgDailyDoseNormalized)} г/д",
                        defaultSafetyBadge = StackSafetyBadge.SAFETY_VERIFIED,
                        actionType = StackOptimizationActionType.ADJUST_DOSE,
                        suggestedDose = 2.0,
                        suggestedUnit = SupplementUnit.G,
                        priorityScore = 70
                    )
                }
            }
        }

        if (significantJointPain.isNotEmpty() || hasRecentInjury) {
            val collagenStack = stapleByTag[IngredientTag.COLLAGEN]
            if (collagenStack == null) {
                val painChipEn = significantJointPain.firstOrNull()?.let {
                    "${com.gymtracker.app.domain.EnumDisplayLabels.bodyZone(it.bodyZone, isUk = false)}: ${it.maxPainLevel1To10}/10"
                } ?: "90d injury"
                val painChipUk = significantJointPain.firstOrNull()?.let {
                    "${com.gymtracker.app.domain.EnumDisplayLabels.bodyZone(it.bodyZone, isUk = true)}: ${it.maxPainLevel1To10}/10"
                } ?: "Травма (90д)"
                drafts += CandidateDraft(
                    id = "cand_collagen_joints",
                    type = StackOptimizationType.NEW_CANDIDATE,
                    targetTag = IngredientTag.COLLAGEN,
                    candidateNameEn = "Hydrolyzed Collagen + Vit C",
                    candidateNameUk = "Колаген гідролізат + Вітамін C",
                    category = SupplementCategory.OTHER,
                    titleEn = "Add Collagen (15 g + 50 mg Vit C pre-session)",
                    titleUk = "Додати Колаген (15 г + 50 мг Віт. C за 45 хв до залу)",
                    reasonEn = "Tendon/joint loading paired with 15 g hydrolyzed collagen + Vitamin C 30–60 min prior supports connective tissue remodeling.",
                    reasonUk = "Прийом 15 г гідролізату колагену + Вітамін C за 30–60 хв до навантаження підтримує відновлення сухожиль і суглобів.",
                    evidenceChipsEn = listOf(painChipEn, "Pre-session timing"),
                    evidenceChipsUk = listOf(painChipUk, "За 45 хв до тренування"),
                    defaultSafetyBadge = StackSafetyBadge.SAFETY_VERIFIED,
                    actionType = StackOptimizationActionType.ADD_TO_STACK,
                    suggestedDose = 15.0,
                    suggestedUnit = SupplementUnit.G,
                    priorityScore = 69
                )
            }
        }

        // =====================================================================
        // 7. ZINC ADHERENCE / ZINC -> COPPER GUARD & CREATININE -> CYSTATIN C GUARD
        // =====================================================================
        val zincMarker = markerByCode["ZINC"]
        val zincStack = stapleByTag[IngredientTag.ZINC]
        if (zincMarker != null && zincMarker.status == HolisticLabStatus.BELOW_OPT) {
            if (zincStack != null && zincStack.scheduledDays > 0 && zincStack.adherencePercent < 70) {
                drafts += CandidateDraft(
                    id = "gap_adherence_zinc",
                    type = StackOptimizationType.ADHERENCE_GAP,
                    targetTag = IngredientTag.ZINC,
                    candidateNameEn = "Zinc",
                    candidateNameUk = "Цинк",
                    category = SupplementCategory.MINERAL,
                    titleEn = "Zinc consistency at ${zincStack.adherencePercent}%",
                    titleUk = "Регулярність Цинку — ${zincStack.adherencePercent}%",
                    reasonEn = "Serum Zinc is ${zincMarker.value.roundToInt()} ${zincMarker.canonicalUnit} (opt 85–115), but intake was ${zincStack.adherencePercent}%. Fix daily midday intake with food first.",
                    reasonUk = "Сироватковий Цинк — ${zincMarker.value.roundToInt()} ${zincMarker.canonicalUnit} (оптимум 85–115), прийом лише ${zincStack.adherencePercent}%. Стабілізуй денний прийом із їжею.",
                    evidenceChipsEn = listOf("Zinc: ${zincMarker.value.roundToInt()} ${zincMarker.canonicalUnit}", "Adherence: ${zincStack.adherencePercent}%"),
                    evidenceChipsUk = listOf("Цинк: ${zincMarker.value.roundToInt()} ${zincMarker.canonicalUnit}", "Дисципліна: ${zincStack.adherencePercent}%"),
                    defaultSafetyBadge = StackSafetyBadge.SAFETY_VERIFIED,
                    actionType = StackOptimizationActionType.OPEN_STACK,
                    priorityScore = 74
                )
            } else if (zincStack == null) {
                drafts += CandidateDraft(
                    id = "cand_zinc",
                    type = StackOptimizationType.NEW_CANDIDATE,
                    targetTag = IngredientTag.ZINC,
                    candidateNameEn = "Zinc Picolinate",
                    candidateNameUk = "Цинк піколінат",
                    category = SupplementCategory.MINERAL,
                    titleEn = "Add Zinc (15–25 mg midday with food)",
                    titleUk = "Додати Цинк (15–25 мг вдень із їжею)",
                    reasonEn = "Serum Zinc is ${zincMarker.value.roundToInt()} ${zincMarker.canonicalUnit} (below 85 optimum). Take with a daytime meal >=2h away from Magnesium/Iron.",
                    reasonUk = "Цинк ${zincMarker.value.roundToInt()} ${zincMarker.canonicalUnit} (нижче оптимуму 85). Приймай вдень із їжею мінімум за 2 год від Магнію/Заліза.",
                    evidenceChipsEn = listOf("Zinc: ${zincMarker.value.roundToInt()} ${zincMarker.canonicalUnit}"),
                    evidenceChipsUk = listOf("Цинк: ${zincMarker.value.roundToInt()} ${zincMarker.canonicalUnit}"),
                    defaultSafetyBadge = StackSafetyBadge.SAFETY_VERIFIED,
                    actionType = StackOptimizationActionType.ADD_TO_STACK,
                    suggestedDose = 15.0,
                    suggestedUnit = SupplementUnit.MG,
                    priorityScore = 71
                )
            }
        }

        // Zinc >= 25 mg -> Copper balance guard
        val highZincActive = (zincStack != null &&
            ((zincStack.normalizedUnit == NormalizedDoseUnit.MG && zincStack.avgDailyDoseNormalized >= 25.0) ||
                snapshot.rawStackForSafety.any {
                    SupplementInteractionEngine.classify(it.item) == IngredientTag.ZINC && it.item.defaultDose >= 25.0
                }))
        val copperMissingOrLow = IngredientTag.COPPER !in stapleByTag || markerByCode["COPPER"]?.status == HolisticLabStatus.BELOW_OPT
        if (highZincActive && copperMissingOrLow) {
            drafts += CandidateDraft(
                id = "guard_zinc_copper",
                type = StackOptimizationType.SAFETY_CAUTION,
                targetTag = IngredientTag.COPPER,
                candidateNameEn = "Copper",
                candidateNameUk = "Мідь",
                category = SupplementCategory.MINERAL,
                titleEn = "Zinc >= 25 mg/day: check Copper balance",
                titleUk = "Цинк ≥ 25 мг/день: перевір баланс Міді",
                reasonEn = "Long-term Zinc >= 25 mg can deplete Copper. Check serum Copper on your next lab panel or balance with 1–2 mg Copper taken >=2h apart from Zinc.",
                reasonUk = "Тривалий Цинк ≥ 25 мг виснажує Мідь. Додай Мідь до наступного чекапу або збалансуй 1–2 мг Міді з інтервалом ≥2 год від Цинку.",
                evidenceChipsEn = listOf("Zinc >= 25 mg", "Copper guard"),
                evidenceChipsUk = listOf("Цинк ≥ 25 мг", "Контроль Міді"),
                defaultSafetyBadge = StackSafetyBadge.SEPARATE_TIMING,
                actionType = StackOptimizationActionType.OPEN_LABS,
                priorityScore = 78
            )
        }

        // Creatinine high + Creatine/heavy lifting -> Cystatin C guard
        val creatinine = markerByCode["CREATININE"]
        val cystatin = markerByCode["CYSTATIN_C"]
        if (creatinine != null && creatinine.status == HolisticLabStatus.ABOVE_OPT &&
            (creatineStack != null || hasTraining) &&
            (cystatin == null || cystatin.status != HolisticLabStatus.OPTIMAL)
        ) {
            val crStr = String.format(Locale.US, "%.1f", creatinine.value)
            drafts += CandidateDraft(
                id = "guard_creatinine_cystatin_c",
                type = StackOptimizationType.SAFETY_CAUTION,
                targetTag = IngredientTag.CREATINE,
                candidateNameEn = "Cystatin C Lab Check",
                candidateNameUk = "Аналіз Цистатин C",
                category = SupplementCategory.OTHER,
                titleEn = "Elevated Creatinine ($crStr ${creatinine.canonicalUnit}): verify with Cystatin C",
                titleUk = "Підвищений Креатинін ($crStr ${creatinine.canonicalUnit}): перевір Цистатин C",
                reasonEn = "High muscle mass, heavy lifting, and Creatine intake can benignly raise serum Creatinine. Cystatin C measures true kidney filtration independently of Creatine.",
                reasonUk = "Велика м'язова маса, важкі тренування та Креатин часто хибно підвищують Креатинін. Цистатин C точно оцінює нирки незалежно від креатину.",
                evidenceChipsEn = listOf("Creatinine: $crStr ${creatinine.canonicalUnit}", "Cystatin C guard"),
                evidenceChipsUk = listOf("Креатинін: $crStr ${creatinine.canonicalUnit}", "Перевірка Цистатином C"),
                defaultSafetyBadge = StackSafetyBadge.DOCTOR_REVIEW_REQUIRED,
                actionType = StackOptimizationActionType.OPEN_LABS,
                priorityScore = 86
            )
        }

        // =====================================================================
        // 8. MANDATORY SAFETY GATE (SupplementInteractionEngine + MedicalSafetyEngine + Allergies)
        // =====================================================================
        return drafts
            .mapNotNull { draft -> applyMandatorySafetyGate(draft, snapshot) }
            .distinctBy { it.id }
            .sortedByDescending { it.priorityScore }
    }

    private fun applyMandatorySafetyGate(
        draft: CandidateDraft,
        snapshot: HolisticHealthSnapshot
    ): StackOptimizationItem? {
        val tag = draft.targetTag
        val isActionableAdditionOrAdjust = draft.type == StackOptimizationType.NEW_CANDIDATE ||
            draft.type == StackOptimizationType.DOSE_ADJUST

        // A. Direct Allergy Gate (always blocks adding/adjusting allergenic supplement!)
        if (tag != null && hasAllergyConflict(tag, draft.candidateNameEn, draft.candidateNameUk, snapshot.rawAllergiesForSafety)) {
            return null
        }

        // B. Build synthetic candidate for SupplementInteractionEngine + MedicalSafetyEngine checks
        val syntheticItem = if (tag != null && isActionableAdditionOrAdjust) {
            buildSyntheticSupplement(draft, tag)
        } else null

        var badge = draft.defaultSafetyBadge
        val notesEn = mutableListOf<String>()
        val notesUk = mutableListOf<String>()

        if (syntheticItem != null) {
            val baseRxAlerts = snapshot.rawPrescriptionsForSafety.flatMap { rx ->
                MedicalSafetyEngine.evaluatePrescription(rx, snapshot.rawAllergiesForSafety, snapshot.rawStackForSafety)
            }.map { it.id }.toSet()

            val augmentedStack = snapshot.rawStackForSafety + syntheticItem
            val newRxAlerts = snapshot.rawPrescriptionsForSafety.flatMap { rx ->
                MedicalSafetyEngine.evaluatePrescription(rx, snapshot.rawAllergiesForSafety, augmentedStack)
            }.filter { it.id !in baseRxAlerts }

            // Check if any newly introduced EMR medication alert is a hard contraindication for ADD_TO_STACK
            val hardBlockIds = setOf("rx_anticoagulant_stack", "rx_ssri_rhodiola", "rx_ace_potassium")
            val blockingAlert = newRxAlerts.firstOrNull {
                it.severity == MedicalSafetySeverity.CRITICAL || it.id in hardBlockIds
            }
            if (blockingAlert != null) {
                // Suppress ADD_TO_STACK / DOSE_ADJUST; convert to clinical SAFETY_CAUTION directing to labs/physician
                return StackOptimizationItem(
                    id = "${draft.id}_rx_blocked",
                    type = StackOptimizationType.SAFETY_CAUTION,
                    targetTag = draft.targetTag,
                    titleEn = "Blocked by active medication: ${draft.candidateNameEn}",
                    titleUk = "Заблоковано активним препаратом: ${draft.candidateNameUk}",
                    reasonEn = "${blockingAlert.titleEn}. ${blockingAlert.detailEn}",
                    reasonUk = "${blockingAlert.titleUk}. ${blockingAlert.detailUk}",
                    evidenceChipsEn = draft.evidenceChipsEn + "EMR safety block",
                    evidenceChipsUk = draft.evidenceChipsUk + "Блок безпеки ЕМК",
                    safetyBadge = StackSafetyBadge.DOCTOR_REVIEW_REQUIRED,
                    safetyNoteEn = blockingAlert.detailEn,
                    safetyNoteUk = blockingAlert.detailUk,
                    actionType = StackOptimizationActionType.OPEN_LABS,
                    suggestedDose = null,
                    suggestedUnit = null,
                    priorityScore = (draft.priorityScore + 4).coerceAtMost(99)
                )
            }

            // Moderate EMR timing/monitoring alerts (e.g. antibiotic or levothyroxine spacing with minerals)
            val timingRxAlert = newRxAlerts.firstOrNull { it.severity == MedicalSafetySeverity.WARNING }
            if (timingRxAlert != null) {
                if (badge == StackSafetyBadge.SAFETY_VERIFIED) {
                    badge = StackSafetyBadge.SEPARATE_TIMING
                }
                notesEn += timingRxAlert.titleEn
                notesUk += timingRxAlert.titleUk
            }

            // SupplementInteractionEngine check against existing stack
            val evalNow = Instant.now()
            val baseInteractions = SupplementInteractionEngine.analyzeStack(
                items = snapshot.rawStackForSafety,
                todayLogs = emptyList(),
                now = evalNow,
                bedtimeMinutesOfDay = snapshot.bedtimeMinutesOfDay
            ).map { it.id }.toSet()
            val newInteractions = SupplementInteractionEngine.analyzeStack(
                items = augmentedStack,
                todayLogs = emptyList(),
                now = evalNow,
                bedtimeMinutesOfDay = snapshot.bedtimeMinutesOfDay
            ).filter { it.id !in baseInteractions }

            val hardConflict = newInteractions.firstOrNull { it.kind == InteractionKind.CONFLICT }
            if (hardConflict != null) {
                if (badge == StackSafetyBadge.SAFETY_VERIFIED) {
                    badge = StackSafetyBadge.SEPARATE_TIMING
                }
                notesEn += hardConflict.titleEn
                notesUk += hardConflict.titleUk
            } else {
                val caution = newInteractions.firstOrNull { it.kind == InteractionKind.CAUTION }
                if (caution != null) {
                    notesEn += caution.titleEn
                    notesUk += caution.titleUk
                }
            }
        }

        return StackOptimizationItem(
            id = draft.id,
            type = draft.type,
            targetTag = draft.targetTag,
            titleEn = draft.titleEn,
            titleUk = draft.titleUk,
            reasonEn = draft.reasonEn,
            reasonUk = draft.reasonUk,
            evidenceChipsEn = draft.evidenceChipsEn,
            evidenceChipsUk = draft.evidenceChipsUk,
            safetyBadge = badge,
            safetyNoteEn = notesEn.takeIf { it.isNotEmpty() }?.joinToString(" • "),
            safetyNoteUk = notesUk.takeIf { it.isNotEmpty() }?.joinToString(" • "),
            actionType = draft.actionType,
            suggestedDose = draft.suggestedDose,
            suggestedUnit = draft.suggestedUnit,
            priorityScore = draft.priorityScore
        )
    }

    private fun hasAllergyConflict(
        tag: IngredientTag,
        nameEn: String,
        nameUk: String,
        allergies: List<AllergyRecordEntity>
    ): Boolean {
        val activeAllergies = allergies.filter { it.deletedAt == null }
        if (activeAllergies.isEmpty()) return false

        val candidateTokens = buildList {
            add(nameEn.lowercase())
            add(nameUk.lowercase())
            add(tag.name.lowercase().replace("_", " "))
            when (tag) {
                IngredientTag.OMEGA_3 -> addAll(listOf("fish", "seafood", "риб", "морепрод", "omega", "омега"))
                IngredientTag.PROTEIN -> addAll(listOf("milk", "dairy", "whey", "lactose", "молок", "лактоз", "сироватк", "казеїн", "casein"))
                IngredientTag.COLLAGEN -> addAll(listOf("beef", "bovine", "gelatin", "fish", "колаген", "желатин"))
                IngredientTag.IRON -> addAll(listOf("iron", "ferrous", "заліз", "желез"))
                IngredientTag.MAGNESIUM -> addAll(listOf("magnesium", "магн"))
                IngredientTag.ZINC -> addAll(listOf("zinc", "цинк"))
                IngredientTag.VITAMIN_D3 -> addAll(listOf("vitamin d", "cholecalciferol", "вітамін d", "вітамін д", "ланолін", "lanolin"))
                IngredientTag.VITAMIN_K2 -> addAll(listOf("vitamin k", "menaquinone", "вітамін k", "soy", "соя"))
                IngredientTag.B_COMPLEX -> addAll(listOf("vitamin b", "b12", "cobalamin", "вітамін b", "кобаламін"))
                IngredientTag.CREATINE -> addAll(listOf("creatine", "креатин"))
                IngredientTag.GLYCINE -> addAll(listOf("glycine", "гліцин"))
                else -> Unit
            }
        }

        for (allergy in activeAllergies) {
            val sub = allergy.substanceName.trim().lowercase()
            if (sub.length < 3) continue
            val hit = candidateTokens.any { token ->
                sub in token || token in sub || (sub.length >= 5 && token.contains(sub.take(5)))
            }
            if (hit) return true
        }
        return false
    }

    private fun buildSyntheticSupplement(
        draft: CandidateDraft,
        tag: IngredientTag
    ): SupplementWithSchedules {
        val defaultTrigger = when (tag) {
            IngredientTag.MAGNESIUM, IngredientTag.GLYCINE -> SupplementTrigger.BEDTIME
            IngredientTag.COLLAGEN -> SupplementTrigger.BEFORE_WORKOUT
            IngredientTag.CREATINE, IngredientTag.PROTEIN -> SupplementTrigger.AFTER_WORKOUT
            else -> SupplementTrigger.WITH_MEAL
        }
        val defaultTime = when (tag) {
            IngredientTag.VITAMIN_D3, IngredientTag.VITAMIN_K2, IngredientTag.B_COMPLEX, IngredientTag.IRON -> LocalTime.of(9, 0)
            IngredientTag.ZINC, IngredientTag.OMEGA_3 -> LocalTime.of(13, 0)
            IngredientTag.MAGNESIUM, IngredientTag.GLYCINE -> LocalTime.of(22, 30)
            else -> LocalTime.of(12, 0)
        }
        val syntheticId = -9000L - tag.ordinal
        val (canonicalEn, canonicalUk) = when (tag) {
            IngredientTag.MAGNESIUM -> "Magnesium" to "Магній"
            IngredientTag.IRON -> "Iron" to "Залізо"
            IngredientTag.ZINC -> "Zinc" to "Цинк"
            IngredientTag.COPPER -> "Copper" to "Мідь"
            IngredientTag.VITAMIN_D3 -> "Vitamin D3" to "Вітамін D3"
            IngredientTag.VITAMIN_K2 -> "Vitamin K2" to "Вітамін K2"
            IngredientTag.B_COMPLEX -> "Vitamin B12" to "Вітамін B12"
            IngredientTag.OMEGA_3 -> "Omega-3" to "Омега-3"
            IngredientTag.COLLAGEN -> "Collagen" to "Колаген"
            IngredientTag.CREATINE -> "Creatine" to "Креатин"
            IngredientTag.PROTEIN -> "Protein" to "Протеїн"
            IngredientTag.GLYCINE -> "Glycine" to "Гліцин"
            else -> draft.candidateNameEn to draft.candidateNameUk
        }
        return SupplementWithSchedules(
            item = SupplementItemEntity(
                id = syntheticId,
                nameEn = canonicalEn,
                nameUk = canonicalUk,
                category = draft.category,
                defaultDose = draft.suggestedDose ?: 1.0,
                unit = draft.suggestedUnit ?: SupplementUnit.MG
            ),
            schedules = listOf(
                SupplementScheduleEntity(
                    id = syntheticId * 10L,
                    supplementId = syntheticId,
                    triggerType = defaultTrigger,
                    timeOfDay = defaultTime
                )
            )
        )
    }
}
