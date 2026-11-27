package com.gymtracker.app.domain

import com.gymtracker.app.data.db.BodyPainLogEntity
import com.gymtracker.app.data.db.DailyVitalsEntity
import com.gymtracker.app.data.db.ExerciseType
import com.gymtracker.app.data.db.LabReportWithMarkers
import com.gymtracker.app.data.db.ReportPeriodType
import com.gymtracker.app.data.db.RoutineDayWithExercises
import com.gymtracker.app.data.db.SupplementWithSchedules
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import java.time.LocalDate
import java.util.Locale
import kotlin.math.roundToInt

data class OfflineReportDraft(
    val metricsJson: String,
    val summaryMarkdown: String,
    val actionItems: List<String>
)

data class PreWorkoutBriefingDraft(
    val title: String,
    val readinessTag: String,
    val summaryMarkdown: String,
    val actionBullets: List<String>,
    val payloadJson: String
)

/**
 * Builds strictly anonymized JSON payloads for Gemini AI (zero PII: no names, emails,
 * clinic/doctor names, or free-text personal/medical notes) plus rich offline fallbacks.
 */
object AiPayloadBuilder {

    private val compactJson = Json { encodeDefaults = true }

    fun buildPeriodicMetricsJson(
        snapshot: TrainingInsightsSnapshot,
        periodType: ReportPeriodType,
        vitals: List<DailyVitalsEntity>,
        recovery: MuscleRecoverySnapshot,
        labs: List<LabReportWithMarkers>,
        stack: List<SupplementWithSchedules>,
        ageYears: Int,
        isMale: Boolean,
        heightCm: Int,
        weightKg: Double,
        fatPercent: Double?,
        lbmKg: Double?
    ): String {
        val recentVitals = vitals.filter {
            !it.date.isBefore(snapshot.startDate) && !it.date.isAfter(snapshot.endDate) && it.deletedAt == null
        }
        val avgSleepHours = recentVitals.mapNotNull { it.sleepMinutes?.div(60.0) }
            .takeIf { it.isNotEmpty() }?.average()?.let { (it * 10.0).roundToInt() / 10.0 }
        val avgRhr = recentVitals.mapNotNull { it.restingHr?.toDouble() }
            .takeIf { it.isNotEmpty() }?.average()?.roundToInt()
        val avgSpo2 = recentVitals.mapNotNull { it.spo2Avg }
            .takeIf { it.isNotEmpty() }?.average()?.let { (it * 10.0).roundToInt() / 10.0 }
        val avgSteps = recentVitals.mapNotNull { it.steps?.toDouble() }
            .takeIf { it.isNotEmpty() }?.average()?.roundToInt()

        val flaggedLabs = labs.firstOrNull()?.markers
            ?.filter { it.deletedAt == null }
            ?.mapNotNull { m ->
                val zone = LabReferenceCatalog.evaluateZone(
                    value = m.value,
                    labMin = m.labRefMin,
                    labMax = m.labRefMax,
                    optMin = m.athleteOptMin,
                    optMax = m.athleteOptMax
                )
                if (zone == MarkerZone.OPTIMAL) null else Triple(m.markerCode, m.value, m.unit to zone.name)
            }.orEmpty()

        val payload = buildJsonObject {
            put("periodType", JsonPrimitive(periodType.name))
            put("startDate", JsonPrimitive(snapshot.startDate.toString()))
            put("endDate", JsonPrimitive(snapshot.endDate.toString()))
            put("athleteProfile", buildJsonObject {
                put("ageYears", JsonPrimitive(ageYears))
                put("sex", JsonPrimitive(if (isMale) "M" else "F"))
                put("heightCm", JsonPrimitive(heightCm))
                put("weightKg", JsonPrimitive(OneRmEngine.roundToTwoDecimals(weightKg)))
                fatPercent?.let { put("fatPercent", JsonPrimitive((it * 10.0).roundToInt() / 10.0)) }
                lbmKg?.let { put("leanBodyMassKg", JsonPrimitive((it * 10.0).roundToInt() / 10.0)) }
            })
            put("trainingSummary", buildJsonObject {
                put("workouts", JsonPrimitive(snapshot.workoutCount))
                put("totalTonnageKg", JsonPrimitive(snapshot.totalTonnageKg))
                put("totalWorkSets", JsonPrimitive(snapshot.totalWorkSets))
                put("avgDurationMin", JsonPrimitive(snapshot.avgDurationMin))
                put("overallRecoveryPercent", JsonPrimitive(recovery.overallReadinessPercent))
            })
            put("muscleVolumes", buildJsonArray {
                snapshot.muscleVolumes.filter { it.effectiveSets > 0.0 || it.mev > 0 }.forEach { mv ->
                    add(buildJsonObject {
                        put("group", JsonPrimitive(mv.group.name))
                        put("effectiveSets", JsonPrimitive(mv.effectiveSets))
                        put("mev", JsonPrimitive(mv.mev))
                        put("mavLow", JsonPrimitive(mv.mavLow))
                        put("mavHigh", JsonPrimitive(mv.mavHigh))
                        put("mrv", JsonPrimitive(mv.mrv))
                        put("status", JsonPrimitive(mv.status.name))
                        put("tonnageKg", JsonPrimitive(mv.tonnageKg))
                    })
                }
            })
            put("progressingExercises", buildJsonArray {
                snapshot.progressing.forEach { ex ->
                    add(buildJsonObject {
                        put("exercise", JsonPrimitive(ex.nameEn))
                        put("latestE1rmKg", JsonPrimitive(ex.latestE1rmKg))
                        put("deltaPercent", JsonPrimitive(ex.deltaPercent))
                    })
                }
            })
            put("plateauExercises", buildJsonArray {
                snapshot.plateaus.forEach { ex ->
                    add(buildJsonObject {
                        put("exercise", JsonPrimitive(ex.nameEn))
                        put("latestE1rmKg", JsonPrimitive(ex.latestE1rmKg))
                        put("sessionsCount", JsonPrimitive(ex.sessionsCount))
                    })
                }
            })
            put("vitalsSummary", buildJsonObject {
                avgSleepHours?.let { put("avgSleepHours", JsonPrimitive(it)) }
                avgRhr?.let { put("avgRestingHrBpm", JsonPrimitive(it)) }
                avgSpo2?.let { put("avgSpo2Percent", JsonPrimitive(it)) }
                avgSteps?.let { put("avgDailySteps", JsonPrimitive(it)) }
            })
            put("activePainZones", buildJsonArray {
                snapshot.activePainZones.forEach { p ->
                    add(buildJsonObject {
                        put("bodyZone", JsonPrimitive(p.bodyZone.name))
                        put("level1To10", JsonPrimitive(p.painLevel1To10))
                    })
                }
            })
            put("supplementCategories", buildJsonArray {
                stack.map { it.item.category.name }.distinct().forEach { cat ->
                    add(JsonPrimitive(cat))
                }
            })
            put("flaggedLabMarkers", buildJsonArray {
                flaggedLabs.forEach { (code, value, unitAndZone) ->
                    add(buildJsonObject {
                        put("code", JsonPrimitive(code))
                        put("value", JsonPrimitive(value))
                        put("unit", JsonPrimitive(unitAndZone.first))
                        put("status", JsonPrimitive(unitAndZone.second))
                    })
                }
            })
        }
        return compactJson.encodeToString(payload)
    }

