package com.gymtracker.app.domain

import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.regex.Pattern
import kotlin.math.round

enum class MedicalDocumentType {
    BLOOD_LAB,
    DOCTOR_VISIT,
    UNKNOWN
}

data class ParsedLabMarkerDraft(
    val markerCode: String,
    val value: Double,
    val rawUnit: String? = null,
    val convertedFromUnit: String? = null
)

data class ParsedLabReportDraft(
    val reportDate: LocalDate = LocalDate.now(),
    val labName: String? = null,
    val notes: String? = null,
    val markers: List<ParsedLabMarkerDraft> = emptyList(),
    val rawText: String = ""
)

object LabDocumentTextParser {

    private fun ci(pattern: String): Regex =
        Pattern.compile(pattern, Pattern.CASE_INSENSITIVE or Pattern.UNICODE_CASE).toRegex()

    private val labNameMatchers: List<Pair<Regex, String>> = listOf(
        ci("""smartlab|смартлаб|акредитація\s+за\s+стандартом\s+iso\s+15189""") to "SMARTLAB",
        ci("""он\s+лаб|on[\s\-]?clinic|он[\s\-]?кл[іи]н[іи]к|mclab""") to "ОН Клінік",
        ci("""медея|medeja""") to "Клініка Медея",
        ci("""артмед[іи]уз|artmediuz""") to "АРТМЕДІУЗ",
        ci("""invivo|(?<![\p{L}])інвіво(?![\p{L}])""") to "Invivo",
        ci("""с[іи]нево|synevo""") to "Сінево",
        ci("""(?<![\p{L}])д[іи]ла(?![\p{L}])|dila""") to "Діла",
        ci("""(?<![\p{L}])csd(?![\p{L}])""") to "CSD"
    )

    private val dotDateRegex = Regex("""(?<!\d)(\d{2})\.(\d{2})\.(\d{4})(?!\d)""")
    private val dashDateRegex = Regex("""(?<!\d)(\d{2})-(\d{2})-(\d{4})(?!\d)""")
    private val isoDateRegex = Regex("""(?<!\d)(\d{4})-(\d{2})-(\d{2})(?!\d)""")

    private val noiseAfterAliasRegex = ci(
        """\(25[\-\s]?oh\)(\(d2\+d3\))?|\(e2\)|\(е2\)|\(b12\)|\(в12\)|\(wbc\)|\(rbc\)|\(rbs\)|\(hb\)|\(hgb\)|\(ht\)|\(hct\)|\(plt\)|\(lym\s*%?\)|\(neu\s*%?\)|\(\s*[тt][34][^)]*\)|\(альфа\)|\(бета\)|\(пре-бета\)|\(гзсг\)|\(гспг\)|\(срб\)|\(лф\)|\(shbg\)|\*"""
    )

    private data class MarkerRule(
        val code: String,
        val matchRegex: Regex,
        val excludeRegex: Regex? = null,
        val plausibleMin: Double,
        val plausibleMax: Double,
        val requirePctUnit: Boolean = false
    )

