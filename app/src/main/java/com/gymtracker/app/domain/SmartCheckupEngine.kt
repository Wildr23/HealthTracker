package com.gymtracker.app.domain

import com.gymtracker.app.data.db.DoctorVisitEntity
import com.gymtracker.app.data.db.LabReportWithMarkers
import com.gymtracker.app.data.db.MedicalCaseEntity
import com.gymtracker.app.data.db.SupplementUnit
import com.gymtracker.app.data.db.SupplementWithSchedules
import java.time.Instant
import java.time.LocalDate
import java.time.temporal.ChronoUnit

enum class CheckupUrgency {
    DUE_NOW,
    SOON_30D,
    UP_TO_DATE
}

data class CheckupRecommendation(
    val id: String,
    val markerCodes: List<String>,
    val urgency: CheckupUrgency,
    val titleUk: String,
    val titleEn: String,
    val reasonUk: String,
    val reasonEn: String,
    val lastTestedDate: LocalDate?
)

data class CheckupPlan(
    val items: List<CheckupRecommendation>,
    val dueNowCount: Int,
    val prepChecklist48hUk: List<String>,
    val prepChecklist48hEn: List<String>,
    val exportTextUk: String,
    val exportTextEn: String
)

object SmartCheckupEngine {

    fun buildPlan(
        reports: List<LabReportWithMarkers>,
        stack: List<SupplementWithSchedules>,
        weightKg: Double,
        readiness: DailyReadinessSnapshot?,
        lastWorkoutAt: Instant?,
        today: LocalDate = LocalDate.now(),
        now: Instant = Instant.now(),
        followUpVisits: List<DoctorVisitEntity> = emptyList(),
        cases: List<MedicalCaseEntity> = emptyList(),
        isMale: Boolean = true
    ): CheckupPlan {
        val validReports = reports.filter { it.report.deletedAt == null }
            .sortedByDescending { it.report.reportDate }

        val lastDateByCode = mutableMapOf<String, LocalDate>()
        val latestMarkerByCode = mutableMapOf<String, com.gymtracker.app.data.db.LabMarkerEntity>()
        for (rwm in validReports) {
            for (m in rwm.markers) {
                if (m.deletedAt == null && m.markerCode !in lastDateByCode) {
                    lastDateByCode[m.markerCode] = rwm.report.reportDate
                    latestMarkerByCode[m.markerCode] = m
                }
            }
        }

        val items = mutableListOf<CheckupRecommendation>()
        val tagsInStack = stack.map { SupplementInteractionEngine.classify(it.item) }.toSet()

        val doseMgRegex = Regex("""(\d+(?:[.,]\d+)?)\s*(?:mg|мг)\b""", RegexOption.IGNORE_CASE)
        val doseIuRegex = Regex("""(\d+(?:[.,]\d+)?)\s*(?:iu|мо|ме)\b""", RegexOption.IGNORE_CASE)

        fun urgencyFor(codes: List<String>, intervalDays: Long): Pair<CheckupUrgency, LocalDate?> {
            if (codes.isEmpty()) return CheckupUrgency.UP_TO_DATE to null
            val dates = codes.mapNotNull { lastDateByCode[it] }.sorted()
            if (dates.isEmpty()) return CheckupUrgency.DUE_NOW to null
            val coverage = dates.size.toDouble() / codes.size.toDouble()
            // Require >= 60% panel marker coverage so a single glucose reading never marks an 18-marker panel UP_TO_DATE.
            if (coverage < 0.60) {
                return CheckupUrgency.DUE_NOW to dates.first()
            }
            // Use median (lower-median) date of tested markers instead of max() so stale markers are not masked.
            val representativeDate = dates[(dates.size - 1) / 2]
            val daysAgo = ChronoUnit.DAYS.between(representativeDate, today)
            val urg = when {
                daysAgo >= intervalDays -> CheckupUrgency.DUE_NOW
                daysAgo >= intervalDays - 30 -> CheckupUrgency.SOON_30D
                else -> CheckupUrgency.UP_TO_DATE
            }
            return urg to representativeDate
        }

        // 1. Annual Preventive Core Panel (Heart, Metabolic, Liver/Kidney, Blood, Thyroid)
        val highMassOrCreatine = weightKg >= 95.0 || IngredientTag.CREATINE in tagsInStack
        val kidneyCode = if (highMassOrCreatine) "CYSTATIN_C" else "CREATININE"
        val baseCodes = listOf(
            "HEMOGLOBIN", "HS_CRP", "GLUCOSE", "HBA1C", "INSULIN",
            "LDL", "HDL", "TRIGLYCERIDES", "APOB",
            "ALT", "AST", "GGT", kidneyCode, "TSH", "FERRITIN", "VITAMIN_D", "VITAMIN_B12", "HOMOCYSTEINE"
        )
        val (baseUrg, baseDate) = urgencyFor(baseCodes, 365L)
        items += CheckupRecommendation(
            id = "checkup_annual_base",
            markerCodes = baseCodes,
            urgency = baseUrg,
            titleUk = "Щорічний базовий чекап атлета (ЗАК, серце, печінка, ${if (highMassOrCreatine) "Цистатин C" else "нирки"}, обмін)",
            titleEn = "Annual Athlete Base Checkup (CBC, lipids/ApoB, liver, ${if (highMassOrCreatine) "Cystatin C" else "kidney"}, metabolic)",
            reasonUk = if (highMassOrCreatine) {
                "Комплексний контроль раз на 12 міс. Для ваги ${weightKg.toInt()} кг / креатину включено Цистатин C і ГГТ замість хибних тривог."
            } else {
                "Профілактичний чекап раз на 12 міс. + тиск АТ і ЕКГ/ЕхоКГ."
            },
            reasonEn = if (highMassOrCreatine) {
                "Full 12-month screening including Cystatin C & GGT tailored for heavier lifters on creatine."
            } else {
                "Preventive 12-month screening alongside blood pressure and ECG check."
            },
            lastTestedDate = baseDate
        )

        // 2. Hormone Panel (12m normal, 6m if low readiness/sleep strain)
        val hormoneInterval = if (readiness?.status == ReadinessStatus.LOW || (readiness?.avgSleep7dMinutes ?: 500) < 390) 180L else 365L
        val hormoneCodes = listOf("TESTOSTERONE_TOTAL", "SHBG", "LH", "FSH", "ESTRADIOL", "PROLACTIN")
        val (hormUrg, hormDate) = urgencyFor(hormoneCodes, hormoneInterval)
        items += CheckupRecommendation(
            id = "checkup_hormones",
            markerCodes = hormoneCodes,
            urgency = hormUrg,
            titleUk = "Гормональна панель (Тестостерон заг., ГСПГ, ЛГ, ФСГ, E2, Пролактин)",
            titleEn = "Hormone Panel (Total T, SHBG, LH, FSH, Estradiol, Prolactin)",
            reasonUk = if (hormoneInterval == 180L) {
                "Сон/готовність знижені — варто оновлювати гормональний профіль раз на 6–12 місяців."
            } else {
                "Базовий контроль гормонального відновлення раз на 12 місяців."
            },
            reasonEn = if (hormoneInterval == 180L) {
                "Suppressed readiness/sleep warrants a 6–12 month hormone axis check."
            } else {
                "Baseline annual endocrine & recovery check."
            },
            lastTestedDate = hormDate
        )

        // 3. Targeted 90-day Re-test ONLY for markers that were out of range in the latest lab
        val upperRiskCodes = setOf(
            "LDL", "NON_HDL", "TRIGLYCERIDES", "ATHEROGENIC_INDEX", "GLUCOSE",
            "INSULIN", "HOMA_IR", "HBA1C", "HS_CRP", "HOMOCYSTEINE",
            "ALT", "AST", "GGT", "FERRITIN", "URIC_ACID", "TSH", "PROLACTIN", "ESTRADIOL"
        )
        val outOfRangeCodes = latestMarkerByCode.values.mapNotNull { m ->
            val zone = LabReferenceCatalog.evaluateZoneForSex(
                code = m.markerCode,
                value = m.value,
                labMin = m.labRefMin,
                labMax = m.labRefMax,
                optMin = m.athleteOptMin,
                optMax = m.athleteOptMax,
                isMale = isMale
            )
            val isActionableHighOpt = zone == MarkerZone.ABOVE_OPT && m.markerCode in upperRiskCodes
            if (zone == MarkerZone.BELOW_LAB || zone == MarkerZone.BELOW_OPT || zone == MarkerZone.ABOVE_LAB || isActionableHighOpt) {
                m.markerCode
            } else null
        }
        if (outOfRangeCodes.isNotEmpty()) {
            val oldestDeficitDate = outOfRangeCodes.mapNotNull { lastDateByCode[it] }.minOrNull()
            val daysAgo = oldestDeficitDate?.let { ChronoUnit.DAYS.between(it, today) } ?: 0L
            val urg = when {
                daysAgo >= 84L -> CheckupUrgency.DUE_NOW
                daysAgo >= 56L -> CheckupUrgency.SOON_30D
                else -> CheckupUrgency.UP_TO_DATE
            }
            val namesUk = outOfRangeCodes.mapNotNull { LabReferenceCatalog.findByCode(it)?.nameUk ?: latestMarkerByCode[it]?.markerName }
            val namesEn = outOfRangeCodes.mapNotNull { LabReferenceCatalog.findByCode(it)?.nameEn ?: latestMarkerByCode[it]?.markerName }
            items += CheckupRecommendation(
                id = "checkup_retest_deficits",
                markerCodes = outOfRangeCodes,
                urgency = urg,
                titleUk = "Контрольний ре-тест відхилень: ${namesUk.joinToString(", ")}",
                titleEn = "Targeted re-test for out-of-range markers: ${namesEn.joinToString(", ")}",
                reasonUk = "Попередній аналіз від $oldestDeficitDate показав відхилення — перездай тільки ці маркери через ~8–12 тижнів.",
                reasonEn = "Prior lab ($oldestDeficitDate) flagged deviations — re-test these targeted markers after 8–12 weeks.",
                lastTestedDate = oldestDeficitDate
            )
        }

        // 4. Stack-triggered safety checkups (High Zinc without Copper; High D3)
        val dailyZincMg = stack
            .filter { SupplementInteractionEngine.classify(it.item) == IngredientTag.ZINC }
            .sumOf { sw ->
                val dosesPerDay = sw.schedules.count { it.enabled && it.deletedAt == null }.coerceAtLeast(1)
                val mgPerDose = when (sw.item.unit) {
                    SupplementUnit.MCG -> sw.item.defaultDose * 0.001
                    SupplementUnit.G -> sw.item.defaultDose * 1000.0
                    SupplementUnit.CAPSULE, SupplementUnit.SCOOP -> {
                        val parsedMg = doseMgRegex.find("${sw.item.nameEn} ${sw.item.nameUk} ${sw.item.notes.orEmpty()}")
                            ?.groupValues?.getOrNull(1)?.replace(',', '.')?.toDoubleOrNull()
                        if (parsedMg != null) parsedMg * sw.item.defaultDose else sw.item.defaultDose * 15.0
                    }
                    else -> sw.item.defaultDose
                }
                mgPerDose * dosesPerDay
            }
        val highZinc = dailyZincMg >= 25.0
        if (highZinc && IngredientTag.COPPER !in tagsInStack) {
            val zCodes = listOf("ZINC", "COPPER")
            val (zUrg, zDate) = urgencyFor(zCodes, 180L)
            items += CheckupRecommendation(
                id = "checkup_zinc_copper",
                markerCodes = zCodes,
                urgency = zUrg,
                titleUk = "Контроль Цинк + Мідь (при курсі Цинку ≥25 мг)",
                titleEn = "Zinc + Copper balance check (Zinc ≥25 mg course)",
                reasonUk = "Тривалий прийом високого цинку знижує рівень міді; перевіряй раз на 6 міс.",
                reasonEn = "Chronic Zinc ≥25 mg can deplete Copper; check every 6 months.",
                lastTestedDate = zDate
            )
        }

        val dailyD3Iu = stack
            .filter { SupplementInteractionEngine.classify(it.item) == IngredientTag.VITAMIN_D3 }
            .sumOf { sw ->
                val dosesPerDay = sw.schedules.count { it.enabled && it.deletedAt == null }.coerceAtLeast(1)
                val iuPerDose = when (sw.item.unit) {
                    SupplementUnit.MCG -> sw.item.defaultDose * 40.0
                    SupplementUnit.MG -> sw.item.defaultDose * 40_000.0
                    SupplementUnit.CAPSULE, SupplementUnit.SCOOP -> {
                        val parsedIu = doseIuRegex.find("${sw.item.nameEn} ${sw.item.nameUk} ${sw.item.notes.orEmpty()}")
                            ?.groupValues?.getOrNull(1)?.replace(',', '.')?.toDoubleOrNull()
                        if (parsedIu != null) parsedIu * sw.item.defaultDose else sw.item.defaultDose * 2000.0
                    }
                    else -> sw.item.defaultDose
                }
                iuPerDose * dosesPerDay
            }
        val highD3 = dailyD3Iu >= 4000.0
        if (highD3) {
            val dCodes = listOf("VITAMIN_D", "CALCIUM_IONIZED")
            val (dUrg, dDate) = urgencyFor(dCodes, 180L)
            items += CheckupRecommendation(
                id = "checkup_d3_calcium",
                markerCodes = dCodes,
                urgency = dUrg,
                titleUk = "Контроль D3 (25-OH) + Кальцій іонізований",
                titleEn = "Vitamin D (25-OH) + Ionized Calcium safety check",
                reasonUk = "У стеку 4000+ МО D3 — перевір рівень 25-OH та кальцію раз на 6 місяців.",
                reasonEn = "Running 4000+ IU D3 daily — monitor 25-OH and ionized calcium every 6 months.",
                lastTestedDate = dDate
            )
        }

        // 5. Scheduled doctor / medical case follow-ups (ignore overdue follow-ups on RESOLVED cases)
        val resolvedCaseIds = cases
            .filter { it.deletedAt == null && it.status == com.gymtracker.app.data.db.MedicalCaseStatus.RESOLVED }
            .map { it.id }
            .toSet()
        followUpVisits
            .filter { it.deletedAt == null && it.followUpDate != null && (it.caseId == null || it.caseId !in resolvedCaseIds) }
            .forEach { visit ->
                val fDate = visit.followUpDate ?: return@forEach
                val daysUntil = ChronoUnit.DAYS.between(today, fDate)
                if (daysUntil in -30..30) {
                    val urg = if (daysUntil <= 3) CheckupUrgency.DUE_NOW else CheckupUrgency.SOON_30D
                    val docLabel = listOfNotNull(visit.specialty.takeIf { it.isNotBlank() }, visit.clinicName).joinToString(" • ")
                    items += CheckupRecommendation(
                        id = "followup_visit_${visit.id}",
                        markerCodes = emptyList(),
                        urgency = urg,
                        titleUk = "Повторний прийом ($fDate): $docLabel",
                        titleEn = "Follow-up visit ($fDate): $docLabel",
                        reasonUk = visit.diagnosis?.let { "Контроль по діагнозу: $it" } ?: "Запланований контрольний огляд після візиту ${visit.visitDate}.",
                        reasonEn = visit.diagnosis?.let { "Follow-up for: $it" } ?: "Scheduled follow-up from visit on ${visit.visitDate}.",
                        lastTestedDate = visit.visitDate
                    )
                }
            }

        val scheduledCaseDates = followUpVisits
            .filter { it.deletedAt == null && it.caseId != null && it.followUpDate != null }
            .map { it.caseId!! to it.followUpDate!! }
            .toSet()
        cases.filter { it.deletedAt == null && it.followUpDate != null && it.status != com.gymtracker.app.data.db.MedicalCaseStatus.RESOLVED }
            .forEach { mc ->
                val fDate = mc.followUpDate ?: return@forEach
                val daysUntil = ChronoUnit.DAYS.between(today, fDate)
                if (daysUntil in -30..30 && (mc.id to fDate) !in scheduledCaseDates) {
                    val urg = if (daysUntil <= 3) CheckupUrgency.DUE_NOW else CheckupUrgency.SOON_30D
                    items += CheckupRecommendation(
                        id = "followup_case_${mc.id}",
                        markerCodes = emptyList(),
                        urgency = urg,
                        titleUk = "Контроль кейсу ($fDate): ${mc.title}",
                        titleEn = "Case follow-up ($fDate): ${mc.title}",
                        reasonUk = mc.summaryNotes ?: "Запланована перевірка статусу кейсу.",
                        reasonEn = mc.summaryNotes ?: "Scheduled medical case check-in.",
                        lastTestedDate = mc.startDate
                    )
                }
            }

        val sortedItems = items.sortedBy {
            when (it.urgency) {
                CheckupUrgency.DUE_NOW -> 0
                CheckupUrgency.SOON_30D -> 1
                CheckupUrgency.UP_TO_DATE -> 2
            }
        }

        // 48h pre-lab preparation checklist
        val hoursSinceWorkout = lastWorkoutAt?.let { java.time.Duration.between(it, now).toHours() }
        val hasRecentGym = hoursSinceWorkout != null && hoursSinceWorkout in 0..48
        val hasBiotinRisk = IngredientTag.B_COMPLEX in tagsInStack || IngredientTag.MULTIVITAMIN in tagsInStack

        val prepUk = buildList {
            if (hasRecentGym) {
                add("⚠️ Останнє тренування було $hoursSinceWorkout год тому — краще зачекати до 48 год, щоб не завищити АСТ/АЛТ/КФК.")
            } else {
                add("✓ Не роби важких силових тренувань за 48 год до здачі крові.")
            }
            if (hasBiotinRisk) {
                add("⚠️ У стеку є B-комплекс/Мультивітамін: призупини Біотин за 48 год до здачі гормонів і ТТГ.")
            }
            add("• Здавай кров вранці 08:00–10:00 строго натще (дозволена чиста вода без газу).")
            add("• За 12 год виключи алкоголь, каву та енергетики.")
        }
        val prepEn = buildList {
            if (hasRecentGym) {
                add("⚠️ Last workout was ${hoursSinceWorkout}h ago — wait 48h to avoid false AST/ALT spikes.")
            } else {
                add("✓ Avoid heavy lifting for 48 hours prior to blood draw.")
            }
            if (hasBiotinRisk) {
                add("⚠️ Pause B-Complex / Biotin for 48h before thyroid & hormone panels.")
            }
            add("• Draw blood fasted between 08:00–10:00 AM (plain water is fine).")
            add("• Skip alcohol, coffee, and energy drinks for 12h prior.")
        }

        // Copy-ready list for labs (all DUE_NOW codes deduplicated; if none due, include top item)
        val dueCodes = sortedItems
            .filter { it.urgency == CheckupUrgency.DUE_NOW }
            .flatMap { it.markerCodes }
            .distinct()
            .ifEmpty { baseCodes }

        val exportUk = buildString {
            appendLine("Health Tracker — Список аналізів для чекапу ($today):")
            dueCodes.forEach { code ->
                val spec = LabReferenceCatalog.findByCode(code)
                appendLine("• ${spec?.nameUk ?: code}")
            }
            appendLine()
            appendLine("Підготовка: 08:00–10:00 натще, 48 год без важких тренувань і Біотину.")
        }.trim()

        val exportEn = buildString {
            appendLine("Health Tracker — Lab Checkup List ($today):")
            dueCodes.forEach { code ->
                val spec = LabReferenceCatalog.findByCode(code)
                appendLine("• ${spec?.nameEn ?: code}")
            }
            appendLine()
            appendLine("Prep: 08:00–10:00 AM fasted, 48h without heavy training or Biotin.")
        }.trim()

        return CheckupPlan(
            items = sortedItems,
            dueNowCount = sortedItems.count { it.urgency == CheckupUrgency.DUE_NOW },
            prepChecklist48hUk = prepUk,
            prepChecklist48hEn = prepEn,
            exportTextUk = exportUk,
            exportTextEn = exportEn
        )
    }
}