    fun buildPreWorkoutPayloadJson(
        day: RoutineDayWithExercises?,
        recovery: MuscleRecoverySnapshot,
        latestVitals: DailyVitalsEntity?,
        activePainLogs: List<BodyPainLogEntity>,
        exerciseBestE1rms: Map<Long, Double>
    ): String {
        val dayReadiness = day?.let { MuscleRecoveryEngine.readinessForRoutineDay(it, recovery) }
            ?: recovery.overallReadinessPercent
        val recByGroup = recovery.items.associateBy { it.group }
        val payload = buildJsonObject {
            put("routineDayName", JsonPrimitive(day?.day?.name ?: "Freestyle"))
            put("dayReadinessPercent", JsonPrimitive(dayReadiness))
            put("overallReadinessPercent", JsonPrimitive(recovery.overallReadinessPercent))
            latestVitals?.let { v ->
                put("latestVitals", buildJsonObject {
                    v.sleepMinutes?.let { put("sleepHours", JsonPrimitive((it / 6.0).roundToInt() / 10.0)) }
                    v.restingHr?.let { put("restingHrBpm", JsonPrimitive(it)) }
                    v.spo2Avg?.let { put("spo2Percent", JsonPrimitive((it * 10.0).roundToInt() / 10.0)) }
                })
            }
            put("activePainZones", buildJsonArray {
                activePainLogs.filter { it.deletedAt == null }.forEach { p ->
                    add(buildJsonObject {
                        put("bodyZone", JsonPrimitive(p.bodyZone.name))
                        put("level1To10", JsonPrimitive(p.painLevel1To10))
                    })
                }
            })
            put("plannedExercises", buildJsonArray {
                day?.exercises?.sortedBy { it.dayExercise.orderIndex }?.forEach { de ->
                    val grp = de.exercise.primaryMuscle.toRecoveryGroup()
                    val recPct = grp?.let { recByGroup[it]?.recoveryPercent } ?: 100
                    add(buildJsonObject {
                        put("exercise", JsonPrimitive(de.exercise.nameEn))
                        put("type", JsonPrimitive(de.exercise.type.name))
                        put("targetSets", JsonPrimitive(de.dayExercise.targetSets))
                        put("primaryMuscleRecoveryPct", JsonPrimitive(recPct))
                        exerciseBestE1rms[de.exercise.id]?.let { e1 ->
                            put("bestE1rmKg", JsonPrimitive(OneRmEngine.roundToTwoDecimals(e1)))
                        }
                    })
                }
            })
        }
        return compactJson.encodeToString(payload)
    }

