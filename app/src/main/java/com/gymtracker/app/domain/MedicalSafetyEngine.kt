package com.gymtracker.app.domain

import com.gymtracker.app.data.db.AllergyRecordEntity
import com.gymtracker.app.data.db.AllergyType
import com.gymtracker.app.data.db.MedicalPrescriptionEntity
import com.gymtracker.app.data.db.SupplementWithSchedules
import java.util.regex.Pattern

enum class MedicalSafetySeverity {
    CRITICAL,
    WARNING,
    INFO
}

data class MedicalSafetyAlert(
    val id: String,
    val severity: MedicalSafetySeverity,
    val titleUk: String,
    val titleEn: String,
    val detailUk: String,
    val detailEn: String
)

object MedicalSafetyEngine {

    private val antibioticKeywords = listOf(
        "амокси", "аугментин", "азитро", "сумамед", "докси", "юнідокс",
        "ципро", "левофлокс", "фторхінол", "цефік", "цефтр", "метронідазол",
        "amoxi", "augmentin", "azithro", "doxy", "cipro", "levo", "antibiot"
    )
    private val penicillinFamily = listOf("пеніцил", "penicill", "амокси", "amoxi", "аугментин", "augmentin", "ампіцил")
    private val nsaidKeywords = listOf("ібупроф", "нурофен", "диклофенак", "олфен", "німесил", "німесул", "мелоксикам", "ibuprofen", "diclofenac", "nimesulid")
    private val thyroidKeywords = listOf("еутирокс", "тироксин", "левотироксин", "levothyrox", "l-thyrox")
    private val statinKeywords = listOf("статин", "аторва", "розува", "крестор", "statin", "rosuva", "atorva")
    private val anticoagulantRx = word("варфарин|ксарелто|еліквіс|прадакса|клопідогрел[\\p{L}]*|аспірин|кардіомагніл|warfarin|rivaroxaban|apixaban|clopidogrel|aspirin")
    private val ssriRx = word("сертралін|есциталопрам|ципралекс|флуоксетин|пароксетин|венлафаксин|дулоксетин|sertraline|escitalopram|fluoxetine|paroxetine|venlafaxine|duloxetine")
    private val aceArbRx = word("лізиноприл|еналаприл|периндоприл|раміприл|лозартан|валсартан|телмісартан|lisinopril|enalapril|perindopril|ramipril|losartan|valsartan|telmisartan")
    private val ppiRx = word("омепразол|омез|пантопразол|нольпаза|езомепразол|рабепразол|omeprazole|pantoprazole|esomeprazole|rabeprazole")

    private fun word(pattern: String): Regex =
        Pattern.compile("(?<![\\p{L}\\p{N}])($pattern)(?![\\p{L}\\p{N}])", Pattern.CASE_INSENSITIVE or Pattern.UNICODE_CASE).toRegex()

