package com.gymtracker.app.domain

import com.gymtracker.app.data.db.MealRelation
import com.gymtracker.app.data.db.SupplementUnit
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.regex.Pattern

data class ParsedPrescriptionDraft(
    val medicationName: String,
    val activeIngredient: String? = null,
    val doseAmount: Double = 1.0,
    val unit: SupplementUnit = SupplementUnit.CAPSULE,
    val timesPerDay: Int = 1,
    val mealRelation: MealRelation = MealRelation.AFTER_MEAL,
    val durationDays: Int? = null,
    val instructions: String? = null
)

data class ParsedVisitDraft(
    val visitDate: LocalDate = LocalDate.now(),
    val clinicName: String? = null,
    val doctorName: String? = null,
    val specialty: String = "",
    val complaints: String? = null,
    val diagnosis: String? = null,
    val conclusionNotes: String? = null,
    val followUpDate: LocalDate? = null,
    val prescriptions: List<ParsedPrescriptionDraft> = emptyList(),
    val rawText: String = ""
)

object PrescriptionTextParser {

    private fun ci(pattern: String): Regex =
        Pattern.compile(pattern, Pattern.CASE_INSENSITIVE or Pattern.UNICODE_CASE).toRegex()

    private val clinicMatchers: List<Pair<Regex, String>> = listOf(
        ci("""он[\s\-]?кл[іи]н[іи]к|on[\s\-]?clinic|мед[іи]кал\s+адванст|он\s+лаб""") to "ОН Клінік Одеса",
        ci("""одрекс|odrex""") to "Одрекс",
        ci("""[іи]нто[\s\-]?сана|into[\s\-]?sana""") to "Інто-Сана",
        ci("""медея|medeja""") to "Клініка Медея",
        ci("""артмед[іи]уз|artmediuz""") to "АРТМЕДІУЗ",
        ci("""smartlab|смартлаб""") to "SMARTLAB",
        ci("""invivo|(?<![\p{L}])інвіво(?![\p{L}])""") to "Invivo",
        ci("""добробут|dobrobut""") to "Добробут",
        ci("""мед[іи]ком|medikom""") to "Медіком",
        ci("""с[іи]нево|synevo""") to "Сінево",
        ci("""(?<![\p{L}])д[іи]ла(?![\p{L}])|dila""") to "Діла",
        ci("""(?<![\p{L}])csd(?![\p{L}])""") to "CSD"
    )

    private val specialties = listOf(
        "ЛОР / Отоларинголог" to ci("""отоларинголог|(?<![\p{L}])лор(?![\p{L}])|\bent\b"""),
        "Невролог" to ci("""невролог|невропатолог|neurolog"""),
        "Гастроентеролог" to ci("""гастроентеролог|gastroenterolog"""),
        "Ортопед-травматолог" to ci("""ортопед|травматолог|orthoped"""),
        "Кардіолог" to ci("""кард[іи]олог|cardiolog"""),
        "Ендокринолог" to ci("""ендокринолог|endocrinolog"""),
        "Уролог" to ci("""уролог|urolog"""),
        "Дерматолог" to ci("""дерматолог|dermatolog"""),
        "Офтальмолог" to ci("""офтальмолог|ophthalmolog"""),
        "Хірург" to ci("""х[іи]рург|surg"""),
        "Терапевт" to ci("""терапевт|терап[іи][яї]|с[іи]мейн\w+\s+л[іи]кар|general\s+practitioner""")
    )