    private val markerRules: List<MarkerRule> = listOf(
        // Most specific composite names FIRST
        MarkerRule(
            code = "NON_HDL",
            matchRegex = ci("""холестерин\s+не[\-\s]?лпвщ|не[\-\s]?лпвщ|non[\-\s]?hdl"""),
            plausibleMin = 0.5,
            plausibleMax = 15.0
        ),
        MarkerRule(
            code = "HDL",
            matchRegex = ci("""(?<![\p{L}])лпвщ(?![\p{L}])|\bhdl\b"""),
            excludeRegex = ci("""не[\-\s]?лпвщ|non[\-\s]?hdl"""),
            plausibleMin = 0.2,
            plausibleMax = 5.0
        ),
        MarkerRule(
            code = "LDL",
            matchRegex = ci("""(?<![\p{L}])лпнщ(?![\p{L}])|\bldl\b"""),
            excludeRegex = ci("""лпднщ|vldl"""),
            plausibleMin = 0.3,
            plausibleMax = 15.0
        ),
        MarkerRule(
            code = "ATHEROGENIC_INDEX",
            matchRegex = ci("""коефіцієнт\s+атерогенност|індекс\s+атерогенност|atherogenic\s+index"""),
            plausibleMin = 0.2,
            plausibleMax = 20.0
        ),
        MarkerRule(
            code = "CHOLESTEROL_TOTAL",
            matchRegex = ci("""холестерин\s+загальн|холестерин\s+общ|total\s+cholesterol"""),
            excludeRegex = ci("""лпвщ|лпнщ|лпднщ|не[\-\s]?лпвщ|hdl|ldl"""),
            plausibleMin = 1.0,
            plausibleMax = 20.0
        ),
        MarkerRule(
            code = "BILIRUBIN_DIRECT",
            matchRegex = ci("""білірубін\s+прям|билирубин\s+прям|direct\s+bilirubin"""),
            plausibleMin = 0.0,
            plausibleMax = 100.0
        ),
        MarkerRule(
            code = "BILIRUBIN_TOTAL",
            matchRegex = ci("""білірубін\s+загальн|билирубин\s+общ|total\s+bilirubin"""),
            excludeRegex = ci("""прям|непрям|direct|indirect"""),
            plausibleMin = 0.5,
            plausibleMax = 200.0
        ),
        MarkerRule(
            code = "TESTOSTERONE_FREE",
            matchRegex = ci("""тестостерон\s+вільн|тестостерон\s+свобод|free\s+testosterone"""),
            plausibleMin = 0.5,
            plausibleMax = 200.0
        ),
        MarkerRule(
            code = "TESTOSTERONE_TOTAL",
            matchRegex = ci("""тестостерон\s+загальн|(?<![\p{L}])тестостерон(?![\p{L}])|total\s+testosterone"""),
            excludeRegex = ci("""вільн|свобод|free|індекс\s+вільн"""),
            plausibleMin = 1.0,
            plausibleMax = 1500.0
        ),
        MarkerRule(
            code = "HBA1C",
            matchRegex = ci("""глікован\w+\s+гемоглобін|гликирован\w+\s+гемоглобин|hba1c"""),
            plausibleMin = 2.5,
            plausibleMax = 18.0
        ),
        MarkerRule(
            code = "RBC",
            matchRegex = ci("""еритроцити|\(rbc\)|\(rbs\)"""),
            excludeRegex = ci("""обсяг|об['’]єм|вміст|концентрац|гетерогенн|осіданн|широта|розподіл|дегенеративн|mcv|mch|rdw|еритроцитарн"""),
            plausibleMin = 1.5,
            plausibleMax = 9.0
        ),
        MarkerRule(
            code = "PLATELETS",
            matchRegex = ci("""тромбоцити|\(plt\)|рівень\s+тромбоцит"""),
            excludeRegex = ci("""обсяг|об['’]єм|широта|розподіл|великих|тромбоцитарн|mpv|pdw|plcr|pct"""),
            plausibleMin = 30.0,
            plausibleMax = 1200.0
        ),
        MarkerRule(
            code = "WBC",
            matchRegex = ci("""лейкоцити|\(wbc\)"""),
            excludeRegex = ci("""мікроскоп|підрахун|морфолог|лейкоцитарн"""),
            plausibleMin = 0.5,
            plausibleMax = 60.0
        ),
        MarkerRule(
            code = "ESR",
            matchRegex = ci("""швидкість\s+осідання\s+еритроцит|(?<![\p{L}])шо[еє](?![\p{L}])|\(esr\)|\(ecr\)"""),
            excludeRegex = ci("""аналізаторах|методом\s+панченков|акредитован|за\s+результатами|у\s+зоні|підвищення\s+шо"""),
            plausibleMin = 0.0,
            plausibleMax = 120.0
        ),
        MarkerRule(
            code = "LYMPHOCYTES_PCT",
            matchRegex = ci("""лімфоцити|\(lym\s*%?\)"""),
            excludeRegex = ci("""10\^9|10\*9|×10"""),
            plausibleMin = 0.05,
            plausibleMax = 95.0,
            requirePctUnit = true
        ),
        MarkerRule(
            code = "NEUTROPHILS_PCT",
            matchRegex = ci("""нейтрофіли|сегментоядерн\w*|\(neu\s*%?\)"""),
            excludeRegex = ci("""10\^9|10\*9|×10"""),
            plausibleMin = 0.05,
            plausibleMax = 95.0,
            requirePctUnit = true
        ),
        MarkerRule(
            code = "HEMOGLOBIN",
            matchRegex = ci("""гемоглобін|гемоглобин|hemoglobin|\(hb\)|\(hgb\)"""),
            excludeRegex = ci("""глікован|вміст\s+гемоглобін|концентраці[яю]\s+гемоглобін|mch|mchc|hba1c|розпад"""),
            plausibleMin = 6.0,
            plausibleMax = 240.0
        ),
        MarkerRule(
            code = "HEMATOCRIT",
            matchRegex = ci("""гематокрит|hematocrit|\(ht\)|\(hct\)"""),
            plausibleMin = 0.15,
            plausibleMax = 75.0
        ),
        MarkerRule(
            code = "SHBG",
            matchRegex = ci("""глобулін.*статев|(?<![\p{L}])гзсг(?![\p{L}])|(?<![\p{L}])гспг(?![\p{L}])|\bshbg\b"""),
            plausibleMin = 2.0,
            plausibleMax = 300.0
        ),
        MarkerRule(
            code = "ESTRADIOL",
            matchRegex = ci("""естрадіол|эстрадиол|estradiol"""),
            plausibleMin = 1.0,
            plausibleMax = 1000.0
        ),
        MarkerRule(
            code = "PROLACTIN",
            matchRegex = ci("""пролактин|prolactin"""),
            plausibleMin = 0.5,
            plausibleMax = 500.0
        ),
        MarkerRule(
            code = "TSH",
            matchRegex = ci("""тиреотропн|(?<![\p{L}])ттг(?![\p{L}])|\btsh\b"""),
            plausibleMin = 0.01,
            plausibleMax = 100.0
        ),
        MarkerRule(
            code = "FT4",
            matchRegex = ci("""тироксин\s+вільн|(?<![\p{L}])[тt]4\s+вільн|free\s+t4|\bft4\b"""),
            plausibleMin = 0.1,
            plausibleMax = 60.0
        ),
        MarkerRule(
            code = "FT3",
            matchRegex = ci("""трийодтиронін\s+вільн|(?<![\p{L}])[тt]3\s+вільн|free\s+t3|\bft3\b"""),
            plausibleMin = 0.5,
            plausibleMax = 30.0
        ),
        MarkerRule(
            code = "LH",
            matchRegex = ci("""лютеїнізуюч|(?<![\p{L}])лг(?![\p{L}])|\blh\b"""),
            plausibleMin = 0.1,
            plausibleMax = 100.0
        ),
        MarkerRule(
            code = "FSH",
            matchRegex = ci("""фолікулостимул|(?<![\p{L}])фсг(?![\p{L}])|\bfsh\b"""),
            plausibleMin = 0.1,
            plausibleMax = 100.0
        ),
        MarkerRule(
            code = "VITAMIN_D",
            matchRegex = ci("""вітамін\s*d|витамин\s*d|25[\-\s]?oh|vitamin\s*d"""),
            plausibleMin = 2.0,
            plausibleMax = 250.0
        ),
        MarkerRule(
            code = "VITAMIN_B12",
            matchRegex = ci("""вітамін\s*[вb]12|витамин\s*[вb]12|vitamin\s*b12|ціанкобаламін"""),
            plausibleMin = 30.0,
            plausibleMax = 5000.0
        ),
        MarkerRule(
            code = "FERRITIN",
            matchRegex = ci("""феритин|ферритин|ferritin"""),
            plausibleMin = 2.0,
            plausibleMax = 2000.0
        ),
        MarkerRule(
            code = "HOMOCYSTEINE",
            matchRegex = ci("""гомоцистеїн|гомоцистеин|homocysteine"""),
            plausibleMin = 1.0,
            plausibleMax = 100.0
        ),
        MarkerRule(
            code = "MAGNESIUM",
            matchRegex = ci("""магній|магний|magnesium"""),
            plausibleMin = 0.1,
            plausibleMax = 5.0
        ),
        MarkerRule(
            code = "ZINC",
            matchRegex = ci("""(?<![\p{L}])цинк(?![\p{L}])|\bzinc\b"""),
            plausibleMin = 2.0,
            plausibleMax = 400.0
        ),
        MarkerRule(
            code = "COPPER",
            matchRegex = ci("""(?<![\p{L}])мідь(?![\p{L}])|(?<![\p{L}])медь(?![\p{L}])|\bcopper\b"""),
            plausibleMin = 5.0,
            plausibleMax = 400.0
        ),
        MarkerRule(
            code = "CALCIUM_IONIZED",
            matchRegex = ci("""кальцій\s+іонізован|кальций\s+иониз|ionized\s+calcium"""),
            plausibleMin = 0.5,
            plausibleMax = 2.5
        ),
        MarkerRule(
            code = "ALT",
            matchRegex = ci("""аланінамінотрансфераз|аланінтрансаміназ|аланинаминотрансфераз|(?<![\p{L}])алт(?![\p{L}])|\balt\b"""),
            plausibleMin = 1.0,
            plausibleMax = 2000.0
        ),
        MarkerRule(
            code = "AST",
            matchRegex = ci("""аспартатамінотрансфераз|аспартаттрансаміназ|аспартатаминотрансфераз|(?<![\p{L}])аст(?![\p{L}])|\bast\b"""),
            plausibleMin = 1.0,
            plausibleMax = 2000.0
        ),
        MarkerRule(
            code = "GGT",
            matchRegex = ci("""гамма[\-\s]?глутамат|гамма[\-\s]?глютам|(?<![\p{L}])ггт(?![\p{L}])|\bggt\b"""),
            plausibleMin = 1.0,
            plausibleMax = 1500.0
        ),
        MarkerRule(
            code = "ALP",
            matchRegex = ci("""лужна\s+фосфатаза|щелочная\s+фосфатаза|alkaline\s+phosphatase|\balp\b"""),
            plausibleMin = 10.0,
            plausibleMax = 1500.0
        ),
        MarkerRule(
            code = "TOTAL_PROTEIN",
            matchRegex = ci("""білок\s+загальн|загальний\s+білок|общий\s+белок|total\s+protein"""),
            excludeRegex = ci("""с[\-\s]?реактивн"""),
            plausibleMin = 20.0,
            plausibleMax = 120.0
        ),
        MarkerRule(
            code = "URIC_ACID",
            matchRegex = ci("""сечова\s+кислота|мочевая\s+кислота|uric\s+acid"""),
            plausibleMin = 40.0,
            plausibleMax = 1200.0
        ),
        MarkerRule(
            code = "CREATININE",
            matchRegex = ci("""креатинін|креатинин|creatinine"""),
            plausibleMin = 15.0,
            plausibleMax = 1500.0
        ),
        MarkerRule(
            code = "CYSTATIN_C",
            matchRegex = ci("""цистатин|cystatin"""),
            plausibleMin = 0.2,
            plausibleMax = 10.0
        ),
        MarkerRule(
            code = "TRIGLYCERIDES",
            matchRegex = ci("""тригліцериди|триглицериды|triglycerides"""),
            plausibleMin = 0.1,
            plausibleMax = 40.0
        ),
        MarkerRule(
            code = "APOB",
            matchRegex = ci("""аполіпопротеїн\s*b|аполипопротеин\s*b|\bapob\b"""),
            plausibleMin = 0.1,
            plausibleMax = 5.0
        ),
        MarkerRule(
            code = "GLUCOSE",
            matchRegex = ci("""глюкоза|glucose"""),
            excludeRegex = ci("""не\s+виявлено|кетонові\s+тіла|сеч[іа]|homa"""),
            plausibleMin = 1.5,
            plausibleMax = 35.0
        ),
        MarkerRule(
            code = "HOMA_IR",
            matchRegex = ci("""homa[\-\s]?ir|індекс\s+homa"""),
            plausibleMin = 0.1,
            plausibleMax = 30.0
        ),
        MarkerRule(
            code = "INSULIN",
            matchRegex = ci("""інсулін|инсулин|insulin"""),
            excludeRegex = ci("""homa"""),
            plausibleMin = 0.3,
            plausibleMax = 200.0
        ),
        MarkerRule(
            code = "HS_CRP",
            matchRegex = ci("""с[\-\s]?реактивн\w+\s+білок|с[\-\s]?реактивн\w+\s+белок|c[\-\s]?reactive|(?<![\p{L}])срб(?![\p{L}])|hs[\-\s]?crp|\bcrp\b"""),
            plausibleMin = 0.01,
            plausibleMax = 400.0
        ),
        MarkerRule(
            code = "ASLO",
            matchRegex = ci("""антистрептолізин|(?<![\p{L}])асло(?![\p{L}])|(?<![\p{L}])асл[\-\s]?о(?![\p{L}])|\baslo?\b"""),
            plausibleMin = 1.0,
            plausibleMax = 2500.0
        )
    )

