package com.gymtracker.app.domain

import com.gymtracker.app.data.db.BodyPainLogEntity
import com.gymtracker.app.data.db.BodyZone
import com.gymtracker.app.data.db.DailyVitalsEntity
import com.gymtracker.app.data.db.HealthEventEntity
import com.gymtracker.app.data.db.HealthEventType
import com.gymtracker.app.data.db.LabMarkerEntity
import com.gymtracker.app.data.db.LabReportWithMarkers
import com.gymtracker.app.data.db.MedicalPrescriptionEntity
import com.gymtracker.app.data.db.SupplementUnit
import com.gymtracker.app.data.db.SupplementWithSchedules
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.roundToInt

enum class AdvicePriority {
    HIGH,
    MEDIUM,
    INFO
}

enum class AdviceCategory {
    BODY_SCALING,
    ACTIVITY_RECOVERY,
    LAB_DEFICIENCY,
    HEALTH_EVENT,
    JOINT_PAIN
}

data class PersonalizedStackAdvice(
    val id: String,
    val priority: AdvicePriority,
    val category: AdviceCategory,
    val targetTag: IngredientTag?,
    val suggestedDailyDose: Double? = null,
    val suggestedUnit: SupplementUnit? = null,
    val suggestedSplitCount: Int? = null,
    val titleUk: String,
    val titleEn: String,
    val summaryUk: String,
    val summaryEn: String,
    val reasonDataUk: String,
    val reasonDataEn: String
)

object PersonalizedDosingEngine {