    fun buildOfflineFallbackReport(
        snapshot: TrainingInsightsSnapshot,
        periodType: ReportPeriodType,
        metricsJson: String,
        recovery: MuscleRecoverySnapshot,
        vitals: List<DailyVitalsEntity>,
        isUk: Boolean
    ): OfflineReportDraft {
        val periodLabel = when {
            isUk && periodType == ReportPeriodType.WEEKLY -> "Тижневий звіт"
            isUk -> "Місячний звіт"
            periodType == ReportPeriodType.WEEKLY -> "Weekly Report"
            else -> "Monthly Report"
        }
        val recentVitals = vitals.filter {
            !it.date.isBefore(snapshot.startDate) && !it.date.isAfter(snapshot.endDate) && it.deletedAt == null
        }
        val avgSleepH = recentVitals.mapNotNull { it.sleepMinutes?.div(60.0) }
            .takeIf { it.isNotEmpty() }?.average()
        val avgRhr = recentVitals.mapNotNull { it.restingHr?.toDouble() }
            .takeIf { it.isNotEmpty() }?.average()?.roundToInt()

        val tons = String.format(Locale.US, "%.1f", snapshot.totalTonnageKg / 1000.0)
        val sb = StringBuilder()
        sb.appendLine("### $periodLabel (${snapshot.startDate} → ${snapshot.endDate})")
        if (isUk) {
            sb.appendLine("- **Тренувань:** ${snapshot.workoutCount} • **Робочих сетів:** ${snapshot.totalWorkSets} • **Тоннаж:** $tons т • **Сер. тривалість:** ${snapshot.avgDurationMin} хв")
            sb.appendLine("- **Готовність м'язів:** ${recovery.overallReadinessPercent}%" +
                (avgSleepH?.let { " • **Сон:** ${String.format(Locale.US, "%.1f", it)} год" } ?: "") +
                (avgRhr?.let { " • **Пульс спокою:** $it bpm" } ?: ""))
        } else {
            sb.appendLine("- **Workouts:** ${snapshot.workoutCount} • **Work sets:** ${snapshot.totalWorkSets} • **Volume:** $tons t • **Avg duration:** ${snapshot.avgDurationMin} min")
            sb.appendLine("- **Muscle readiness:** ${recovery.overallReadinessPercent}%" +
                (avgSleepH?.let { " • **Sleep:** ${String.format(Locale.US, "%.1f", it)}h" } ?: "") +
                (avgRhr?.let { " • **Resting HR:** $it bpm" } ?: ""))
        }

        val actions = mutableListOf<String>()
        val underMev = snapshot.muscleVolumes.filter { it.status == VolumeZoneStatus.BELOW_MEV && it.mev > 0 }
        val overMrv = snapshot.muscleVolumes.filter { it.status == VolumeZoneStatus.ABOVE_MRV }

        if (snapshot.progressing.isNotEmpty()) {
            val top = snapshot.progressing.first()
            val name = if (isUk) top.nameUk else top.nameEn
            sb.appendLine(
                if (isUk) "- **Топ прогрес:** $name (+${String.format(Locale.US, "%.1f", top.deltaPercent)}% e1RM → ${PrEngine.formatKg(top.latestE1rmKg)} кг)"
                else "- **Top progression:** $name (+${String.format(Locale.US, "%.1f", top.deltaPercent)}% e1RM → ${PrEngine.formatKg(top.latestE1rmKg)} kg)"
            )
        }
        if (snapshot.plateaus.isNotEmpty()) {
            val topP = snapshot.plateaus.first()
            val name = if (isUk) topP.nameUk else topP.nameEn
            actions += if (isUk) {
                "Плато у «$name» (${topP.sessionsCount} сесій): спробуй мікрокрок +1.25–2.5 кг, паузні повторення або скинь 10% на 1 тиждень."
            } else {
                "Plateau on $name (${topP.sessionsCount} sessions): try a +1.25–2.5 kg micro-load, tempo pause reps, or a 10% reset."
            }
        }
        if (overMrv.isNotEmpty()) {
            actions += if (isUk) {
                "Перевищено MRV: ${overMrv.joinToString(", ") { it.group.name }} — скороти на 2–3 робочих сети наступного тижня."
            } else {
                "Above MRV: ${overMrv.joinToString(", ") { it.group.name }} — trim 2–3 working sets next week."
            }
        }
        if (underMev.isNotEmpty() && snapshot.workoutCount > 0) {
            val focus = underMev.take(2).joinToString(", ") { it.group.name }
            actions += if (isUk) {
                "Нижче MEV ($focus): додай по 2–4 прямі підходи, якщо відновлення ≥80%."
            } else {
                "Below MEV ($focus): add 2–4 direct sets if recovery is >=80%."
            }
        }
        if (snapshot.activePainZones.isNotEmpty()) {
            val highPain = snapshot.activePainZones.filter { it.painLevel1To10 >= 4 }
            if (highPain.isNotEmpty()) {
                actions += if (isUk) {
                    "Активний дискомфорт (${highPain.joinToString(", ") { "${it.bodyZone.name} ${it.painLevel1To10}/10" }}): заміни осьові вправи на ізоляцію без болю."
                } else {
                    "Active soreness (${highPain.joinToString(", ") { "${it.bodyZone.name} ${it.painLevel1To10}/10" }}): swap painful compounds for pain-free isolation."
                }
            }
        }
        if (actions.isEmpty()) {
            actions += if (isUk) {
                "Тримай поточний обсяг у межах MAV та додавай +1 повторення у базових вправах за сном ≥7 год."
            } else {
                "Maintain volume within MAV and push +1 rep on key compounds whenever sleep >=7h."
            }
        }

        return OfflineReportDraft(
            metricsJson = metricsJson,
            summaryMarkdown = sb.toString().trim(),
            actionItems = actions
        )
    }