    fun classifyDocument(rawText: String): MedicalDocumentType {
        val cleaned = rawText.replace("\r\n", "\n").trim()
        if (cleaned.isBlank()) return MedicalDocumentType.UNKNOWN

        val labCues = listOf(
            ci("""результати\s+лабораторних\s+досліджень"""),
            ci("""дата\s+(взяття|забору)\s+(біоматеріалу|зразка)"""),
            ci("""референсні\s+значення"""),
            ci("""біохімічні\s+дослідження|печінкові\s+проби|гематологічне\s+дослідження"""),
            ci("""показник\s+.*(результат|од\.?\s*вимір|норма)"""),
            ci("""загальний\s+аналіз\s+крові|клінічний\s+аналіз.*крові"""),
            ci("""smartlab|тов\s+"он\s+лаб"|інформаційної\s+системи\s+mclab""")
        )
        val visitCues = listOf(
            ci("""консультація\s+спеціаліста|консультаційний\s+висновок"""),
            ci("""діагноз\s+мкх"""),
            ci("""призначені\s+медикаменти|призначене\s+лікування|призначення\s*:"""),
            ci("""рекомендована\s+дата\s+наступного\s+візиту"""),
            ci("""коментар\s+лікаря"""),
            ci("""надані\s+послуги\s+в\s+рамках\s+прийому|направлення\s+на\s+консультацію"""),
            ci("""(?<![\p{L}])(так|ні)(?![\p{L}])\s+\d{1,3}\s+\d{1,3}""")
        )

        var labScore = labCues.count { it.containsMatchIn(cleaned) }
        val visitScore = visitCues.count { it.containsMatchIn(cleaned) }

        val markerCount = parseSingleReport(cleaned).markers.size
        if (markerCount >= 3) labScore += 3 else if (markerCount >= 2) labScore += 1

        return when {
            visitScore >= 2 && visitScore >= labScore -> MedicalDocumentType.DOCTOR_VISIT
            labScore >= 2 && labScore > visitScore -> MedicalDocumentType.BLOOD_LAB
            markerCount >= 2 -> MedicalDocumentType.BLOOD_LAB
            visitScore >= 1 -> MedicalDocumentType.DOCTOR_VISIT
            else -> MedicalDocumentType.UNKNOWN
        }
    }