    private val ingredientAliases: List<Pair<Regex, String>> = listOf(
        ci("""аугментин|амоксиклав|амоксицил|amoxicillin|augmentin""") to "Амоксицилін",
        ci("""сумамед|азитром|azithrom""") to "Азитроміцин",
        ci("""юнідокс|доксицик|doxycycl""") to "Доксициклін",
        ci("""ципрофлокс|левофлокс|моксифлокс|ciproflox|levoflox""") to "Фторхінолон",
        ci("""цефтр[іи]аксон|цефуроксим|цеф[іи]ксим|з[іи]ннат|цефалоспорин""") to "Цефалоспорин",
        ci("""екс[іи]б|еторикоксиб|аркокс[іи]я|etoricoxib""") to "Еторикоксиб (НПЗЗ)",
        ci("""ібупроф|нурофен|імет|ibuprofen""") to "Ібупрофен",
        ci("""диклофенак|вольтарен|олфен|diclofenac""") to "Диклофенак",
        ci("""мелоксикам|моваліс|meloxicam""") to "Мелоксикам",
        ci("""німесил|німесул|nimesulide""") to "Німесулід",
        ci("""т[іи]онекс|т[іи]околх[іи]козид|мускомед|thiocolchicoside""") to "Тіоколхікозид (міорелаксант)",
        ci("""прегабал[іи]н|л[іи]рика|pregabalin""") to "Прегабалін",
        ci("""назонекс|мометазон|фл[іи]кс|mometasone""") to "Мометазон (інтраназальний ГКС)",
        ci("""м[іи]л[іи]стан""") to "Парацетамол / Цетиризин",
        ci("""нейракорд|нейров[іи]тан|м[іи]льгамма|нейроб[іи]он""") to "Нейротропні вітаміни B",
        ci("""нольпаза|пантопразол|омепразол|омез|рабепразол|pantoprazol|omeprazol""") to "ІПП (Пантопразол/Омепразол)",
        ci("""еутирокс|l-тироксин|левотироксин|levothyrox""") to "Левотироксин",
        ci("""ентерол|лінекс|лактіал|біоспорин|пробіотик|probiotic|saccharomyces""") to "Пробіотик",
        ci("""глюкофаж|метформін|сіофор|metformin""") to "Метформін",
        ci("""аторва|розувастатин|крестор|atorvastatin|rosuvastatin""") to "Статин"
    )

    private val sectionHeaderRegex = ci(
        """^(діагноз\s+мкх|діагноз|скарги|complaints?|надані\s+послуги|направлення|призначені\s+аналізи|діагностичне\s+обстеження|призначені\s+медикаменти|призначене\s+лікування|призначені\s+процедури|призначення|лікування|коментар\s+лікаря|дата\s+наступного\s+візиту|рекомендована\s+дата|лікар|доктор|з\s+рекомендаціями)\b"""
    )

    private val dotDateRegex = Regex("""(?<!\d)(\d{2})\.(\d{2})\.(\d{4})(?!\d)""")
    private val dashDateRegex = Regex("""(?<!\d)(\d{2})-(\d{2})-(\d{4})(?!\d)""")
    private val isoDateRegex = Regex("""(?<!\d)(\d{4})-(\d{2})-(\d{2})(?!\d)""")
    private val ukrMonthDateRegex = ci("""(?<!\d)(\d{1,2})\s+([\p{L}]{3,12})\.?\s+(\d{4})(?!\d)""")

    private val monthStems = listOf(
        "січ" to 1, "янв" to 1,
        "лют" to 2, "фев" to 2,
        "бер" to 3, "мар" to 3,
        "квіт" to 4, "апр" to 4,
        "трав" to 5, "май" to 5, "мая" to 5,
        "черв" to 6, "июн" to 6,
        "лип" to 7, "июл" to 7,
        "серп" to 8, "авг" to 8,
        "вер" to 9, "сен" to 9,
        "жовт" to 10, "окт" to 10,
        "лист" to 11, "ноя" to 11,
        "груд" to 12, "дек" to 12
    )

    private val onClinicTableAnchorRegex = ci(
        """(?<![\p{L}])(так|ні|tak|да|нет)(?![\p{L}])[\s\|]+(\d{1,3})[\s\|]+(\d{1,3})(?![\p{L}\d])"""
    )