    fun buildOfflinePreWorkoutBriefing(
        day: RoutineDayWithExercises?,
        recovery: MuscleRecoverySnapshot,
        latestVitals: DailyVitalsEntity?,
        activePainLogs: List<BodyPainLogEntity>,
        exerciseBestE1rms: Map<Long, Double>,
        payloadJson: String,
        isUk: Boolean
    ): PreWorkoutBriefingDraft {
        val dayName = day?.day?.name ?: if (isUk) "Вільне тренування" else "Freestyle Workout"
        val readiness = day?.let { MuscleRecoveryEngine.readinessForRoutineDay(it, recovery) }
            ?: recovery.overallReadinessPercent
        val sleepMin = latestVitals?.sleepMinutes
        val significantPain = activePainLogs.filter { it.deletedAt == null && it.painLevel1To10 >= 4 }
        val isDeloadRecommended = readiness < 60 || (sleepMin != null && sleepMin < 330)

        val readinessTag = when {
            isDeloadRecommended -> if (isUk) "Легший режим / Deload ($readiness%)" else "Light / Deload ($readiness%)"
            readiness >= 85 -> if (isUk) "Пікова готовність ($readiness%)" else "Peak Readiness ($readiness%)"
            else -> if (isUk) "Робочий режим ($readiness%)" else "Ready to Push ($readiness%)"
        }

        val bullets = mutableListOf<String>()
        if (sleepMin != null) {
            val hStr = String.format(Locale.US, "%.1f", sleepMin / 60.0)
            bullets += if (isUk) {
                if (sleepMin < 390) "Сон ${hStr} год — знизь RIR до 2–3 і не йди у відмову в перших базових."
                else "Сон ${hStr} год — можна працювати на +1 повторення або +2.5 кг у робочих сетах."
            } else {
                if (sleepMin < 390) "Sleep ${hStr}h — keep 2–3 RIR on heavy compounds instead of training to failure."
                else "Sleep ${hStr}h — green light to push +1 rep or +2.5 kg on top sets."
            }
        }

        val painMuscles = significantPain.flatMap { it.bodyZone.affectedMuscles() }.toSet()
        day?.exercises?.sortedBy { it.dayExercise.orderIndex }?.forEach { de ->
            val name = if (isUk) de.exercise.nameUk else de.exercise.nameEn
            val exMuscles = setOf(de.exercise.primaryMuscle) + de.exercise.secondaryMuscles
            val hitsPain = exMuscles.any { it in painMuscles }
            val bestE1 = exerciseBestE1rms[de.exercise.id]
            if (hitsPain) {
                bullets += if (isUk) {
                    "$name: зачеплена зона болю — зроби 2 розминочні сети й зменш робочу вагу на 15–20% або заміни вправу."
                } else {
                    "$name: overlaps painful zone — warm up slowly and reduce working load by 15–20% or swap."
                }
            } else if (de.exercise.type == ExerciseType.WEIGHTED && bestE1 != null && bullets.size < 5) {
                val pctFactor = if (isDeloadRecommended) 0.70 else 0.78
                val target8 = (kotlin.math.round((bestE1 * pctFactor) / 2.5) * 2.5).coerceAtLeast(2.5)
                bullets += if (isUk) {
                    "$name: орієнтир ~${PrEngine.formatKg(target8)} кг × 6–10 повт."
                } else {
                    "$name: target ~${PrEngine.formatKg(target8)} kg × 6–10 reps."
                }
            }
        }

        if (bullets.isEmpty()) {
            bullets += if (isUk) {
                "Почни з 2 підвідних сетів і орієнтуйся на темп RIR 1–2 у робочих підходах."
            } else {
                "Start with 2 ramp-up sets and aim for RIR 1–2 across working sets."
            }
        }

        val summary = if (isUk) {
            "Готовність дня **$dayName**: **$readiness%**. " +
                if (isDeloadRecommended) "Рекомендовано знизити інтенсивність на 10–15% або прибрати 1 сет на вправу."
                else "Умови оптимальні для планової прогресії навантажень."
        } else {
            "**$dayName** readiness: **$readiness%**. " +
                if (isDeloadRecommended) "Trim working weight by 10–15% or drop 1 set per exercise today."
                else "Conditions look solid for progressive overload."
        }

        return PreWorkoutBriefingDraft(
            title = dayName,
            readinessTag = readinessTag,
            summaryMarkdown = summary,
            actionBullets = bullets,
            payloadJson = payloadJson
        )
    }