    fun parseSingleReport(rawText: String, today: LocalDate = LocalDate.now()): ParsedLabReportDraft {
        val cleaned = rawText.replace("\r\n", "\n").trim()
        if (cleaned.isBlank()) return ParsedLabReportDraft(reportDate = today, rawText = rawText)

        val rawLines = cleaned.lines().map { it.trim() }.filter { it.isNotEmpty() }
        val labName = labNameMatchers.firstOrNull { (rx, _) -> rx.containsMatchIn(cleaned) }?.second
        val reportDate = extractReportDate(rawLines, today)
        val segments = expandSegments(rawLines)

        val extractedByCode = LinkedHashMap<String, ParsedLabMarkerDraft>()
        for (idx in segments.indices) {
            val seg = segments[idx]
            if (ci("""^комплекс\s*№\s*\d+|^(примітка|завідуюча|сторінка|адреса|дата\s+народжен)""").containsMatchIn(seg)) {
                continue
            }
            val cleanSeg = seg.replace("**", "").replace("*", "").trim()
            for (rule in markerRules) {
                if (rule.code in extractedByCode) continue
                val m = rule.matchRegex.find(cleanSeg) ?: continue
                if (rule.excludeRegex?.containsMatchIn(cleanSeg) == true) continue
                if (rule.requirePctUnit && !cleanSeg.contains('%')) continue

                val afterAlias = cleanSeg.substring(m.range.last + 1)
                val valueFromLine = extractFirstResultNumber(afterAlias)
                    ?: findAdjacentStandaloneNumber(segments, idx)
                    ?: continue

                val (normalizedVal, convertedFrom) = normalizeUnitValue(rule.code, valueFromLine, cleanSeg)
                val checkTarget = normalizedVal
                if (checkTarget !in rule.plausibleMin..rule.plausibleMax &&
                    valueFromLine !in rule.plausibleMin..rule.plausibleMax
                ) {
                    continue
                }

                extractedByCode[rule.code] = ParsedLabMarkerDraft(
                    markerCode = rule.code,
                    value = normalizedVal,
                    convertedFromUnit = convertedFrom
                )
                break
            }
        }

        val noteHint = rawLines
            .firstOrNull { ci("""^(комплекс\s*№\d+|печінкові\s+проби|клінічний\s+аналіз|загальний\s+аналіз\s+крові|біохімічні\s+дослідження)""").containsMatchIn(it) }
            ?.replace("*", "")
            ?.take(120)

        return ParsedLabReportDraft(
            reportDate = reportDate,
            labName = labName,
            notes = noteHint,
            markers = extractedByCode.values.toList(),
            rawText = rawText
        )
    }