    fun evaluatePrescription(
        medicationName: String,
        activeIngredient: String?,
        allergies: List<AllergyRecordEntity>,
        stack: List<SupplementWithSchedules>
    ): List<MedicalSafetyAlert> {
        val alerts = mutableListOf<MedicalSafetyAlert>()
        val combined = listOfNotNull(
            medicationName,
            activeIngredient,
            PrescriptionTextParser.inferActiveIngredient(medicationName)
        ).joinToString(" ").lowercase()

        // 1. Allergy / Intolerance / Side-effect cross-check
        for (allergy in allergies.filter { it.deletedAt == null }) {
            val sub = allergy.substanceName.trim().lowercase()
            if (sub.length < 3) continue
            val directHit = sub in combined || (sub.length >= 5 && combined.contains(sub.take(5)))
            val crossPenicillin = (penicillinFamily.any { it in sub } && penicillinFamily.any { it in combined })
            if (directHit || crossPenicillin) {
                val isCritical = allergy.type == AllergyType.DRUG_ALLERGY
                alerts += MedicalSafetyAlert(
                    id = "allergy_${allergy.id}",
                    severity = if (isCritical) MedicalSafetySeverity.CRITICAL else MedicalSafetySeverity.WARNING,
                    titleUk = if (isCritical) "АЛЕРГІЯ: ${allergy.substanceName}" else "Побічна реакція: ${allergy.substanceName}",
                    titleEn = if (isCritical) "ALLERGY ALERT: ${allergy.substanceName}" else "Side effect history: ${allergy.substanceName}",
                    detailUk = "Зафіксована реакція («${allergy.reaction}»). Узгодь заміну з лікарем перед прийомом!",
                    detailEn = "Recorded reaction («${allergy.reaction}»). Verify alternative with your doctor before taking!"
                )
            }
        }

        // 2. Stack compatibility rules
        val stackTags = stack.map { SupplementInteractionEngine.classify(it.item) }.toSet()
        val hasMinerals = anyIn(stackTags, IngredientTag.ZINC, IngredientTag.MAGNESIUM, IngredientTag.CALCIUM, IngredientTag.IRON)
        val hasProbiotics = IngredientTag.PROBIOTICS in stackTags

        if (antibioticKeywords.any { it in combined }) {
            if (hasMinerals) {
                alerts += MedicalSafetyAlert(
                    id = "rx_abx_minerals",
                    severity = MedicalSafetySeverity.WARNING,
                    titleUk = "Рознеси антибіотик і мінерали (Цинк/Mg/Ca/Fe) на ≥ 2–4 год",
                    titleEn = "Space antibiotic & minerals (Zinc/Mg/Ca/Fe) by ≥ 2–4h",
                    detailUk = "Іони металів блокують всмоктування антибіотика та знижують його ефективність.",
                    detailEn = "Polyvalent minerals bind antibiotics in the gut and reduce efficacy."
                )
            }
            if (!hasProbiotics) {
                alerts += MedicalSafetyAlert(
                    id = "rx_abx_probiotic",
                    severity = MedicalSafetySeverity.INFO,
                    titleUk = "Підтримка ШКТ: додай пробіотик у проміжку",
                    titleEn = "Gut support: add a probiotic spaced from doses",
                    detailUk = "Приймай пробіотик (напр. Saccharomyces boulardii) мінімум за 2–3 год від антибіотика.",
                    detailEn = "Take a probiotic ≥2–3h away from the antibiotic dose to protect gut flora."
                )
            }
        }

        if (thyroidKeywords.any { it in combined }) {
            alerts += MedicalSafetyAlert(
                id = "rx_thyroid_timing",
                severity = MedicalSafetySeverity.WARNING,
                titleUk = "Суворо натще за 30–60 хв до кави/їжі та 4 год від мінералів",
                titleEn = "Take strictly fasted 30–60m pre-coffee/food, 4h from minerals",
                detailUk = "Залізо, Кальцій, Магній та кава різко знижують засвоєння Левотироксину.",
                detailEn = "Iron, Calcium, Magnesium and coffee markedly block Levothyroxine absorption."
            )
        }

        if (nsaidKeywords.any { it in combined }) {
            val omega = IngredientTag.OMEGA_3 in stackTags
            alerts += MedicalSafetyAlert(
                id = "rx_nsaid_stomach",
                severity = MedicalSafetySeverity.INFO,
                titleUk = "Приймай строго після їжі" + if (omega) " + увага з високою Омега-3" else "",
                titleEn = "Take strictly after food" + if (omega) " + watch high-dose Omega-3" else "",
                detailUk = "НПЗЗ подразнюють слизову шлунка; при високих дозах Омега-3 стеж за кровоточивістю.",
                detailEn = "NSAIDs irritate gastric mucosa; monitor bruising if combining with high Omega-3."
            )
        }

        if (statinKeywords.any { it in combined }) {
            alerts += MedicalSafetyAlert(
                id = "rx_statin_coq10",
                severity = MedicalSafetySeverity.INFO,
                titleUk = "Статин: розглянь CoQ10 (Убіхінол) 100–200 мг",
                titleEn = "Statin course: consider CoQ10 (Ubiquinol) 100–200 mg",
                detailUk = "Статини знижують ендогенний синтез CoQ10, що інколи дає м'язову втому.",
                detailEn = "Statins reduce endogenous CoQ10 synthesis, which can contribute to muscle fatigue."
            )
        }

        if (anticoagulantRx.containsMatchIn(combined)) {
            val thinners = anyIn(stackTags, IngredientTag.OMEGA_3, IngredientTag.CURCUMIN, IngredientTag.VITAMIN_E)
            val hasK2 = IngredientTag.VITAMIN_K2 in stackTags
            if (thinners || hasK2) {
                alerts += MedicalSafetyAlert(
                    id = "rx_anticoagulant_stack",
                    severity = MedicalSafetySeverity.WARNING,
                    titleUk = if (hasK2) "Антикоагулянт + Вітамін K2 / Омега-3: потрібен контроль лікаря" else "Антикоагулянт + високі Омега-3/Куркумін/E",
                    titleEn = if (hasK2) "Anticoagulant + Vitamin K2 / Omega-3: physician check advised" else "Anticoagulant + Omega-3/Curcumin/Vitamin E bleeding risk",
                    detailUk = "Вітамін K2 антагонізує варфарин, а Омега-3, Куркумін і Вітамін E підсилюють антикоагулянтний ефект.",
                    detailEn = "Vitamin K2 opposes warfarin while Omega-3, Curcumin, and Vitamin E add antiplatelet/bleeding effects."
                )
            }
        }

        if (ssriRx.containsMatchIn(combined) && IngredientTag.RHODIOLA in stackTags) {
            alerts += MedicalSafetyAlert(
                id = "rx_ssri_rhodiola",
                severity = MedicalSafetySeverity.WARNING,
                titleUk = "СІЗЗС/СІЗЗСН + Родіола: обережно з серотоніновими добавками",
                titleEn = "SSRI/SNRI + Rhodiola: monitor serotonergic stack",
                detailUk = "Поєднання антидепресантів із Родіолою чи 5-HTP/звіробоєм вимагає узгодження з лікарем.",
                detailEn = "Combining SSRIs/SNRIs with adaptogens like Rhodiola or 5-HTP should be cleared by your clinician."
            )
        }

        if (aceArbRx.containsMatchIn(combined) && anyIn(stackTags, IngredientTag.POTASSIUM, IngredientTag.ELECTROLYTES)) {
            alerts += MedicalSafetyAlert(
                id = "rx_ace_potassium",
                severity = MedicalSafetySeverity.WARNING,
                titleUk = "ІАПФ / БРА + Калій / Електроліти: ризик гіперкаліємії",
                titleEn = "ACEi / ARB + Potassium / Electrolytes: monitor serum potassium",
                detailUk = "Ці препарати затримують калій — уникай додаткового калію без контролю аналізу крові.",
                detailEn = "ACE inhibitors and ARBs retain potassium; avoid extra supplemental potassium unless ordered."
            )
        }

        if (ppiRx.containsMatchIn(combined)) {
            alerts += MedicalSafetyAlert(
                id = "rx_ppi_absorption",
                severity = MedicalSafetySeverity.INFO,
                titleUk = "ІПП (Омепразол/Пантопразол): стеж за B12, Магнієм і Залізом",
                titleEn = "PPI course: monitor Vitamin B12, Magnesium & Iron absorption",
                detailUk = "Тривале зниження кислотності шлунка погіршує засвоєння B12, Mg та негемового заліза.",
                detailEn = "Prolonged acid suppression can impair B12, Magnesium, and non-heme Iron uptake."
            )
        }

        return alerts
    }

    fun evaluatePrescription(
        rx: MedicalPrescriptionEntity,
        allergies: List<AllergyRecordEntity>,
        stack: List<SupplementWithSchedules>
    ): List<MedicalSafetyAlert> = evaluatePrescription(
        medicationName = rx.medicationName,
        activeIngredient = rx.activeIngredient,
        allergies = allergies,
        stack = stack
    )

    private fun anyIn(set: Set<IngredientTag>, vararg tags: IngredientTag): Boolean =
        tags.any { it in set }
}