    fun parse(rawText: String, today: LocalDate = LocalDate.now()): ParsedVisitDraft {
        val cleaned = rawText.replace("\r\n", "\n").trim()
        if (cleaned.isBlank()) return ParsedVisitDraft(visitDate = today, rawText = rawText)

        val lines = cleaned.lines().map { it.trim() }.filter { it.isNotEmpty() }

        val clinic = clinicMatchers.firstOrNull { (rx, _) -> rx.containsMatchIn(cleaned) }?.second
        val specialty = extractSpecialty(lines, cleaned)

        val visitDate = extractVisitDate(lines, today)
        val followUpDate = extractFollowUpDate(lines, visitDate)
        val doctorName = extractDoctorName(lines)

        val complaints = extractSectionBlock(lines, ci("""^(скарги|complaints?)\s*[:\-]?\s*(.*)$"""), maxLines = 3)
        val rawDiagnosis = extractSectionBlock(
            lines,
            ci("""^діагноз(?!\s+мкх)\s*[:\-]?\s*(.*)$"""),
            maxLines = 4
        ) ?: extractSectionBlock(
            lines,
            ci("""^(діагноз\s+мкх|висновок|diagnosis)\s*[:\-]?\s*(.*)$"""),
            maxLines = 4
        )
        val diagnosis = sanitizeDiagnosisText(rawDiagnosis)

        val prescriptions = extractPrescriptions(lines)
        val notes = extractConclusionNotes(lines)

        return ParsedVisitDraft(
            visitDate = visitDate,
            clinicName = clinic,
            doctorName = doctorName,
            specialty = specialty,
            complaints = complaints,
            diagnosis = diagnosis,
            conclusionNotes = notes,
            followUpDate = followUpDate,
            prescriptions = prescriptions,
            rawText = rawText
        )
    }

    private fun extractSpecialty(lines: List<String>, fullText: String): String {
        val deptLines = lines.filter {
            ci("""відділення|спеціалізація|консультація\s+(отоларинголога|невролога|терапевта|кардіолога|гастроентеролога|ендокринолога|ортопеда|уролога|дерматолога|офтальмолога|хірурга)""")
                .containsMatchIn(it)
        }
        for (line in deptLines) {
            specialties.firstOrNull { (_, rx) -> rx.containsMatchIn(line) }?.let { return it.first }
        }
        return specialties.firstOrNull { (_, rx) -> rx.containsMatchIn(fullText) }?.first ?: ""
    }

    private fun extractVisitDate(lines: List<String>, today: LocalDate): LocalDate {
        val explicitDateLine = ci("""^(дата\s*[:\-]|дата\s+(візиту|консультації|прийому|обстеження))""")
        val ignoredDateLine = ci("""народжен|досьє|ліценз|наказ\s+моз|рекомендована\s+дата|наступного\s+візиту""")

        for (line in lines) {
            if (ignoredDateLine.containsMatchIn(line)) continue
            if (explicitDateLine.containsMatchIn(line)) {
                parseFlexibleDate(line)?.takeIf { !it.isAfter(today.plusDays(1)) }?.let { return it }
            }
        }
        for (line in lines) {
            if (ignoredDateLine.containsMatchIn(line)) continue
            val d = parseFlexibleDate(line) ?: continue
            if (!d.isAfter(today.plusDays(1)) && d.year >= 2000) return d
        }
        return today
    }

    private fun extractFollowUpDate(lines: List<String>, visitDate: LocalDate): LocalDate? {
        val trigger = ci("""контрол|повторн|наступного\s+візиту|рекомендована\s+дата|через\s+\d+|follow[\s\-]?up""")
        for (i in lines.indices) {
            val line = lines[i]
            if (!trigger.containsMatchIn(line)) continue
            parseFlexibleDate(line)?.let { return it }
            extractDays(line)?.let { return visitDate.plusDays(it.toLong()) }
            val next = lines.getOrNull(i + 1) ?: continue
            if (!sectionHeaderRegex.containsMatchIn(next) || ci("""^рекомендована\s+дата""").containsMatchIn(next)) {
                parseFlexibleDate(next)?.let { return it }
                extractDays(next)?.let { return visitDate.plusDays(it.toLong()) }
            }
        }
        return null
    }

    private fun extractDoctorName(lines: List<String>): String? {
        val docPrefix = ci("""^(лікар|доктор|dr\.?|лікуючий\s+лікар)\s*[:\-]\s*(.+)$""")
        for (line in lines) {
            val m = docPrefix.find(line) ?: continue
            val candidate = m.groupValues[2]
                .replace(ci("""\s*\(підпис.*$"""), "")
                .trim()
            if (candidate.length in 3..65) return candidate
        }
        return null
    }

    private fun extractSectionBlock(
        lines: List<String>,
        headerWithOptionalBody: Regex,
        maxLines: Int = 4
    ): String? {
        for (i in lines.indices) {
            val m = headerWithOptionalBody.find(lines[i]) ?: continue
            val collected = mutableListOf<String>()
            val sameLine = if (m.groupValues.size >= 3) {
                m.groupValues[2].trim()
            } else {
                m.groupValues.getOrNull(1)?.trim().orEmpty()
            }
            if (sameLine.isNotBlank()) {
                collected += sameLine
            }
            var j = i + 1
            while (j < lines.size && collected.size < maxLines) {
                val next = lines[j]
                if (sectionHeaderRegex.containsMatchIn(next)) break
                collected += next
                j++
            }
            val joined = collected.joinToString(" ").replace(Regex("""\s{2,}"""), " ").trim()
            if (joined.isNotBlank()) return joined
        }
        return null
    }