    fun parseMultiReportMarkdown(
        rawText: String,
        today: LocalDate = LocalDate.now()
    ): List<ParsedLabReportDraft> {
        val normalized = rawText.replace("\r\n", "\n").trim()
        if (normalized.isBlank()) return emptyList()

        val sections = normalized.split(Regex("""(?m)(?=^###\s+)"""))
            .map { it.trim() }
            .filter { it.startsWith("###") }

        val targetSections = if (sections.isNotEmpty()) sections else listOf(normalized)
        return targetSections
            .map { parseSingleReport(it, today) }
            .filter { it.markers.isNotEmpty() }
            .sortedByDescending { it.reportDate }
    }

    private fun expandSegments(rawLines: List<String>): List<String> {
        val out = mutableListOf<String>()
        for (line in rawLines) {
            val cleaned = line.replace(Regex("""^\*\s+"""), "").trim()
            if (cleaned.contains('|')) {
                cleaned.split('|')
                    .map { it.trim() }
                    .filter { it.isNotEmpty() }
                    .forEach { out += it }
            } else if (ci("""лейкоформула|мікроскопія|ручний\s+підрахунок""").containsMatchIn(cleaned) && cleaned.contains(',')) {
                cleaned.split(',')
                    .map { it.trim() }
                    .filter { it.isNotEmpty() }
                    .forEach { out += it }
            } else {
                out += cleaned
            }
        }
        return out
    }

