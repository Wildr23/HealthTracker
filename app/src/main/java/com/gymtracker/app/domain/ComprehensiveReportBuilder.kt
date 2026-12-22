package com.gymtracker.app.domain

import com.gymtracker.app.data.db.AllergyRecordEntity
import com.gymtracker.app.data.db.BodyPainLogEntity
import com.gymtracker.app.data.db.BodyWeightEntity
import com.gymtracker.app.data.db.DailyVitalsEntity
import com.gymtracker.app.data.db.LabReportWithMarkers
import com.gymtracker.app.data.db.MedicalCaseEntity
import com.gymtracker.app.data.db.MedicalCaseStatus
import com.gymtracker.app.data.db.MedicalPrescriptionEntity
import com.gymtracker.app.data.db.SupplementCategory
import com.gymtracker.app.data.db.SupplementWithSchedules
import com.gymtracker.app.data.db.WorkoutFull
import com.gymtracker.app.data.prefs.UserPreferences
import com.gymtracker.app.data.scale.ScaleReadingSnapshot
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale
import kotlin.math.roundToInt

data class ReportSection(
    val heading: String,
    val bullets: List<String>
)

data class ComprehensiveReportDocument(
    val title: String,
    val subtitle: String,
    val generatedDate: LocalDate,
    val periodDays: Int,
    val sections: List<ReportSection>,
    val markdown: String
)

/**
 * Generates an anonymized 30-90 day holistic summary for physician or strength coach review
 * combining body composition, training load/progression, watch vitals, blood labs, and stack/EMR context.
 * Strictly excludes HRV.
 */
object ComprehensiveReportBuilder {