    fun parseGeminiReportResponse(
        rawMarkdown: String,
        metricsJson: String
    ): OfflineReportDraft {
        val lines = rawMarkdown.lines()
        val actionHeaderIdx = lines.indexOfFirst {
            it.trim().startsWith("ACTION_ITEMS:", ignoreCase = true) ||
                it.trim().contains("ACTION ITEMS", ignoreCase = true)
        }
        return if (actionHeaderIdx >= 0) {
            val summary = lines.take(actionHeaderIdx).joinToString("\n").trim()
            val items = lines.drop(actionHeaderIdx + 1)
                .map { it.trim().removePrefix("-").removePrefix("*").removePrefix("•").trim() }
                .filter { it.isNotBlank() }
                .take(8)
            OfflineReportDraft(
                metricsJson = metricsJson,
                summaryMarkdown = summary.ifBlank { rawMarkdown.trim() },
                actionItems = items
            )
        } else {
            val extractedBullets = lines
                .map { it.trim() }
                .filter { it.startsWith("- ") || it.startsWith("* ") || it.startsWith("• ") }
                .map { it.drop(2).trim() }
                .filter { it.isNotBlank() }
                .takeLast(4)
            OfflineReportDraft(
                metricsJson = metricsJson,
                summaryMarkdown = rawMarkdown.trim(),
                actionItems = extractedBullets
            )
        }
    }
}