    private fun extractConclusionNotes(lines: List<String>): String? {
        val commentHeader = ci("""^коментар\s+лікаря\s*:?$""")
        val footerNoise = ci("""^(з\s+рекомендаціями|одеська\s+філія|код\s+єдрпоу|onclinic|0\s*800|підпис\s+пацієнта)""")
        val commentIdx = lines.indexOfFirst { commentHeader.containsMatchIn(it) }
        if (commentIdx >= 0) {
            val body = mutableListOf<String>()
            for (j in (commentIdx + 1) until lines.size) {
                val l = lines[j]
                if (sectionHeaderRegex.containsMatchIn(l) || footerNoise.containsMatchIn(l)) break
                body += l
                if (body.size >= 8) break
            }
            if (body.isNotEmpty()) return body.joinToString("\n").take(900)
        }
        return lines
            .filter { ci("""рекоменд|заключ|висновок|приміт""").containsMatchIn(it) && !footerNoise.containsMatchIn(it) }
            .take(4)
            .joinToString("\n")
            .takeIf { it.isNotBlank() }
    }

    private fun extractPrescriptions(lines: List<String>): List<ParsedPrescriptionDraft> {
        val rxSectionStart = ci("""^(призначені\s+медикаменти|призначене\s+лікування|призначення|лікування|rp\s*:)\s*:?$""")
        val rxSectionEnd = ci(
            """^(призначені\s+процедури|коментар\s+лікаря|дата\s+наступного\s+візиту|рекомендована\s+дата|лікар\s*:|з\s+рекомендаціями|направлення\s+на\s+консультацію)"""
        )

        val startIdx = lines.indexOfFirst { rxSectionStart.containsMatchIn(it) }
        if (startIdx >= 0) {
            val endIdx = ((startIdx + 1) until lines.size)
                .firstOrNull { rxSectionEnd.containsMatchIn(lines[it]) }
                ?: lines.size
            val sectionLines = lines.subList(startIdx + 1, endIdx)
            val parsedSection = extractFromRxSection(sectionLines)
            if (parsedSection.isNotEmpty()) return parsedSection
        }

        // Fallback: free-form scan excluding physician comment & footer blocks
        val commentStart = ci("""^(коментар\s+лікаря|дата\s+наступного\s+візиту|з\s+рекомендаціями)""")
        val stopIdx = lines.indexOfFirst { commentStart.containsMatchIn(it) }.takeIf { it > 0 } ?: lines.size
        return extractFreeForm(lines.subList(0, stopIdx))
    }

    private fun extractFromRxSection(rawSectionLines: List<String>): List<ParsedPrescriptionDraft> {
        val tableHeaderRowRegex = ci("""^назва\s+медикаменту\b|^[\-\|\s]*(з\s+аптек|приймати[,\s]*днів|кіл[\-\s]?сть[,\s]*шт|коментар|днів|шт\.?)(\s+[\p{L},\-\.\|]+)*$""")
        val filtered = rawSectionLines
            .map { it.trim() }
            .filter { it.isNotBlank() && !tableHeaderRowRegex.containsMatchIn(it) }

        val assembledRows = assembleOnClinicRows(filtered)
        val result = mutableListOf<ParsedPrescriptionDraft>()

        for (row in assembledRows) {
            val draft = if (onClinicTableAnchorRegex.containsMatchIn(row)) {
                parseOnClinicTableRow(row)
            } else {
                parseSinglePrescriptionLine(
                    row.replace(Regex("""^[\-\*\•\d\.\)\s]+"""), "").trim()
                )
            } ?: continue
            if (result.none { it.medicationName.equals(draft.medicationName, ignoreCase = true) }) {
                result += draft
            }
        }
        return result
    }