    fun build(
        periodDays: Int,
        isUk: Boolean,
        prefs: UserPreferences,
        completedWorkouts: List<WorkoutFull>,
        vitals: List<DailyVitalsEntity>,
        scaleReadings: Map<LocalDate, ScaleReadingSnapshot>,
        bodyWeights: List<BodyWeightEntity>,
        labs: List<LabReportWithMarkers>,
        stack: List<SupplementWithSchedules>,
        allergies: List<AllergyRecordEntity>,
        cases: List<MedicalCaseEntity>,
        prescriptions: List<MedicalPrescriptionEntity>,
        activePainLogs: List<BodyPainLogEntity>,
        now: Instant = Instant.now(),
        zoneId: ZoneId = ZoneId.systemDefault()
    ): ComprehensiveReportDocument {
        val safeDays = periodDays.coerceIn(7, 180)
        val today = LocalDate.now(zoneId)
        val startDate = today.minusDays((safeDays - 1).toLong())
        val age = (today.year - prefs.birthYear).coerceIn(14, 95)

        val scaleHistory = scaleReadings.entries
            .filter { !it.key.isBefore(startDate) && !it.key.isAfter(today) }
            .sortedBy { it.key }
        val validBw = bodyWeights.filter { it.deletedAt == null && !it.flaggedOutlier }.sortedBy { it.date }
        val bwWindow = validBw.filter { !it.date.isBefore(startDate) && !it.date.isAfter(today) }

        val latestScale = scaleHistory.lastOrNull()?.value ?: scaleReadings.entries.maxByOrNull { it.key }?.value
        val earliestScale = scaleHistory.firstOrNull()?.value
        val latestKg = latestScale?.weightKg ?: bwWindow.lastOrNull()?.kg ?: validBw.lastOrNull()?.kg ?: prefs.defaultBodyWeightKg
        val earliestKg = earliestScale?.weightKg ?: bwWindow.firstOrNull()?.kg
        val kgDelta = earliestKg?.let { latestKg - it }

        val fat = latestScale?.fatPercent ?: validBw.lastOrNull()?.fatPercent
        val lbm = latestScale?.leanBodyMassKg
        val visceral = latestScale?.visceralFat

        val bodyBullets = buildList {
            val sexStr = if (isUk) {
                if (prefs.isMale) "чоловіча" else "жіноча"
            } else {
                if (prefs.isMale) "Male" else "Female"
            }
            val baseStr = if (isUk) {
                "Стать: $sexStr • Вік: $age р., зріст: ${prefs.heightCm} см, поточна вага: ${String.format(Locale.US, "%.1f", latestKg)} кг"
            } else {
                "Sex: $sexStr • Age: $age yrs, height: ${prefs.heightCm} cm, weight: ${String.format(Locale.US, "%.1f", latestKg)} kg"
            }
            add(baseStr)
            if (kgDelta != null) {
                val sign = if (kgDelta >= 0) "+" else ""
                add(
                    if (isUk) "Динаміка ваги за ${safeDays}д: $sign${String.format(Locale.US, "%.1f", kgDelta)} кг"
                    else "${safeDays}d weight change: $sign${String.format(Locale.US, "%.1f", kgDelta)} kg"
                )
            }
            if (fat != null || lbm != null || visceral != null) {
                val parts = buildList {
                    fat?.let { add((if (isUk) "% жиру: " else "Body fat: ") + "${String.format(Locale.US, "%.1f", it)}%") }
                    lbm?.let { add((if (isUk) "Суха маса: " else "Lean body mass: ") + "${String.format(Locale.US, "%.1f", it)} " + (if (isUk) "кг" else "kg")) }
                    visceral?.let { add((if (isUk) "Вісцеральний жир: " else "Visceral fat: ") + "$it") }
                }
                add(parts.joinToString(" • "))
            }
        }

        val insights = TrainingInsightsEngine.analyze(
            completedWorkouts = completedWorkouts,
            vitals = vitals,
            scaleReadings = scaleReadings,
            bodyWeights = bodyWeights,
            activePainLogs = activePainLogs,
            periodDays = safeDays,
            now = now,
            zoneId = zoneId
        )
        val tons = String.format(Locale.US, "%.1f", insights.totalTonnageKg / 1000.0)
        val trainingBullets = buildList {
            add(
                if (isUk) "Сесій: ${insights.workoutCount} • Робочих сетів: ${insights.totalWorkSets} • Тоннаж: $tons т • Сер. тривалість: ${insights.avgDurationMin} хв"
                else "Sessions: ${insights.workoutCount} • Work sets: ${insights.totalWorkSets} • Tonnage: $tons t • Avg duration: ${insights.avgDurationMin} min"
            )
            val topMuscles = insights.muscleVolumes.filter { it.effectiveSets > 0.0 }.take(5)
            if (topMuscles.isNotEmpty()) {
                val label = topMuscles.joinToString(", ") { mv ->
                    "${EnumDisplayLabels.recoveryMuscleGroup(mv.group, isUk)}: ${String.format(Locale.US, "%.0f", mv.effectiveSets)}"
                }
                add((if (isUk) "Топ м'язових груп (сети): " else "Top muscle groups (sets): ") + label)
            }
            if (insights.progressing.isNotEmpty()) {
                val pStr = insights.progressing.take(3).joinToString(", ") { ex ->
                    val n = if (isUk) ex.nameUk else ex.nameEn
                    "$n (+${String.format(Locale.US, "%.1f", ex.deltaPercent)}%)"
                }
                add((if (isUk) "Прогрес e1RM: " else "Rising e1RM: ") + pStr)
            }
            if (insights.plateaus.isNotEmpty()) {
                val plStr = insights.plateaus.take(3).joinToString(", ") { ex ->
                    if (isUk) ex.nameUk else ex.nameEn
                }
                add((if (isUk) "Плато (>=3 сесій): " else "Plateau (>=3 sessions): ") + plStr)
            }
        }

        val vitalsWindow = vitals.filter {
            it.deletedAt == null && !it.date.isBefore(startDate) && !it.date.isAfter(today)
        }
        val avgSleepH = vitalsWindow.mapNotNull { it.sleepMinutes?.div(60.0) }.takeIf { it.isNotEmpty() }?.average()
        val avgRhr = vitalsWindow.mapNotNull { it.restingHr?.toDouble() }.takeIf { it.isNotEmpty() }?.average()?.roundToInt()
        val avgSpo2 = vitalsWindow.mapNotNull { it.spo2Avg }.takeIf { it.isNotEmpty() }?.average()
        val avgSteps = vitalsWindow.mapNotNull { it.steps?.toDouble() }.takeIf { it.isNotEmpty() }?.average()?.roundToInt()
        val vitalsBullets = buildList {
            if (vitalsWindow.isEmpty()) {
                add(if (isUk) "Немає синхронізованих вітальних за цей період." else "No synced wearable vitals in this period.")
            } else {
                avgSleepH?.let {
                    add((if (isUk) "Середній сон: " else "Avg sleep: ") + String.format(Locale.US, "%.1f", it) + (if (isUk) " год/ніч" else " h/night"))
                }
                avgRhr?.let {
                    add((if (isUk) "Середній пульс спокою (RHR): " else "Avg Resting HR: ") + "$it bpm")
                }
                avgSpo2?.let {
                    add("SpO₂: ${String.format(Locale.US, "%.1f", it)}%")
                }
                avgSteps?.let {
                    add((if (isUk) "Середні кроки: " else "Avg daily steps: ") + "$it")
                }
            }
        }

        val recentLabs = labs
            .filter { it.report.deletedAt == null && !it.report.reportDate.isBefore(startDate.minusDays(30)) }
            .sortedByDescending { it.report.reportDate }
        val latestReport = recentLabs.firstOrNull() ?: labs.filter { it.report.deletedAt == null }.maxByOrNull { it.report.reportDate }
        val labBullets = buildList {
            if (latestReport == null) {
                add(if (isUk) "Аналізи крові не додані." else "No lab reports recorded.")
            } else {
                add(
                    (if (isUk) "Останній бланк: " else "Latest report: ") +
                        "${latestReport.report.reportDate}"
                )
                val markers = latestReport.markers.filter { it.deletedAt == null }
                val flagged = markers.filter { m ->
                    LabReferenceCatalog.evaluateZoneForSex(
                        code = m.markerCode,
                        value = m.value,
                        labMin = m.labRefMin,
                        labMax = m.labRefMax,
                        optMin = m.athleteOptMin,
                        optMax = m.athleteOptMax,
                        isMale = prefs.isMale
                    ) != MarkerZone.OPTIMAL
                }
                val listToShow = (if (flagged.isNotEmpty()) flagged else markers).take(8)
                listToShow.forEach { m ->
                    val z = LabReferenceCatalog.evaluateZoneForSex(
                        code = m.markerCode,
                        value = m.value,
                        labMin = m.labRefMin,
                        labMax = m.labRefMax,
                        optMin = m.athleteOptMin,
                        optMax = m.athleteOptMax,
                        isMale = prefs.isMale
                    )
                    add("${m.markerName} (${m.markerCode}): ${m.value} ${m.unit} [${EnumDisplayLabels.markerZone(z, isUk)}]")
                }
            }
        }

        val activeAllergies = allergies.filter { it.deletedAt == null }
        val openCases = cases.filter { it.deletedAt == null && it.status != MedicalCaseStatus.RESOLVED }
        val activeRx = prescriptions.filter { it.deletedAt == null && (it.endDate == null || !it.endDate.isBefore(today)) }
        val activeSupps = stack.filter { it.item.deletedAt == null && it.item.category != SupplementCategory.MEDICATION }
        val painList = activePainLogs.filter { it.deletedAt == null }.sortedByDescending { it.painLevel1To10 }

        val medicalBullets = buildList {
            if (activeSupps.isNotEmpty()) {
                val sNames = activeSupps.joinToString(", ") { sw ->
                    val n = if (isUk) sw.item.nameUk else sw.item.nameEn
                    "$n (${sw.item.defaultDose} ${EnumDisplayLabels.supplementUnit(sw.item.unit, isUk)})"
                }
                add((if (isUk) "Стек добавок: " else "Supplement stack: ") + sNames)
            }
            if (activeRx.isNotEmpty()) {
                activeRx.forEach { rx ->
                    add((if (isUk) "Призначення: " else "Medication: ") + "${rx.medicationName} — ${rx.doseAmount} × ${rx.timesPerDay}/d")
                }
            }
            if (activeAllergies.isNotEmpty()) {
                val alStr = activeAllergies.joinToString(", ") { "${it.substanceName} (${it.reaction})" }
                add((if (isUk) "Алергії / побічні реакції: " else "Allergies / reactions: ") + alStr)
            }
            if (openCases.isNotEmpty()) {
                add((if (isUk) "Активні медкейси: " else "Active medical cases: ") + openCases.joinToString(", ") { it.title })
            }
            if (painList.isNotEmpty()) {
                val pStr = painList.take(4).joinToString(", ") { "${EnumDisplayLabels.bodyZone(it.bodyZone, isUk)} (${it.painLevel1To10}/10)" }
                add((if (isUk) "Активний біль (72 год): " else "Recent pain logs (72h): ") + pStr)
            }
            if (isEmpty()) {
                add(if (isUk) "Активних курсів ліків, алергій та болю не зафіксовано." else "No active medications, allergies, or pain logs recorded.")
            }
        }

        val sections = listOf(
            ReportSection(
                heading = if (isUk) "1. Профіль і склад тіла (Xiaomi Scale)" else "1. Profile & Body Composition (Xiaomi Scale)",
                bullets = bodyBullets
            ),
            ReportSection(
                heading = if (isUk) "2. Тренувальне навантаження (${safeDays}д)" else "2. Strength Training Load (${safeDays}d)",
                bullets = trainingBullets
            ),
            ReportSection(
                heading = if (isUk) "3. Вітальні показники годинника (${safeDays}д)" else "3. Wearable Vitals (${safeDays}d)",
                bullets = vitalsBullets
            ),
            ReportSection(
                heading = if (isUk) "4. Аналізи крові" else "4. Blood Labs",
                bullets = labBullets
            ),
            ReportSection(
                heading = if (isUk) "5. Стек, ліки, алергії та біль" else "5. Stack, Medications, Allergies & Pain",
                bullets = medicalBullets
            )
        )

        val title = if (isUk) {
            "Звіт Health Tracker (${safeDays} днів)"
        } else {
            "Health Tracker Report ($safeDays Days)"
        }
        val subtitle = "${startDate} → $today"

        val md = buildString {
            appendLine("# $title")
            appendLine("_${subtitle}_")
            appendLine()
            sections.forEach { sec ->
                appendLine("## ${sec.heading}")
                sec.bullets.forEach { b -> appendLine("- $b") }
                appendLine()
            }
        }.trim()

        return ComprehensiveReportDocument(
            title = title,
            subtitle = subtitle,
            generatedDate = today,
            periodDays = safeDays,
            sections = sections,
            markdown = md
        )
    }
}