    private fun extractReportDate(lines: List<String>, today: LocalDate): LocalDate {
        val primaryDateLine = ci("""дата\s+взяття|дата\s+забору|дата\s+дослідження|дата\s+аналізу|^###\s*\d*\.\s*\d{2}\.\d{2}\.\d{4}""")
        val secondaryDateLine = ci("""дата\s+видачі|дата\s+(і|та)\s+час\s+виконання""")
        val ignoredDateLine = ci("""народжен|наказ\s+моз|ліценз|iso\s+15189|досьє|вік\s*:""")

        for (line in lines) {
            if (ignoredDateLine.containsMatchIn(line)) continue
            if (primaryDateLine.containsMatchIn(line)) {
                parseDateFromLine(line)?.takeIf { it.year in 2005..2050 }?.let { return it }
            }
        }
        for (line in lines) {
            if (ignoredDateLine.containsMatchIn(line)) continue
            if (secondaryDateLine.containsMatchIn(line)) {
                parseDateFromLine(line)?.takeIf { it.year in 2005..2050 }?.let { return it }
            }
        }
        for (line in lines) {
            if (ignoredDateLine.containsMatchIn(line)) continue
            parseDateFromLine(line)?.takeIf { it.year in 2010..2050 && !it.isAfter(today.plusDays(1)) }
                ?.let { return it }
        }
        return today
    }

    private fun parseDateFromLine(line: String): LocalDate? {
        dotDateRegex.find(line)?.let { m ->
            return runCatching { LocalDate.parse(m.value, DateTimeFormatter.ofPattern("dd.MM.yyyy")) }.getOrNull()
        }
        dashDateRegex.find(line)?.let { m ->
            return runCatching { LocalDate.parse(m.value, DateTimeFormatter.ofPattern("dd-MM-yyyy")) }.getOrNull()
        }
        isoDateRegex.find(line)?.let { m ->
            return runCatching { LocalDate.parse(m.value) }.getOrNull()
        }
        return null
    }