    private fun assembleOnClinicRows(lines: List<String>): List<String> {
        val rows = mutableListOf<String>()
        val commentContRegex = ci(
            """^(таблет|капсул|день|днів|доб[аиу]|надалі|протягом|по\s+\d|в\s+кожну|кожн|під\s+час|після|до\s+їжі|перед|зранку|ввечері|\d+\s*(табл|капс|раз|р/?д|зрош))"""
        )
        var pendingPrefix = ""
        for (line in lines) {
            val hasAnchor = onClinicTableAnchorRegex.containsMatchIn(line)
            if (hasAnchor) {
                val merged = if (pendingPrefix.isNotBlank()) "$pendingPrefix $line" else line
                rows += merged.replace(Regex("""\s{2,}"""), " ").trim()
                pendingPrefix = ""
            } else if (rows.isNotEmpty() && pendingPrefix.isBlank() &&
                (line.firstOrNull()?.isLowerCase() == true || commentContRegex.containsMatchIn(line))
            ) {
                rows[rows.lastIndex] = (rows.last() + " " + line).replace(Regex("""\s{2,}"""), " ").trim()
            } else {
                // Likely wrapped first column (e.g. "Мілістан" above "мультисимптомний Так 6 1 ...")
                // OR an un-anchored numbered prescription line.
                if (Regex("""^\d+[\.\)]\s*\S+""").containsMatchIn(line)) {
                    if (pendingPrefix.isNotBlank()) {
                        rows += pendingPrefix
                    }
                    rows += line
                    pendingPrefix = ""
                } else {
                    pendingPrefix = if (pendingPrefix.isBlank()) line else "$pendingPrefix $line"
                }
            }
        }
        if (pendingPrefix.isNotBlank()) {
            // Attach trailing fragment if it isn't empty junk
            if (rows.isNotEmpty() && pendingPrefix.length < 40 && !onClinicTableAnchorRegex.containsMatchIn(pendingPrefix)) {
                rows[rows.lastIndex] = (rows.last() + " " + pendingPrefix).trim()
            } else if (pendingPrefix.length >= 4) {
                rows += pendingPrefix
            }
        }
        return rows
    }

    private fun parseOnClinicTableRow(row: String): ParsedPrescriptionDraft? {
        val m = onClinicTableAnchorRegex.find(row) ?: return parseSinglePrescriptionLine(row)
        val medName = row.substring(0, m.range.first)
            .replace(Regex("""^[\-\*\•\d\.\)\|\s]+"""), "")
            .replace("|", " ")
            .replace(Regex("""\s{2,}"""), " ")
            .trim()
            .take(65)
        if (medName.length < 2) return null

        val daysFromTable = m.groupValues[2].toIntOrNull()?.coerceIn(1, 365)
        val comment = row.substring(m.range.last + 1)
            .replace("|", " ")
            .replace(Regex("""\s{2,}"""), " ")
            .trim()

        val nameStrength = ci("""(\d+[.,]?\d*)\s*(мг|mg|г|g|мкг|mcg|мо|iu|мл|ml)""").find(medName)
        val commentUnitMatch = ci("""(\d+[.,]?\d*)\s*(мг|mg|г|g|мкг|mcg|мо|iu|мл|ml|табл\w*|капс\w*|caps|зрошен\w*|крап\w*|саше)""")
            .find(comment)

        val unit = when ((nameStrength?.groupValues?.getOrNull(2) ?: commentUnitMatch?.groupValues?.getOrNull(2))?.lowercase()) {
            "мг", "mg" -> SupplementUnit.MG
            "г", "g" -> SupplementUnit.G
            "мкг", "mcg" -> SupplementUnit.MCG
            "мо", "iu" -> SupplementUnit.IU
            "мл", "ml" -> SupplementUnit.ML
            else -> SupplementUnit.CAPSULE
        }

        val doseAmount = if (nameStrength != null) {
            nameStrength.groupValues[1].replace(',', '.').toDoubleOrNull() ?: 1.0
        } else {
            commentUnitMatch?.groupValues?.getOrNull(1)?.replace(',', '.')?.toDoubleOrNull() ?: 1.0
        }

        val timesPerDay = parseTimesPerDay(comment.ifBlank { row })
        val mealRelation = parseMealRelation(comment.ifBlank { row })
        val durationDays = daysFromTable ?: extractDays(comment)
        val ingredient = inferActiveIngredient("$medName $comment")

        return ParsedPrescriptionDraft(
            medicationName = medName,
            activeIngredient = ingredient,
            doseAmount = doseAmount,
            unit = unit,
            timesPerDay = timesPerDay,
            mealRelation = mealRelation,
            durationDays = durationDays,
            instructions = comment.ifBlank { row }
        )
    }