    fun evaluate(
        weightKg: Double,
        bodyFatPercent: Double?,
        leanBodyMassKg: Double?,
        stack: List<SupplementWithSchedules>,
        vitals: List<DailyVitalsEntity>,
        readiness: DailyReadinessSnapshot?,
        latestLabs: List<LabReportWithMarkers>,
        healthEvents: List<HealthEventEntity>,
        activePainLogs: List<BodyPainLogEntity>,
        lastWorkoutAt: Instant?,
        now: Instant = Instant.now(),
        emrPrescriptions: List<MedicalPrescriptionEntity> = emptyList()
    ): List<PersonalizedStackAdvice> {
        val result = mutableListOf<PersonalizedStackAdvice>()
        val safeWeight = weightKg.coerceIn(40.0, 220.0)
        val effectiveLbm = leanBodyMassKg?.takeIf { it in 30.0..180.0 }
            ?: bodyFatPercent?.takeIf { it in 4.0..55.0 }?.let { safeWeight * (1.0 - it / 100.0) }

        val byTag = stack.groupBy { SupplementInteractionEngine.classify(it.item) }
        val latestMarkers = buildLatestMarkerMap(latestLabs)
        val latestReportDate = latestLabs.maxOfOrNull { it.report.reportDate }

        // 1. Creatine weight / LBM scaling (e.g. 100+ kg -> 8-10 g/day split 2 x 5 g)
        val creatineItems = byTag[IngredientTag.CREATINE].orEmpty()
        val recommendedCreatineG = when {
            safeWeight >= 95.0 || (effectiveLbm != null && effectiveLbm >= 80.0) -> 10.0
            safeWeight >= 78.0 -> 7.5
            else -> 5.0
        }
        val recommendedCreatineSplits = if (recommendedCreatineG >= 8.0) 2 else 1
        val currentCreatineG = creatineItems.sumOf { sw ->
            val raw = dailyScheduledTotal(sw)
            if (sw.item.unit == SupplementUnit.MG) raw / 1000.0 else raw
        }
        val currentCreatineSplits = creatineItems.sumOf { activeDoseCount(it) }
        val lbmText = effectiveLbm?.let { String.format(Locale.US, "%.1f кг LBM", it) } ?: "${safeWeight.roundToInt()} кг"
        val lbmTextEn = effectiveLbm?.let { String.format(Locale.US, "%.1f kg LBM", it) } ?: "${safeWeight.roundToInt()} kg"

        if (recommendedCreatineG >= 8.0 && (creatineItems.isEmpty() || currentCreatineG < recommendedCreatineG - 1.5 || currentCreatineSplits < 2)) {
            result += PersonalizedStackAdvice(
                id = "dose_creatine_weight",
                priority = AdvicePriority.MEDIUM,
                category = AdviceCategory.BODY_SCALING,
                targetTag = IngredientTag.CREATINE,
                suggestedDailyDose = recommendedCreatineG,
                suggestedUnit = SupplementUnit.G,
                suggestedSplitCount = recommendedCreatineSplits,
                titleUk = "Креатин під твою вагу: ${recommendedCreatineG.roundToInt()} г/день (2 × 5 г)",
                titleEn = "Weight-scaled Creatine: ${recommendedCreatineG.roundToInt()} g/day (2 × 5 g)",
                summaryUk = "Стандартні 5 г розраховані на ~70 кг атлета. Для кращого насичення м'язів оптимально 10 г/добу у 2 прийоми (ранок + після залу).",
                summaryEn = "Standard 5 g targets a ~70 kg lifter. For full saturation at higher mass, 10 g/day split 2 × 5 g absorbs smoothly.",
                reasonDataUk = "Твої дані ваг: ${safeWeight.roundToInt()} кг ($lbmText) • поточний стек: ${currentCreatineG.roundToInt()} г ($currentCreatineSplits прийом.).",
                reasonDataEn = "Scale data: ${safeWeight.roundToInt()} kg ($lbmTextEn) • current stack: ${currentCreatineG.roundToInt()} g ($currentCreatineSplits dose/d)."
            )
        }

        // 2. Protein target from LBM (2.0–2.2 g/kg LBM -> e.g. 2 scoops/day)
        val proteinItems = byTag[IngredientTag.PROTEIN].orEmpty()
        val basisLbm = effectiveLbm ?: (safeWeight * 0.80)
        val targetProteinG = (basisLbm * 2.1).roundToInt()
        val currentProteinSplits = proteinItems.sumOf { activeDoseCount(it) }
        if (targetProteinG >= 165 && (proteinItems.isEmpty() || currentProteinSplits < 2)) {
            result += PersonalizedStackAdvice(
                id = "dose_protein_lbm",
                priority = AdvicePriority.INFO,
                category = AdviceCategory.BODY_SCALING,
                targetTag = IngredientTag.PROTEIN,
                suggestedDailyDose = 2.0,
                suggestedUnit = SupplementUnit.SCOOP,
                suggestedSplitCount = 2,
                titleUk = "Ціль білка ~$targetProteinG г/день → 2 скупи протеїну",
                titleEn = "Daily protein target ~$targetProteinG g → 2 scoops/day",
                summaryUk = "При високій сухій масі добрати ~$targetProteinG г лише їжею важко; 2 скупи (~45–50 г білка) закривають добову норму.",
                summaryEn = "Hitting ~$targetProteinG g/day from whole food alone is tough; 2 scoops (~45–50 g protein) reliably closes the gap.",
                reasonDataUk = "Розрахунок 2.1 г/кг від $lbmText → $targetProteinG г білка/день (зараз у графіку: $currentProteinSplits скуп.).",
                reasonDataEn = "Calculated at 2.1 g/kg on $lbmTextEn → $targetProteinG g/day (currently scheduled: $currentProteinSplits dose/d)."
            )
        }

        // 3. Vitamin D3 (25-OH lab deficiency OR 100+ kg body-fat sequestration)
        val vitDMarker = latestMarkers["VITAMIN_D"]
        val d3Items = byTag[IngredientTag.VITAMIN_D3].orEmpty()
        val currentD3Iu = d3Items.sumOf { sw ->
            val raw = dailyScheduledTotal(sw)
            if (sw.item.unit == SupplementUnit.MCG) raw * 40.0 else raw
        }
        if (vitDMarker != null && vitDMarker.value < 45.0) {
            val isDeficient = vitDMarker.value < 30.0
            result += PersonalizedStackAdvice(
                id = "lab_vit_d_low",
                priority = if (isDeficient) AdvicePriority.HIGH else AdvicePriority.MEDIUM,
                category = AdviceCategory.LAB_DEFICIENCY,
                targetTag = IngredientTag.VITAMIN_D3,
                titleUk = if (isDeficient) "Дефіцит Вітаміну D: ${vitDMarker.value} нг/мл"
                else "Вітамін D нижче спорт-оптимуму: ${vitDMarker.value} нг/мл",
                titleEn = if (isDeficient) "Vitamin D deficiency: ${vitDMarker.value} ng/mL"
                else "Vitamin D below athlete optimum: ${vitDMarker.value} ng/mL",
                summaryUk = "Ціль для атлета — 50–75 нг/мл. Узгодь із лікарем корекційну дозу D3 з їжею + K2 (MK-7) та Магній, і перездай 25-OH через 8–12 тижнів.",
                summaryEn = "Athlete target is 50–75 ng/mL. Discuss a corrective D3 dose with your doctor alongside K2 + Magnesium, and re-test in 8–12 weeks.",
                reasonDataUk = "Аналіз від $latestReportDate: 25-OH D = ${vitDMarker.value} ${vitDMarker.unit} • вага ${safeWeight.roundToInt()} кг • у стеку ${currentD3Iu.roundToInt()} МО.",
                reasonDataEn = "Lab ($latestReportDate): 25-OH D = ${vitDMarker.value} ${vitDMarker.unit} • weight ${safeWeight.roundToInt()} kg • stack ${currentD3Iu.roundToInt()} IU."
            )
        } else if (safeWeight >= 95.0 && (bodyFatPercent == null || bodyFatPercent >= 18.0) && d3Items.isNotEmpty() && currentD3Iu < 3500.0) {
            result += PersonalizedStackAdvice(
                id = "dose_d3_weight",
                priority = AdvicePriority.INFO,
                category = AdviceCategory.BODY_SCALING,
                targetTag = IngredientTag.VITAMIN_D3,
                suggestedDailyDose = 4000.0,
                suggestedUnit = SupplementUnit.IU,
                suggestedSplitCount = 1,
                titleUk = "D3 при вазі ${safeWeight.roundToInt()} кг: тримай ~4000 МО",
                titleEn = "D3 at ${safeWeight.roundToInt()} kg: consider ~4000 IU",
                summaryUk = "Жиророзчинний D3 частково депонується в тканинах при масі 95+ кг; для утримання 50+ нг/мл часто потрібно ~4000 МО (перевір по аналізу 25-OH).",
                summaryEn = "Fat-soluble D3 distributes into larger tissue mass above 95 kg; ~4000 IU is common maintenance (verify via 25-OH lab).",
                reasonDataUk = "Вага ${safeWeight.roundToInt()} кг" + (bodyFatPercent?.let { String.format(Locale.US, ", %.1f%% жиру", it) } ?: "") + " • зараз у стеку ${currentD3Iu.roundToInt()} МО.",
                reasonDataEn = "Weight ${safeWeight.roundToInt()} kg" + (bodyFatPercent?.let { String.format(Locale.US, ", %.1f%% fat", it) } ?: "") + " • current stack ${currentD3Iu.roundToInt()} IU."
            )
        }

        // 4. Low Testosterone root-cause audit across Sleep, RHR, Body Fat, and Micronutrients
        val testTotal = latestMarkers["TESTOSTERONE_TOTAL"]
        val testFree = latestMarkers["TESTOSTERONE_FREE"]
        if ((testTotal != null && testTotal.value < 14.0) || (testFree != null && testFree.value < 10.0)) {
            val sleep7d = readiness?.avgSleep7dMinutes
            val driversUk = buildList {
                if (sleep7d != null && sleep7d < 400) add("недосип (${sleep7d / 60}г ${sleep7d % 60}хв)")
                if (vitDMarker != null && vitDMarker.value < 35.0) add("низький D3 (${vitDMarker.value})")
                if (bodyFatPercent != null && bodyFatPercent >= 23.0) add("% жиру (${String.format(Locale.US, "%.1f", bodyFatPercent)}%)")
                if (readiness?.status == ReadinessStatus.LOW) add("високе навантаження RHR / сну")
            }
            val driversEn = buildList {
                if (sleep7d != null && sleep7d < 400) add("short sleep (${sleep7d / 60}h ${sleep7d % 60}m)")
                if (vitDMarker != null && vitDMarker.value < 35.0) add("low D3 (${vitDMarker.value})")
                if (bodyFatPercent != null && bodyFatPercent >= 23.0) add("body fat (${String.format(Locale.US, "%.1f", bodyFatPercent)}%)")
                if (readiness?.status == ReadinessStatus.LOW) add("elevated RHR / sleep strain")
            }
            val causeStrUk = if (driversUk.isNotEmpty()) driversUk.joinToString(", ") else "перевір ЛГ, ФСГ, ГСПГ, Пролактин, Естрадіол, ТТГ"
            val causeStrEn = if (driversEn.isNotEmpty()) driversEn.joinToString(", ") else "verify LH, FSH, SHBG, Prolactin, Estradiol, TSH"

            result += PersonalizedStackAdvice(
                id = "lab_low_testosterone_audit",
                priority = AdvicePriority.HIGH,
                category = AdviceCategory.LAB_DEFICIENCY,
                targetTag = IngredientTag.ZINC,
                titleUk = "Знижений Тестостерон — аудит першопричин",
                titleEn = "Suboptimal Testosterone — root-cause audit",
                summaryUk = "Замість «тестобустерів» закрий базові дефіцити (сон 7.5+ год, D3, Цинк 25 мг, Магній 400 мг) та обговори з ендокринологом панель ЛГ/ФСГ/ГСПГ/Пролактин/E2.",
                summaryEn = "Skip unproven boosters: fix core drivers (7.5h+ sleep, D3, Zinc, Magnesium) and review LH/FSH/SHBG/Prolactin/E2 with an endocrinologist.",
                reasonDataUk = "Тест заг.: ${testTotal?.value ?: "—"} ${testTotal?.unit ?: ""} • Фактори з твоїх даних: $causeStrUk.",
                reasonDataEn = "Total T: ${testTotal?.value ?: "—"} ${testTotal?.unit ?: ""} • Signals in your data: $causeStrEn."
            )
        }

        // 5. Strength-athlete false-positive lab guard (Creatinine + Cystatin C, AST/ALT + GGT)
        val creatMarker = latestMarkers["CREATININE"]
        if (creatMarker != null && creatMarker.value > 106.0 && (safeWeight >= 95.0 || creatineItems.isNotEmpty()) && latestMarkers["CYSTATIN_C"] == null) {
            result += PersonalizedStackAdvice(
                id = "lab_creatinine_cystatin_guard",
                priority = AdvicePriority.INFO,
                category = AdviceCategory.LAB_DEFICIENCY,
                targetTag = IngredientTag.CREATINE,
                titleUk = "Креатинін ${creatMarker.value} — перевір Цистатин C",
                titleEn = "Creatinine ${creatMarker.value} — confirm via Cystatin C",
                summaryUk = "Велика м'язова маса та 10 г креатину дають хибно завищений Креатинін. Цистатин C оцінює нирки незалежно від м'язів і добавок.",
                summaryEn = "High muscle mass and creatine intake frequently raise serum Creatinine harmlessly. Cystatin C measures true kidney filtration.",
                reasonDataUk = "Креатинін ${creatMarker.value} ${creatMarker.unit} при вазі ${safeWeight.roundToInt()} кг і прийомі креатину.",
                reasonDataEn = "Creatinine ${creatMarker.value} ${creatMarker.unit} with ${safeWeight.roundToInt()} kg body mass and creatine use."
            )
        }

        val astMarker = latestMarkers["AST"]
        val altMarker = latestMarkers["ALT"]
        val workoutWithin48hBeforeLab = latestReportDate != null && lastWorkoutAt != null &&
            ChronoUnit.DAYS.between(lastWorkoutAt.atZone(java.time.ZoneId.systemDefault()).toLocalDate(), latestReportDate) in 0..2
        if (((astMarker != null && astMarker.value in 41.0..120.0) || (altMarker != null && altMarker.value in 42.0..120.0)) &&
            (workoutWithin48hBeforeLab || latestMarkers["GGT"] == null)
        ) {
            result += PersonalizedStackAdvice(
                id = "lab_ast_alt_workout_guard",
                priority = AdvicePriority.INFO,
                category = AdviceCategory.LAB_DEFICIENCY,
                targetTag = null,
                titleUk = "Помірно підвищені АСТ/АЛТ — можливий слід від залу",
                titleEn = "Mild AST/ALT elevation — check training timing & GGT",
                summaryUk = "Силові тренування за <48 год до крові піднімають АСТ/АЛТ через мікротравми м'язів. Перевір ГГТ (печінка) й перездай після 48 год відпочинку.",
                summaryEn = "Heavy workouts <48h before blood draws elevate AST/ALT from muscle turnover. Check GGT and re-test after 48h rest.",
                reasonDataUk = "АСТ ${astMarker?.value ?: "—"} / АЛТ ${altMarker?.value ?: "—"} (звіт $latestReportDate).",
                reasonDataEn = "AST ${astMarker?.value ?: "—"} / ALT ${altMarker?.value ?: "—"} (report $latestReportDate)."
            )
        }

        // 6. Active activity / sweating -> Electrolytes & Magnesium scaling
        val recent7Vitals = vitals.filter { it.deletedAt == null }.takeLast(7)
        val avgActiveKcal7 = recent7Vitals.mapNotNull { it.activeKcal }.takeIf { it.isNotEmpty() }?.average() ?: 0.0
        val hasElectrolytes = byTag.containsKey(IngredientTag.ELECTROLYTES)
        if (avgActiveKcal7 >= 500.0 && !hasElectrolytes) {
            result += PersonalizedStackAdvice(
                id = "act_electrolytes",
                priority = AdvicePriority.INFO,
                category = AdviceCategory.ACTIVITY_RECOVERY,
                targetTag = IngredientTag.ELECTROLYTES,
                titleUk = "Висока витрата енергії (~${avgActiveKcal7.roundToInt()} ккал/д) — додай електроліти",
                titleEn = "High output (~${avgActiveKcal7.roundToInt()} active kcal/d) — add Electrolytes",
                summaryUk = "При регулярному потінні на тренуваннях і ходьбі електроліти (Na/K/Mg) без цукру тримають працездатність і попереджають судоми.",
                summaryEn = "With high daily sweat and training output, sugar-free electrolytes help maintain performance and prevent cramping.",
                reasonDataUk = "Середня активність з годинника за 7 дн.: ${avgActiveKcal7.roundToInt()} актив. ккал/день.",
                reasonDataEn = "7-day watch average: ${avgActiveKcal7.roundToInt()} active kcal/day."
            )
        }

        // 7. Sleep / Readiness recovery alert
        if (readiness != null && (readiness.status == ReadinessStatus.LOW || (readiness.avgSleep7dMinutes ?: 999) < 390)) {
            val scoreLabel = readiness.score0To100?.let { "$it%" } ?: "—"
            result += PersonalizedStackAdvice(
                id = "vitals_recovery_sleep_guard",
                priority = AdvicePriority.MEDIUM,
                category = AdviceCategory.ACTIVITY_RECOVERY,
                targetTag = IngredientTag.MAGNESIUM,
                titleUk = "Готовність $scoreLabel — фокус на вечірній релакс",
                titleEn = "Readiness $scoreLabel — prioritize evening recovery",
                summaryUk = "Просадка сну або підвищений RHR / дихання. Прибери кофеїн після 13:00, підтримай вечірній Магній (400–500 мг) або Гліцин/L-Теанін.",
                summaryEn = "Low sleep or elevated RHR / breathing strain detected. Cut caffeine early and prioritize bedtime Magnesium (400–500 mg) / Glycine.",
                reasonDataUk = "Індекс готовності $scoreLabel • сер. сон 7д: ${readiness.avgSleep7dMinutes?.let { "${it / 60}г ${it % 60}хв" } ?: "—"}.",
                reasonDataEn = "Readiness $scoreLabel • 7d avg sleep: ${readiness.avgSleep7dMinutes?.let { "${it / 60}h ${it % 60}m" } ?: "—"}."
            )
        }

        // 8. Active Health Events (Illness & Medications / Antibiotics)
        val today = LocalDate.now()
        val activeEvents = healthEvents.filter { ev ->
            ev.deletedAt == null && (ev.endDate == null || !ev.endDate.isBefore(today))
        }
        val activeIllness = activeEvents.firstOrNull { it.type == HealthEventType.ILLNESS }
        if (activeIllness != null) {
            result += PersonalizedStackAdvice(
                id = "event_illness_protocol",
                priority = AdvicePriority.HIGH,
                category = AdviceCategory.HEALTH_EVENT,
                targetTag = IngredientTag.VITAMIN_C,
                titleUk = "Хвороба («${activeIllness.title}») — режим відновлення",
                titleEn = "Active illness («${activeIllness.title}») — recovery mode",
                summaryUk = "Постав передтрен на паузу; фокус на воді, сні, Вітаміні D3, Цинку з їжею та Вітаміні C (поділеному впродовж дня).",
                summaryEn = "Pause pre-workouts; focus on hydration, sleep, Vitamin D3, Zinc with food, and split Vitamin C.",
                reasonDataUk = "Активна подія з ${activeIllness.startDate}: тяжкість ${activeIllness.severity ?: "—"}/5.",
                reasonDataEn = "Active event since ${activeIllness.startDate}: severity ${activeIllness.severity ?: "—"}/5."
            )
        }

        val medEvent = activeEvents.firstOrNull { it.type == HealthEventType.MEDICATION_COURSE }
        val activeRx = emrPrescriptions.filter { rx ->
            rx.deletedAt == null && (rx.endDate == null || !rx.endDate.isBefore(today))
        }
        val activeAntibioticRx = activeRx.firstOrNull { rx ->
            val str = "${rx.medicationName} ${rx.activeIngredient.orEmpty()}".lowercase()
            listOf("антибіот", "antibiot", "амокси", "amoxi", "аугментин", "азитро", "azithro", "докси", "doxy", "ципро", "cipro", "левоф", "levo")
                .any { it in str }
        }
        if (medEvent != null || activeRx.isNotEmpty()) {
            val combined = buildString {
                if (medEvent != null) append("${medEvent.title} ${medEvent.medications.orEmpty()} ")
                activeRx.forEach { append("${it.medicationName} ${it.activeIngredient.orEmpty()} ") }
            }.lowercase()
            val isAntibiotic = activeAntibioticRx != null || listOf("антибіот", "antibiot", "амокси", "amoxi", "аугментин", "азитро", "azithro", "докси", "doxy", "ципро", "cipro", "левоф", "levo")
                .any { it in combined }
            val sourceLabel = activeAntibioticRx?.medicationName ?: medEvent?.medications ?: medEvent?.title ?: activeRx.first().medicationName
            val sourceSince = activeAntibioticRx?.startDate ?: medEvent?.startDate ?: activeRx.first().startDate
            result += PersonalizedStackAdvice(
                id = "event_med_spacing",
                priority = AdvicePriority.HIGH,
                category = AdviceCategory.HEALTH_EVENT,
                targetTag = IngredientTag.PROBIOTICS,
                titleUk = if (isAntibiotic) "Курс антибіотиків: рознеси мінерали на 2–4 год!"
                else "Курс ліків («$sourceLabel»): перевір інтервали",
                titleEn = if (isAntibiotic) "Antibiotic course: space minerals 2–4h apart!"
                else "Medication course («$sourceLabel»): check timing",
                summaryUk = if (isAntibiotic) "Антибіотики блокуються Цинком, Магнієм, Кальцієм та Залізом і навпаки. Приймай мінерали мінімум за 2–4 год до/після пігулки та додай Пробіотик у проміжку."
                else "Не змішуй ліки в один прийом із мінералами чи Псиліумом — витримуй паузу ≥ 2 год.",
                summaryEn = if (isAntibiotic) "Minerals (Zinc, Mg, Calcium, Iron) bind antibiotics and cut efficacy. Separate by 2–4h and add Probiotics between doses."
                else "Separate medications by ≥2 hours from minerals and fiber supplements.",
                reasonDataUk = "Активний курс ліків: $sourceLabel з $sourceSince.",
                reasonDataEn = "Active medication course: $sourceLabel since $sourceSince."
            )
        }

        // 9. Active Joint / Tendon Pain Protocol
        val jointZones = setOf(
            BodyZone.LEFT_SHOULDER, BodyZone.RIGHT_SHOULDER,
            BodyZone.LEFT_KNEE, BodyZone.RIGHT_KNEE,
            BodyZone.LEFT_ELBOW, BodyZone.RIGHT_ELBOW,
            BodyZone.LEFT_WRIST, BodyZone.RIGHT_WRIST,
            BodyZone.LEFT_HIP, BodyZone.RIGHT_HIP
        )
        val jointPain = activePainLogs
            .filter { it.deletedAt == null && it.painLevel1To10 >= 4 && it.bodyZone in jointZones }
            .maxByOrNull { it.painLevel1To10 }
        if (jointPain != null) {
            val hasCollagen = byTag.containsKey(IngredientTag.COLLAGEN)
            result += PersonalizedStackAdvice(
                id = "pain_joint_collagen",
                priority = AdvicePriority.MEDIUM,
                category = AdviceCategory.JOINT_PAIN,
                targetTag = IngredientTag.COLLAGEN,
                titleUk = "Біль у суглобах (${jointPain.painLevel1To10}/10) — протокол зв'язок",
                titleEn = "Joint/tendon pain (${jointPain.painLevel1To10}/10) — tendon protocol",
                summaryUk = if (hasCollagen) "Приймай Колаген 15 г + Вітамін C (~50 мг) за 45–60 хв до розминки проблемної зони; не забувай про Омега-3."
                else "Для відновлення сухожиль додай Колаген 15 г + Вітамін C за 45–60 хв до тренування та перевір достатність Омега-3.",
                summaryEn = "Take 15 g Collagen + ~50 mg Vitamin C 45–60 min before warm-up/rehab loading, alongside daily Omega-3.",
                reasonDataUk = "Локальний біль ${jointPain.painLevel1To10}/10 (${EnumDisplayLabels.bodyZone(jointPain.bodyZone, isUk = true)}) за останні 72 год.",
                reasonDataEn = "Logged pain ${jointPain.painLevel1To10}/10 (${EnumDisplayLabels.bodyZone(jointPain.bodyZone, isUk = false)}) in past 72h."
            )
        }

        return result.sortedBy {
            when (it.priority) {
                AdvicePriority.HIGH -> 0
                AdvicePriority.MEDIUM -> 1
                AdvicePriority.INFO -> 2
            }
        }
    }

    private fun buildLatestMarkerMap(reports: List<LabReportWithMarkers>): Map<String, LabMarkerEntity> {
        val map = mutableMapOf<String, LabMarkerEntity>()
        val sorted = reports
            .filter { it.report.deletedAt == null }
            .sortedByDescending { it.report.reportDate }
        for (rwm in sorted) {
            for (m in rwm.markers) {
                if (m.deletedAt == null && m.markerCode !in map) {
                    map[m.markerCode] = m
                }
            }
        }
        return map
    }

    private fun dailyScheduledTotal(sw: SupplementWithSchedules): Double {
        val count = activeDoseCount(sw).coerceAtLeast(1)
        return sw.item.defaultDose * count
    }

    private fun activeDoseCount(sw: SupplementWithSchedules): Int =
        sw.schedules.count { it.enabled && it.deletedAt == null }
}
