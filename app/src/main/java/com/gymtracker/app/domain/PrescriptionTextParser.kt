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
        ci("""он[\s\-]?кл[іи]н[іи]к|on[\s\-]?clinic""") to "ОН Клінік Одеса",
        ci("""одрекс|odrex""") to "Одрекс",
        ci("""[іи]нто[\s\-]?сана|into[\s\-]?sana""") to "Інто-Сана",
        ci("""добробут|dobrobut""") to "Добробут",
        ci("""мед[іи]ком|medikom""") to "Медіком",
        ci("""с[іи]нево|synevo""") to "Сінево",
        ci("""д[іи]ла|dila""") to "Діла"
    )

    private val specialties = listOf(
        "Терапевт" to ci("""терапевт|general\s+practitioner"""),
        "ЛОР / Отоларинголог" to ci("""отоларинголог|(?<![\p{L}])лор(?![\p{L}])|\bent\b"""),
        "Гастроентеролог" to ci("""гастроентеролог|gastroenterolog"""),
        "Ортопед-травматолог" to ci("""ортопед|травматолог|orthoped"""),
        "Кардіолог" to ci("""кард[іи]олог|cardiolog"""),
        "Ендокринолог" to ci("""ендокринолог|endocrinolog"""),
        "Невролог" to ci("""невролог|невропатолог|neurolog"""),
        "Уролог" to ci("""уролог|urolog"""),
        "Дерматолог" to ci("""дерматолог|dermatolog""")
    )

    private val ingredientAliases: List<Pair<Regex, String>> = listOf(
        ci("""аугментин|амоксиклав|амоксицил|amoxicillin|augmentin""") to "Амоксицилін",
        ci("""сумамед|азитром|azithrom""") to "Азитроміцин",
        ci("""юнідокс|доксицик|doxycycl""") to "Доксициклін",
        ci("""ципрофлокс|левофлокс|моксифлокс|ciproflox|levoflox""") to "Фторхінолон",
        ci("""ібупроф|нурофен|імет|ibuprofen""") to "Ібупрофен",
        ci("""диклофенак|вольтарен|олфен|diclofenac""") to "Диклофенак",
        ci("""мелоксикам|моваліс|meloxicam""") to "Мелоксикам",
        ci("""німесил|німесул|nimesulide""") to "Німесулід",
        ci("""нольпаза|пантопразол|омепразол|омез|рабепразол|pantoprazol|omeprazol""") to "ІПП (Пантопразол/Омепразол)",
        ci("""еутирокс|l-тироксин|левотироксин|levothyrox""") to "Левотироксин",
        ci("""ентерол|лінекс|лактіал|біоспорин|пробіотик|probiotic|saccharomyces""") to "Пробіотик",
        ci("""глюкофаж|метформін|сіофор|metformin""") to "Метформін",
        ci("""аторва|розувастатин|крестор|atorvastatin|rosuvastatin""") to "Статин"
    )

    fun parse(rawText: String, today: LocalDate = LocalDate.now()): ParsedVisitDraft {
        val cleaned = rawText.replace("\r\n", "\n").trim()
        if (cleaned.isBlank()) return ParsedVisitDraft(visitDate = today, rawText = rawText)

        val lines = cleaned.lines().map { it.trim() }.filter { it.isNotEmpty() }

        val clinic = clinicMatchers.firstOrNull { (rx, _) -> rx.containsMatchIn(cleaned) }?.second
        val specialty = specialties.firstOrNull { (_, rx) -> rx.containsMatchIn(cleaned) }?.first ?: ""

        val dateRegexDot = Regex("""\b(\d{2})\.(\d{2})\.(\d{4})\b""")
        val dateRegexIso = Regex("""\b(\d{4})-(\d{2})-(\d{2})\b""")
        val allDates = buildList {
            dateRegexDot.findAll(cleaned).forEach { m ->
                runCatching { LocalDate.parse(m.value, DateTimeFormatter.ofPattern("dd.MM.yyyy")) }
                    .getOrNull()?.let(::add)
            }
            dateRegexIso.findAll(cleaned).forEach { m ->
                runCatching { LocalDate.parse(m.value) }.getOrNull()?.let(::add)
            }
        }
        val visitDate = allDates.firstOrNull { !it.isAfter(today.plusDays(1)) } ?: today
        val followUpDate = lines
            .firstOrNull { ci("""контрол|повторн|через|follow[\s\-]?up""").containsMatchIn(it) }
            ?.let { line ->
                val explicit = dateRegexDot.find(line)?.let {
                    runCatching { LocalDate.parse(it.value, DateTimeFormatter.ofPattern("dd.MM.yyyy")) }.getOrNull()
                } ?: dateRegexIso.find(line)?.let {
                    runCatching { LocalDate.parse(it.value) }.getOrNull()
                }
                explicit ?: extractDays(line)?.let { visitDate.plusDays(it.toLong()) }
            }

        val docPrefix = ci("""^(лікар|доктор|dr\.?|лікуючий лікар)\s*[:\-]?\s*""")
        val doctorName = lines.firstOrNull { line -> docPrefix.containsMatchIn(line) }
            ?.replace(docPrefix, "")
            ?.takeIf { it.length in 3..60 }

        val complaints = extractLabeledValue(lines, ci("""^(скарги|complaints?)\s*[:\-]\s*(.+)$"""))
        val diagnosis = extractLabeledValue(lines, ci("""^(діагноз|висновок|diagnosis)\s*[:\-]\s*(.+)$"""))

        val prescriptions = extractPrescriptions(lines)
        val notes = lines
            .filter { ci("""рекоменд|заключ|висновок|приміт""").containsMatchIn(it) }
            .take(4)
            .joinToString("\n")
            .takeIf { it.isNotBlank() }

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

    private fun extractLabeledValue(lines: List<String>, regex: Regex): String? {
        for (line in lines) {
            val m = regex.find(line) ?: continue
            val value = m.groupValues.getOrNull(2)?.trim().orEmpty()
            if (value.isNotBlank()) return value
        }
        return null
    }

    private fun extractPrescriptions(lines: List<String>): List<ParsedPrescriptionDraft> {
        val list = mutableListOf<ParsedPrescriptionDraft>()
        val dosageHintRegex = ci(
            """(\d+[.,]?\d*)\s*(мг|mg|г|g|мкг|mcg|мо|iu|мл|ml|таб|капс|caps|саше|крап)|\d+\s*р/?д|(?<![\p{L}])(двічі|тричі|ранок|вечір|днів|дня|тижн)"""
        )
        val headerNoise = ci("""^(пацієнт|дата|лікар|клініка|скарги|діагноз|рекомендації|призначення|лікування|огляд|телефон|адреса)\s*:?$""")
        val nonRxLine = ci("""^(скарги|діагноз|вік|дата|пульс|тиск|температура|контрол|повторн|наступн|рекоменд|висновок|лікар|клініка|огляд)""")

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

        val timesPerDay = when {
            ci("""4\s*(р/?д|рази|times)|\b4x\b""").containsMatchIn(line) -> 4
            ci("""3\s*(р/?д|рази|times)|тричі|\b3x\b""").containsMatchIn(line) -> 3
            ci("""2\s*(р/?д|рази|times)|двічі|ранок.*вечір|\b2x\b""").containsMatchIn(line) -> 2
            else -> 1
        }

        val mealRelation = when {
            ci("""натще|до снідан|empty stomach""").containsMatchIn(line) -> MealRelation.EMPTY_STOMACH
            ci("""перед\s+сном|на\s+ніч|bedtime""").containsMatchIn(line) -> MealRelation.BEDTIME
            ci("""під\s+час\s+їжі|з\s+їжею|with meal""").containsMatchIn(line) -> MealRelation.WITH_MEAL
            ci("""до\s+їжі|перед\s+їжею|за\s+\d+\s*хв\s*(до|перед)\s*(їжі|їжею)|before meal""").containsMatchIn(line) -> MealRelation.BEFORE_MEAL
            ci("""після\s+їжі|after meal""").containsMatchIn(line) -> MealRelation.AFTER_MEAL
            else -> MealRelation.AFTER_MEAL
        }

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

    fun inferActiveIngredient(text: String): String? =
        ingredientAliases.firstOrNull { (rx, _) -> rx.containsMatchIn(text) }?.second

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
}