    private fun extractFreeForm(lines: List<String>): List<ParsedPrescriptionDraft> {
        val list = mutableListOf<ParsedPrescriptionDraft>()
        val dosageHintRegex = ci(
            """(\d+[.,]?\d*)\s*(мг|mg|г|g|мкг|mcg|мо|iu|мл|ml|таб|капс|caps|саше|крап)|\d+\s*р/?д|\d+\s*раз|\b(двічі|тричі|ранок|вечір|днів|дня|тижн)\b"""
        )
        val headerNoise = ci("""^(пацієнт|дата|лікар|клініка|скарги|діагноз|рекомендації|призначення|лікування|огляд|телефон|адреса)\s*:?$""")
        val nonRxLine = ci(
            """^(скарги|діагноз|вік|дата|пульс|тиск|температура|контрол|повторн|наступн|рекоменд|висновок|лікар|клініка|огляд|код\s+єдрпоу|реєстраційне|відділення|одеська\s+філія|попередн)"""
        )

        for (rawLine in lines) {
            val line = rawLine
                .replace(Regex("""^[\-\*\•\d\.\)\s]+"""), "")
                .trim()
            if (line.length < 4 || headerNoise.matches(line) || nonRxLine.containsMatchIn(line)) continue

            val looksLikeNumberedOrBulletRx = Regex("""^(\d+[\.\)]|[\-\*\•])\s*""").containsMatchIn(rawLine)
            val hasDosageCue = dosageHintRegex.containsMatchIn(line)
            val hasKnownIngredient = ingredientAliases.any { it.first.containsMatchIn(line) }

            if (!hasDosageCue && !hasKnownIngredient && !looksLikeNumberedOrBulletRx) continue

            val draft = parseSinglePrescriptionLine(line) ?: continue
            if (list.none { it.medicationName.equals(draft.medicationName, ignoreCase = true) }) {
                list += draft
            }
        }
        return list
    }

    private fun parseSinglePrescriptionLine(line: String): ParsedPrescriptionDraft? {
        if (line.length < 3) return null
        val namePart = line
            .split(ci("""\s+(?=\d+[.,]?\d*\s*(мг|mg|г|g|мкг|mcg|мо|iu|мл|ml|таб|капс|caps|по(?=\s)))|\s+по\s+\d+|\s*[-—:]\s*"""))
            .firstOrNull()
            ?.trim()
            ?.take(60)
            .orEmpty()
        val medName = if (namePart.length >= 2) namePart else line.take(45)

        val unitMatch = ci("""(\d+[.,]?\d*)\s*(мг|mg|г|g|мкг|mcg|мо|iu|мл|ml|таб|капс|caps|скуп|scoop)""").find(line)
        val unit = when (unitMatch?.groupValues?.getOrNull(2)?.lowercase()) {
            "мг", "mg" -> SupplementUnit.MG
            "г", "g" -> SupplementUnit.G
            "мкг", "mcg" -> SupplementUnit.MCG
            "мо", "iu" -> SupplementUnit.IU
            "мл", "ml" -> SupplementUnit.ML
            "скуп", "scoop" -> SupplementUnit.SCOOP
            else -> SupplementUnit.CAPSULE
        }
        val doseAmount = if (unit == SupplementUnit.CAPSULE || unit == SupplementUnit.ML) {
            ci("""по\s+(\d+[.,]?\d*)\s*(таб|капс|caps|мл|ml)""")
                .find(line)?.groupValues?.getOrNull(1)?.replace(',', '.')?.toDoubleOrNull()
                ?: unitMatch?.groupValues?.getOrNull(1)?.replace(',', '.')?.toDoubleOrNull()
                ?: 1.0
        } else {
            unitMatch?.groupValues?.getOrNull(1)?.replace(',', '.')?.toDoubleOrNull() ?: 1.0
        }

        val timesPerDay = parseTimesPerDay(line)
        val mealRelation = parseMealRelation(line)
        val durationDays = extractDays(line)
        val ingredient = inferActiveIngredient(line)

        return ParsedPrescriptionDraft(
            medicationName = medName,
            activeIngredient = ingredient,
            doseAmount = doseAmount,
            unit = unit,
            timesPerDay = timesPerDay,
            mealRelation = mealRelation,
            durationDays = durationDays,
            instructions = line
        )
    }