    private fun extractFirstResultNumber(afterAlias: String): Double? {
        // Cut off parenthetical reference section in Markdown archive format like "*(реф: 3 - 50)*"
        var s = afterAlias
            .replace(noiseAfterAliasRegex, " ")
            .replace(ci("""[\*\s]*\((реф|норма|ref)[^)]*\)"""), " ")
        // Cut off parenthetical reference ranges like "*(4.5 - 5.9)*" AFTER keeping content before "*(реф" or "*(digits"
        s = s.replace(Regex("""\*\(\d+[^)]*\)"""), " ")
        // Strip analyzer / specimen noise before numbers (e.g. "IMMULITE 2000", "Mindrray CL-8000i", "Roche Cobas e 801")
        s = s.replace(
            ci("""венозна\s+кров|сироватка|капілярна\s+кров|автоматичний\s+\S+\s+аналізатор|beckman\s+coulter|alinity[^\n]*сша\)|immulite\s*\d+|m?indrr?ay\s*cl[-\s]*\d+\w*|roche\s+cobas\s+e\s*\d+"""),
            " "
        )
        // Strip remaining unit/ref tails after numeric value, ignore exponents 10^9 / 10*12
        s = s.replace(Regex("""10[\^\*]\d+"""), " ")
        val m = Regex("""(?<![\d.,/\-])(\d+(?:[.,]\d+)?)(?![\d.,])""").find(s) ?: return null
        return m.groupValues[1].replace(',', '.').toDoubleOrNull()
    }

    private fun findAdjacentStandaloneNumber(segments: List<String>, idx: Int): Double? {
        val standalone = Regex("""^(?:\d{4}\s+)?(\d+(?:[.,]\d+)?)$""")
        for (offset in 1..4) {
            if (idx - offset >= 0) {
                val cand = segments[idx - offset].trim()
                standalone.matchEntire(cand)?.let { m ->
                    val v = m.groupValues[1].replace(',', '.').toDoubleOrNull()
                    if (v != null && v !in 1000.0..9999.0) return v
                }
            }
        }
        for (offset in 1..4) {
            if (idx + offset < segments.size) {
                val cand = segments[idx + offset].trim()
                Regex("""^\d{4}\s+(\d+(?:[.,]\d+)?)$""").matchEntire(cand)?.let { m ->
                    return m.groupValues[1].replace(',', '.').toDoubleOrNull()
                }
            }
        }
        return null
    }

    private fun normalizeUnitValue(
        code: String,
        rawValue: Double,
        contextSegment: String
    ): Pair<Double, String?> = when (code) {
        "HEMATOCRIT" -> {
            if (rawValue in 0.15..0.75) round1(rawValue * 100.0) to "fraction"
            else round1(rawValue) to null
        }
        "LYMPHOCYTES_PCT", "NEUTROPHILS_PCT" -> {
            if (rawValue in 0.02..0.95) round1(rawValue * 100.0) to "fraction"
            else round1(rawValue) to null
        }
        "ZINC" -> {
            val isUmol = ci("""мкмоль|umol|µmol""").containsMatchIn(contextSegment) ||
                (rawValue in 3.0..35.0 && !ci("""мкг|ug|µg""").containsMatchIn(contextSegment))
            if (isUmol) round1(rawValue * 6.538) to "µmol/L"
            else round1(rawValue) to null
        }
        "FT4" -> {
            val isPmol = ci("""пмоль|pmol""").containsMatchIn(contextSegment) ||
                (rawValue in 5.0..45.0 && !ci("""нг/дл|ng/dl""").containsMatchIn(contextSegment))
            if (isPmol) round2(rawValue / 12.87) to "pmol/L"
            else round2(rawValue) to null
        }
        "FT3" -> {
            if (ci("""пмоль|pmol""").containsMatchIn(contextSegment)) round2(rawValue / 1.536) to "pmol/L"
            else round2(rawValue) to null
        }
        "TESTOSTERONE_TOTAL" -> when {
            ci("""нг/дл|ng/dl""").containsMatchIn(contextSegment) -> round2(rawValue / 28.84) to "ng/dL"
            ci("""нг/мл|ng/ml""").containsMatchIn(contextSegment) -> round2(rawValue * 3.467) to "ng/mL"
            else -> round2(rawValue) to null
        }
        "HEMOGLOBIN" -> {
            if (ci("""г/дл|g/dl""").containsMatchIn(contextSegment) && rawValue in 6.0..23.0) {
                round1(rawValue * 10.0) to "g/dL"
            } else {
                round1(rawValue) to null
            }
        }
        else -> round2(rawValue) to null
    }

    private fun round1(v: Double): Double = round(v * 10.0) / 10.0
    private fun round2(v: Double): Double = round(v * 100.0) / 100.0
}
