package com.gymtracker.app.domain

import com.gymtracker.app.data.db.AllergyRecordEntity
import com.gymtracker.app.data.db.LabReportWithMarkers
import com.gymtracker.app.data.db.MedicalCaseEntity
import com.gymtracker.app.data.db.MedicalCaseStatus
import com.gymtracker.app.data.db.MedicalPrescriptionEntity
import com.gymtracker.app.data.db.SupplementCategory
import com.gymtracker.app.data.db.SupplementWithSchedules
import java.time.LocalDate
import java.util.Locale
import kotlin.math.roundToInt

object DoctorBriefGenerator {

    fun generate(
        isUk: Boolean,
        weightKg: Double,
        heightCm: Int,
        birthYear: Int,
        fatPercent: Double?,
        leanBodyMassKg: Double?,
        readiness: DailyReadinessSnapshot?,
        allergies: List<AllergyRecordEntity>,
        activeCases: List<MedicalCaseEntity>,
        prescriptions: List<MedicalPrescriptionEntity>,
        stack: List<SupplementWithSchedules>,
        latestLabs: List<LabReportWithMarkers>,
        today: LocalDate = LocalDate.now(),
        isMale: Boolean = true
    ): String {
        val age = (today.year - birthYear).coerceIn(10, 110)
        val activeAllergies = allergies.filter { it.deletedAt == null }
        val openCases = activeCases.filter { it.deletedAt == null && it.status != MedicalCaseStatus.RESOLVED }
        val activeRx = prescriptions.filter {
            it.deletedAt == null && (it.endDate == null || !it.endDate.isBefore(today))
        }
        val supps = stack.filter { it.item.deletedAt == null }

        val flaggedMarkers = latestLabs
            .filter { it.report.deletedAt == null }
            .sortedByDescending { it.report.reportDate }
            .flatMap { rwm -> rwm.markers.filter { it.deletedAt == null }.map { rwm.report.reportDate to it } }
            .distinctBy { it.second.markerCode }
            .filter { (_, m) ->
                val zone = LabReferenceCatalog.evaluateZoneForSex(
                    code = m.markerCode,
                    value = m.value,
                    labMin = m.labRefMin,
                    labMax = m.labRefMax,
                    optMin = m.athleteOptMin,
                    optMax = m.athleteOptMax,
                    isMale = isMale
                )
                zone != MarkerZone.OPTIMAL
            }
            .take(8)

        return buildString {
            if (isUk) {
                val sexLabelUk = if (isMale) "Чоловік" else "Жінка"
                appendLine("=== БРИФ ПАЦІЄНТА ДЛЯ ЛІКАРЯ ($today) ===")
                appendLine("Профіль: $sexLabelUk, $age р., зріст $heightCm см, вага ${String.format(Locale.US, "%.1f", weightKg)} кг" +
                    (fatPercent?.let { ", жир ${String.format(Locale.US, "%.1f", it)}%" } ?: "") +
                    (leanBodyMassKg?.let { ", суха маса ${String.format(Locale.US, "%.1f", it)} кг" } ?: ""))
                readiness?.let { r ->
                    val sleepH = r.avgSleep7dMinutes?.let { String.format(Locale.US, "%.1f год", it / 60.0) } ?: "—"
                    appendLine("Годинник (7–14д): сон $sleepH, ЧСС спокою ${r.latestRhr ?: "—"} уд/хв, SpO₂ ${r.latestSpo2?.roundToInt() ?: "—"}%")
                }
                appendLine()
                appendLine("⚠️ АЛЕРГІЇ ТА ПОБІЧНІ РЕАКЦІЇ:")
                if (activeAllergies.isEmpty()) {
                    appendLine("• Не зафіксовано")
                } else {
                    activeAllergies.forEach { a ->
                        appendLine("• ${a.substanceName} — ${a.reaction} (${a.severity1To5}/5)")
                    }
                }
                appendLine()
                appendLine("🩺 АКТИВНІ КЕЙСИ ТА ПРИЗНАЧЕНІ ЛІКИ:")
                if (openCases.isEmpty() && activeRx.isEmpty()) {
                    appendLine("• Активних курсів лікування немає")
                } else {
                    openCases.forEach { c ->
                        appendLine("• Кейс: ${c.title} (з ${c.startDate}${c.diagnosisCode?.let { ", МКХ: $it" } ?: ""})")
                    }
                    activeRx.forEach { rx ->
                        val ing = rx.activeIngredient?.let { " [$it]" } ?: ""
                        appendLine("• Препарат: ${rx.medicationName}$ing — ${rx.doseAmount} × ${rx.timesPerDay}/д (${rx.endDate?.let { "до $it" } ?: "тривало"})")
                    }
                }
                appendLine()
                appendLine("💊 ПОТОЧНИЙ СТЕК ДОБАВОК:")
                val nonMed = supps.filter { it.item.category != SupplementCategory.MEDICATION }
                if (nonMed.isEmpty()) {
                    appendLine("• Порожній")
                } else {
                    nonMed.forEach { sw ->
                        val cnt = sw.schedules.count { it.enabled && it.deletedAt == null }.coerceAtLeast(1)
                        appendLine("• ${sw.item.nameUk}: ${sw.item.defaultDose} ${sw.item.unit.name} × $cnt/д")
                    }
                }
                appendLine()
                appendLine("🧪 ВІДХИЛЕННЯ В ОСТАННІХ АНАЛІЗАХ:")
                if (flaggedMarkers.isEmpty()) {
                    appendLine("• Суттєвих відхилень не зафіксовано")
                } else {
                    flaggedMarkers.forEach { (dt, m) ->
                        appendLine("• ${m.markerName}: ${m.value} ${m.unit} ($dt)")
                    }
                }
            } else {
                val sexLabelEn = if (isMale) "Male" else "Female"
                appendLine("=== PATIENT CLINICAL BRIEF ($today) ===")
                appendLine("Profile: $sexLabelEn, ${age}yo, ${heightCm} cm, ${String.format(Locale.US, "%.1f", weightKg)} kg" +
                    (fatPercent?.let { ", body fat ${String.format(Locale.US, "%.1f", it)}%" } ?: "") +
                    (leanBodyMassKg?.let { ", LBM ${String.format(Locale.US, "%.1f", it)} kg" } ?: ""))
                readiness?.let { r ->
                    val sleepH = r.avgSleep7dMinutes?.let { String.format(Locale.US, "%.1f h", it / 60.0) } ?: "—"
                    appendLine("Wearable (7–14d): sleep $sleepH, RHR ${r.latestRhr ?: "—"} bpm, SpO₂ ${r.latestSpo2?.roundToInt() ?: "—"}%")
                }
                appendLine()
                appendLine("⚠️ ALLERGIES & INTOLERANCES:")
                if (activeAllergies.isEmpty()) {
                    appendLine("• None recorded")
                } else {
                    activeAllergies.forEach { a ->
                        appendLine("• ${a.substanceName} — ${a.reaction} (${a.severity1To5}/5)")
                    }
                }
                appendLine()
                appendLine("🩺 ACTIVE CASES & MEDICATIONS:")
                if (openCases.isEmpty() && activeRx.isEmpty()) {
                    appendLine("• No active prescriptions")
                } else {
                    openCases.forEach { c ->
                        appendLine("• Case: ${c.title} (since ${c.startDate}${c.diagnosisCode?.let { ", ICD: $it" } ?: ""})")
                    }
                    activeRx.forEach { rx ->
                        val ing = rx.activeIngredient?.let { " [$it]" } ?: ""
                        appendLine("• Rx: ${rx.medicationName}$ing — ${rx.doseAmount} × ${rx.timesPerDay}/d (${rx.endDate?.let { "until $it" } ?: "ongoing"})")
                    }
                }
                appendLine()
                appendLine("💊 CURRENT SUPPLEMENTS:")
                val nonMed = supps.filter { it.item.category != SupplementCategory.MEDICATION }
                if (nonMed.isEmpty()) {
                    appendLine("• None")
                } else {
                    nonMed.forEach { sw ->
                        val cnt = sw.schedules.count { it.enabled && it.deletedAt == null }.coerceAtLeast(1)
                        appendLine("• ${sw.item.nameEn}: ${sw.item.defaultDose} ${sw.item.unit.name} × $cnt/d")
                    }
                }
                appendLine()
                appendLine("🧪 RECENT LAB DEVIATIONS:")
                if (flaggedMarkers.isEmpty()) {
                    appendLine("• No significant deviations")
                } else {
                    flaggedMarkers.forEach { (dt, m) ->
                        appendLine("• ${m.markerName}: ${m.value} ${m.unit} ($dt)")
                    }
                }
            }
        }.trim()
    }
}