    private fun parseTimesPerDay(text: String): Int = when {
        ci("""4\s*(р/?д|раз[аиі]?в?(\s+на\s+(день|добу))?|times)|\b4x\b""").containsMatchIn(text) -> 4
        ci("""3\s*(р/?д|раз[аиі]?в?(\s+на\s+(день|добу))?|times)|тричі|\b3x\b""").containsMatchIn(text) -> 3
        ci("""2\s*(р/?д|раз[аиі]?в?(\s+на\s+(день|добу))?|times)|двічі|ранок.*вечір|\b2x\b""").containsMatchIn(text) -> 2
        else -> 1
    }

    private fun parseMealRelation(text: String): MealRelation = when {
        ci("""натще|до снідан|empty stomach""").containsMatchIn(text) -> MealRelation.EMPTY_STOMACH
        ci("""перед\s+сном|на\s+ніч|bedtime""").containsMatchIn(text) -> MealRelation.BEDTIME
        ci("""під\s+час\s+їжі|з\s+їжею|with meal""").containsMatchIn(text) -> MealRelation.WITH_MEAL
        ci("""до\s+їжі|перед\s+їжею|за\s+\d+\s*хв\s*(до|перед)\s*(їжі|їжею)|before meal""").containsMatchIn(text) -> MealRelation.BEFORE_MEAL
        ci("""після\s+їжі|after meal""").containsMatchIn(text) -> MealRelation.AFTER_MEAL
        else -> MealRelation.AFTER_MEAL
    }

    fun inferActiveIngredient(text: String): String? =
        ingredientAliases.firstOrNull { (rx, _) -> rx.containsMatchIn(text) }?.second

    fun parseFlexibleDate(text: String): LocalDate? {
        dotDateRegex.find(text)?.let { m ->
            runCatching { LocalDate.parse(m.value, DateTimeFormatter.ofPattern("dd.MM.yyyy")) }
                .getOrNull()?.let { return it }
        }
        dashDateRegex.find(text)?.let { m ->
            runCatching { LocalDate.parse(m.value, DateTimeFormatter.ofPattern("dd-MM-yyyy")) }
                .getOrNull()?.let { return it }
        }
        isoDateRegex.find(text)?.let { m ->
            runCatching { LocalDate.parse(m.value) }.getOrNull()?.let { return it }
        }
        ukrMonthDateRegex.find(text)?.let { m ->
            val day = m.groupValues[1].toIntOrNull() ?: return@let
            val word = m.groupValues[2].lowercase()
            val year = m.groupValues[3].toIntOrNull() ?: return@let
            val month = monthStems.firstOrNull { (stem, _) -> word.startsWith(stem) }?.second
            if (month != null && day in 1..31 && year in 1990..2100) {
                return runCatching { LocalDate.of(year, month, day) }.getOrNull()
            }
        }
        return null
    }

    private fun extractDays(text: String): Int? {
        ci("""(\d{1,3})\s*(дн|дня|днів|доб|days?)""").find(text)?.let {
            return it.groupValues[1].toIntOrNull()?.coerceIn(1, 365)
        }
        ci("""(\d{1,2})\s*(тижн|тижд|weeks?)""").find(text)?.let {
            return it.groupValues[1].toIntOrNull()?.times(7)?.coerceIn(1, 365)
        }
        ci("""(\d{1,2})\s*(міс|months?)""").find(text)?.let {
            return it.groupValues[1].toIntOrNull()?.times(30)?.coerceIn(1, 365)
        }
        return null
    }

    private fun sanitizeDiagnosisText(raw: String?): String? {
        if (raw.isNullOrBlank()) return null
        val cleaned = raw
            .replace(ci("""^(основний|основной|супутній|сопутствующий|primary|main)\s*[:\-]?\s*"""), "")
            .trim()
        if (cleaned.isBlank()) return null
        val low = cleaned.lowercase().trimEnd(':', '.', '-')
        if (low in setOf("основний", "основной", "супутній", "сопутствующий", "primary", "main", "консультація", "консультация")) {
            return null
        }
        return cleaned
    }
}
