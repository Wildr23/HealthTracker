package com.gymtracker.app.domain

enum class LabPanelCategory {
    HORMONES,
    VITAMINS_MINERALS,
    LIVER_KIDNEY,
    LIPIDS_METABOLIC,
    BLOOD_INFLAMMATION
}

enum class MarkerZone {
    BELOW_LAB,
    BELOW_OPT,
    OPTIMAL,
    ABOVE_OPT,
    ABOVE_LAB
}

data class LabMarkerSpec(
    val code: String,
    val nameUk: String,
    val nameEn: String,
    val panel: LabPanelCategory,
    val unit: String,
    val labRefMin: Double?,
    val labRefMax: Double?,
    val athleteOptMin: Double?,
    val athleteOptMax: Double?,
    val noteUk: String,
    val noteEn: String
)

object LabReferenceCatalog {

    val catalog: List<LabMarkerSpec> = listOf(
        // HORMONES
        LabMarkerSpec(
            code = "TESTOSTERONE_TOTAL",
            nameUk = "Тестостерон загальний",
            nameEn = "Total Testosterone",
            panel = LabPanelCategory.HORMONES,
            unit = "nmol/L",
            labRefMin = 8.6,
            labRefMax = 29.0,
            athleteOptMin = 17.0,
            athleteOptMax = 28.0,
            noteUk = "Здавати вранці 08:00–10:00 натще. Сильний зв'язок зі сном, стресом і калорійністю.",
            noteEn = "Draw 08:00–10:00 AM fasted. Strongly tracks sleep, stress, and energy balance."
        ),
        LabMarkerSpec(
            code = "TESTOSTERONE_FREE",
            nameUk = "Тестостерон вільний (розрах.)",
            nameEn = "Free Testosterone",
            panel = LabPanelCategory.HORMONES,
            unit = "pg/mL",
            labRefMin = 4.5,
            labRefMax = 42.0,
            athleteOptMin = 12.0,
            athleteOptMax = 30.0,
            noteUk = "Найкраще оцінювати разом із Загальним Тестостероном і ГСПГ (SHBG).",
            noteEn = "Best interpreted alongside Total Testosterone and SHBG."
        ),
        LabMarkerSpec(
            code = "SHBG",
            nameUk = "ГСПГ (SHBG)",
            nameEn = "SHBG",
            panel = LabPanelCategory.HORMONES,
            unit = "nmol/L",
            labRefMin = 18.3,
            labRefMax = 54.1,
            athleteOptMin = 20.0,
            athleteOptMax = 42.0,
            noteUk = "Високий ГСПГ зв'язує вільний тестостерон; низький часто буває при інсулінорезистентності.",
            noteEn = "High SHBG lowers free T; very low SHBG can signal insulin resistance."
        ),
        LabMarkerSpec(
            code = "LH",
            nameUk = "ЛГ (Лютеїнізуючий гормон)",
            nameEn = "LH",
            panel = LabPanelCategory.HORMONES,
            unit = "mIU/mL",
            labRefMin = 1.7,
            labRefMax = 8.6,
            athleteOptMin = 2.5,
            athleteOptMax = 7.0,
            noteUk = "Показує сигнал гіпофіза до вироблення тестостерону.",
            noteEn = "Shows pituitary signaling for endogenous testosterone production."
        ),
        LabMarkerSpec(
            code = "FSH",
            nameUk = "ФСГ",
            nameEn = "FSH",
            panel = LabPanelCategory.HORMONES,
            unit = "mIU/mL",
            labRefMin = 1.5,
            labRefMax = 12.4,
            athleteOptMin = 2.0,
            athleteOptMax = 8.0,
            noteUk = "Оцінюється в парі з ЛГ при перевірці гормональної осі.",
            noteEn = "Evaluated alongside LH for hypothalamic-pituitary-gonadal axis check."
        ),
        LabMarkerSpec(
            code = "ESTRADIOL",
            nameUk = "Естрадіол (E2)",
            nameEn = "Estradiol (E2)",
            panel = LabPanelCategory.HORMONES,
            unit = "pg/mL",
            labRefMin = 11.3,
            labRefMax = 43.2,
            athleteOptMin = 20.0,
            athleteOptMax = 38.0,
            noteUk = "У чоловіків важливий баланс: потрібен для суглобів, кісток, лібідо і кардіозахисту.",
            noteEn = "Vital in men for joint health, bone density, libido, and cardiovascular balance."
        ),
        LabMarkerSpec(
            code = "PROLACTIN",
            nameUk = "Пролактин",
            nameEn = "Prolactin",
            panel = LabPanelCategory.HORMONES,
            unit = "ng/mL",
            labRefMin = 4.0,
            labRefMax = 15.2,
            athleteOptMin = 4.5,
            athleteOptMax = 12.0,
            noteUk = "Стрес перед забором крові та недосип можуть штучно піднімати Пролактин.",
            noteEn = "Acute stress or poor sleep before blood draw can artificially elevate Prolactin."
        ),
        LabMarkerSpec(
            code = "TSH",
            nameUk = "ТТГ (Щитоподібна)",
            nameEn = "TSH",
            panel = LabPanelCategory.HORMONES,
            unit = "mIU/L",
            labRefMin = 0.27,
            labRefMax = 4.2,
            athleteOptMin = 0.8,
            athleteOptMax = 2.5,
            noteUk = "Відміняй Біотин / мультивітаміни за 48 год до аналізу, щоб не спотворити результат.",
            noteEn = "Pause Biotin at least 48h prior to avoid assay interference."
        ),

        // VITAMINS & MINERALS
        LabMarkerSpec(
            code = "VITAMIN_D",
            nameUk = "Вітамін D (25-OH)",
            nameEn = "Vitamin D (25-OH)",
            panel = LabPanelCategory.VITAMINS_MINERALS,
            unit = "ng/mL",
            labRefMin = 30.0,
            labRefMax = 100.0,
            athleteOptMin = 50.0,
            athleteOptMax = 75.0,
            noteUk = "Оптимум для атлета 50–75 нг/мл; у людей з вагою 95+ кг часто знижений через депонування.",
            noteEn = "Athlete sweet spot is 50–75 ng/mL; heavier athletes often require higher maintenance intake."
        ),
        LabMarkerSpec(
            code = "FERRITIN",
            nameUk = "Феритин",
            nameEn = "Ferritin",
            panel = LabPanelCategory.VITAMINS_MINERALS,
            unit = "ng/mL",
            labRefMin = 30.0,
            labRefMax = 400.0,
            athleteOptMin = 70.0,
            athleteOptMax = 200.0,
            noteUk = "Депо заліза; але може хибно рости при запаленні — дивись у парі з hs-CRP.",
            noteEn = "Iron storage marker; interpret alongside hs-CRP since inflammation raises ferritin."
        ),
        LabMarkerSpec(
            code = "VITAMIN_B12",
            nameUk = "Вітамін B12",
            nameEn = "Vitamin B12",
            panel = LabPanelCategory.VITAMINS_MINERALS,
            unit = "pg/mL",
            labRefMin = 197.0,
            labRefMax = 771.0,
            athleteOptMin = 400.0,
            athleteOptMax = 750.0,
            noteUk = "Енергія, еритропоез і нервова система.",
            noteEn = "Supports energy metabolism, red blood cells, and nerve function."
        ),
        LabMarkerSpec(
            code = "HOMOCYSTEINE",
            nameUk = "Гомоцистеїн",
            nameEn = "Homocysteine",
            panel = LabPanelCategory.VITAMINS_MINERALS,
            unit = "µmol/L",
            labRefMin = 5.0,
            labRefMax = 15.0,
            athleteOptMin = 5.5,
            athleteOptMax = 9.0,
            noteUk = "Маркер метилювання та судинного ризику; знижується при нормі B12/фолатів.",
            noteEn = "Methylation and vascular marker; optimal below 9 µmol/L."
        ),
        LabMarkerSpec(
            code = "MAGNESIUM",
            nameUk = "Магній (сироватка)",
            nameEn = "Magnesium",
            panel = LabPanelCategory.VITAMINS_MINERALS,
            unit = "mmol/L",
            labRefMin = 0.66,
            labRefMax = 1.07,
            athleteOptMin = 0.85,
            athleteOptMax = 1.02,
            noteUk = "У крові лише ~1% магнію тіла, тому тримай у верхній половині лабораторної норми.",
            noteEn = "Serum tracks ~1% of total body magnesium — aim for upper half of normal range."
        ),
        LabMarkerSpec(
            code = "ZINC",
            nameUk = "Цинк (сироватка)",
            nameEn = "Zinc",
            panel = LabPanelCategory.VITAMINS_MINERALS,
            unit = "µg/dL",
            labRefMin = 70.0,
            labRefMax = 120.0,
            athleteOptMin = 85.0,
            athleteOptMax = 115.0,
            noteUk = "Тривалий високий Цинк без контролю може витісняти Мідь.",
            noteEn = "Long-term high Zinc can lower Copper; verify balance on courses >6 weeks."
        ),
        LabMarkerSpec(
            code = "COPPER",
            nameUk = "Мідь (сироватка)",
            nameEn = "Copper",
            panel = LabPanelCategory.VITAMINS_MINERALS,
            unit = "µg/dL",
            labRefMin = 70.0,
            labRefMax = 140.0,
            athleteOptMin = 85.0,
            athleteOptMax = 125.0,
            noteUk = "Контролювати при курсах Цинку ≥25 мг.",
            noteEn = "Check alongside Zinc if supplementing ≥25 mg Zinc daily."
        ),
        LabMarkerSpec(
            code = "CALCIUM_IONIZED",
            nameUk = "Кальцій іонізований",
            nameEn = "Ionized Calcium",
            panel = LabPanelCategory.VITAMINS_MINERALS,
            unit = "mmol/L",
            labRefMin = 1.15,
            labRefMax = 1.32,
            athleteOptMin = 1.18,
            athleteOptMax = 1.28,
            noteUk = "Важливий маркер безпеки при високих дозах Вітаміну D3.",
            noteEn = "Safety check when running higher Vitamin D3 dosing."
        ),

        // LIVER & KIDNEY
        LabMarkerSpec(
            code = "ALT",
            nameUk = "АЛТ",
            nameEn = "ALT",
            panel = LabPanelCategory.LIVER_KIDNEY,
            unit = "U/L",
            labRefMin = 0.0,
            labRefMax = 41.0,
            athleteOptMin = 10.0,
            athleteOptMax = 35.0,
            noteUk = "Після важкого тренування за 24–48 год може тимчасово підніматися (перевіряй разом з ГГТ).",
            noteEn = "Heavy lifting within 48h can transiently raise ALT from muscle microtrauma; check GGT."
        ),
        LabMarkerSpec(
            code = "AST",
            nameUk = "АСТ",
            nameEn = "AST",
            panel = LabPanelCategory.LIVER_KIDNEY,
            unit = "U/L",
            labRefMin = 0.0,
            labRefMax = 40.0,
            athleteOptMin = 12.0,
            athleteOptMax = 35.0,
            noteUk = "Сильно реагує на тренування ніг/спини — здавай кров після 48 год відпочинку.",
            noteEn = "Rises after hard gym sessions; ideally pause heavy lifting for 48h before labs."
        ),
        LabMarkerSpec(
            code = "GGT",
            nameUk = "ГГТ (печінковий маркер)",
            nameEn = "GGT",
            panel = LabPanelCategory.LIVER_KIDNEY,
            unit = "U/L",
            labRefMin = 8.0,
            labRefMax = 61.0,
            athleteOptMin = 10.0,
            athleteOptMax = 30.0,
            noteUk = "Не реагує на м'язову крепатуру: якщо АСТ/АЛТ високі, а ГГТ в нормі — печінка в порядку.",
            noteEn = "Not affected by training soreness: normal GGT + mildly elevated AST/ALT points to muscle recovery."
        ),
        LabMarkerSpec(
            code = "BILIRUBIN_TOTAL",
            nameUk = "Білірубін загальний",
            nameEn = "Total Bilirubin",
            panel = LabPanelCategory.LIVER_KIDNEY,
            unit = "µmol/L",
            labRefMin = 3.4,
            labRefMax = 21.0,
            athleteOptMin = 5.0,
            athleteOptMax = 18.0,
            noteUk = "Функція жовчовиділення та розпад гемоглобіну.",
            noteEn = "Bile processing and liver clearance marker."
        ),
        LabMarkerSpec(
            code = "URIC_ACID",
            nameUk = "Сечова кислота",
            nameEn = "Uric Acid",
            panel = LabPanelCategory.LIVER_KIDNEY,
            unit = "µmol/L",
            labRefMin = 202.0,
            labRefMax = 416.0,
            athleteOptMin = 220.0,
            athleteOptMax = 360.0,
            noteUk = "Контроль пуринового обміну при високобілковому раціоні.",
            noteEn = "Important to watch on high-protein diets."
        ),
        LabMarkerSpec(
            code = "CREATININE",
            nameUk = "Креатинін",
            nameEn = "Creatinine",
            panel = LabPanelCategory.LIVER_KIDNEY,
            unit = "µmol/L",
            labRefMin = 62.0,
            labRefMax = 106.0,
            athleteOptMin = 70.0,
            athleteOptMax = 106.0,
            noteUk = "У атлетів 95+ кг та на курсі креатину буває хибно вище норми — точніше оцінювати за Цистатином C.",
            noteEn = "Often elevated from high muscle mass and creatine intake; confirm true GFR with Cystatin C."
        ),
        LabMarkerSpec(
            code = "CYSTATIN_C",
            nameUk = "Цистатин C (точна нирки)",
            nameEn = "Cystatin C",
            panel = LabPanelCategory.LIVER_KIDNEY,
            unit = "mg/L",
            labRefMin = 0.61,
            labRefMax = 0.95,
            athleteOptMin = 0.61,
            athleteOptMax = 0.92,
            noteUk = "Золотий стандарт оцінки нирок для атлетів: НЕ залежить від м'язової маси чи креатину.",
            noteEn = "Gold-standard kidney marker for lifters — independent of muscle mass and creatine."
        ),

        // LIPIDS & METABOLIC
        LabMarkerSpec(
            code = "LDL",
            nameUk = "ЛПНЩ («поганий» холестерин)",
            nameEn = "LDL Cholesterol",
            panel = LabPanelCategory.LIPIDS_METABOLIC,
            unit = "mmol/L",
            labRefMin = 0.0,
            labRefMax = 3.0,
            athleteOptMin = 1.0,
            athleteOptMax = 2.6,
            noteUk = "Оцінюй у парі з ЛПВЩ, Тригліцеридами та ApoB.",
            noteEn = "Evaluate alongside HDL, Triglycerides, and ApoB."
        ),
        LabMarkerSpec(
            code = "HDL",
            nameUk = "ЛПВЩ («хороший» холестерин)",
            nameEn = "HDL Cholesterol",
            panel = LabPanelCategory.LIPIDS_METABOLIC,
            unit = "mmol/L",
            labRefMin = 1.0,
            labRefMax = 2.5,
            athleteOptMin = 1.3,
            athleteOptMax = 2.2,
            noteUk = "Покращується кардіонавантаженням і Омега-3.",
            noteEn = "Supported by regular aerobic conditioning and Omega-3 intake."
        ),
        LabMarkerSpec(
            code = "TRIGLYCERIDES",
            nameUk = "Тригліцериди",
            nameEn = "Triglycerides",
            panel = LabPanelCategory.LIPIDS_METABOLIC,
            unit = "mmol/L",
            labRefMin = 0.0,
            labRefMax = 1.7,
            athleteOptMin = 0.4,
            athleteOptMax = 1.1,
            noteUk = "Чутливі до простих вуглеводів, алкоголю та Омега-3.",
            noteEn = "Responsive to refined carbs, alcohol, and EPA/DHA intake."
        ),
        LabMarkerSpec(
            code = "APOB",
            nameUk = "Аполіпопротеїн B (ApoB)",
            nameEn = "ApoB",
            panel = LabPanelCategory.LIPIDS_METABOLIC,
            unit = "g/L",
            labRefMin = 0.55,
            labRefMax = 1.25,
            athleteOptMin = 0.55,
            athleteOptMax = 0.90,
            noteUk = "Найточніший прямий маркер атерогенного ризику.",
            noteEn = "Best single marker of atherogenic particle burden."
        ),
        LabMarkerSpec(
            code = "GLUCOSE",
            nameUk = "Глюкоза натще",
            nameEn = "Fasting Glucose",
            panel = LabPanelCategory.LIPIDS_METABOLIC,
            unit = "mmol/L",
            labRefMin = 3.9,
            labRefMax = 5.9,
            athleteOptMin = 4.2,
            athleteOptMax = 5.2,
            noteUk = "Здавати суворо натще вранці.",
            noteEn = "Fasted morning measurement."
        ),
        LabMarkerSpec(
            code = "INSULIN",
            nameUk = "Інсулін натще",
            nameEn = "Fasting Insulin",
            panel = LabPanelCategory.LIPIDS_METABOLIC,
            unit = "µU/mL",
            labRefMin = 2.6,
            labRefMax = 24.9,
            athleteOptMin = 2.5,
            athleteOptMax = 8.0,
            noteUk = "У нормі ≤ 8 µU/mL; разом із глюкозою показує чутливість до інсуліну.",
            noteEn = "Optimal ≤ 8 µU/mL; combined with glucose reflects insulin sensitivity."
        ),
        LabMarkerSpec(
            code = "HBA1C",
            nameUk = "Глікований гемоглобін (HbA1c)",
            nameEn = "HbA1c",
            panel = LabPanelCategory.LIPIDS_METABOLIC,
            unit = "%",
            labRefMin = 4.0,
            labRefMax = 5.7,
            athleteOptMin = 4.5,
            athleteOptMax = 5.3,
            noteUk = "Середній рівень цукру за останні ~3 місяці.",
            noteEn = "Reflects ~90-day average blood glucose."
        ),

        // BLOOD & INFLAMMATION
        LabMarkerSpec(
            code = "HEMOGLOBIN",
            nameUk = "Гемоглобін (ЗАК)",
            nameEn = "Hemoglobin",
            panel = LabPanelCategory.BLOOD_INFLAMMATION,
            unit = "g/L",
            labRefMin = 130.0,
            labRefMax = 175.0,
            athleteOptMin = 140.0,
            athleteOptMax = 165.0,
            noteUk = "Перенос кисню до м'язів.",
            noteEn = "Primary oxygen carrier for endurance and recovery."
        ),
        LabMarkerSpec(
            code = "HS_CRP",
            nameUk = "C-реактивний білок (hs-CRP)",
            nameEn = "hs-CRP",
            panel = LabPanelCategory.BLOOD_INFLAMMATION,
            unit = "mg/L",
            labRefMin = 0.0,
            labRefMax = 5.0,
            athleteOptMin = 0.0,
            athleteOptMax = 1.0,
            noteUk = "Маркер системного запалення; може підніматись при ГРВІ або важкій крепатурі.",
            noteEn = "Systemic inflammation marker; transiently rises with illness or intense DOMS."
        )
    )

    fun findByCode(code: String): LabMarkerSpec? = catalog.firstOrNull { it.code == code }

    fun byPanel(panel: LabPanelCategory): List<LabMarkerSpec> = catalog.filter { it.panel == panel }

    fun evaluateZone(
        value: Double,
        labMin: Double?,
        labMax: Double?,
        optMin: Double?,
        optMax: Double?
    ): MarkerZone {
        if (labMin != null && value < labMin) return MarkerZone.BELOW_LAB
        if (labMax != null && value > labMax) return MarkerZone.ABOVE_LAB
        if (optMin != null && value < optMin) return MarkerZone.BELOW_OPT
        if (optMax != null && value > optMax) return MarkerZone.ABOVE_OPT
        return MarkerZone.OPTIMAL
    }
}
