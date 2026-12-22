package com.gymtracker.app.domain

import com.gymtracker.app.data.db.BodyPainLogEntity
import com.gymtracker.app.data.db.DailyVitalsEntity
import com.gymtracker.app.data.db.ExerciseType
import com.gymtracker.app.data.db.LabReportWithMarkers
import com.gymtracker.app.data.db.ReportPeriodType
import com.gymtracker.app.data.db.RoutineDayWithExercises
import com.gymtracker.app.data.db.SupplementCategory
import com.gymtracker.app.data.db.SupplementWithSchedules
import com.gymtracker.app.domain.holistic.HolisticHealthSnapshot
import com.gymtracker.app.domain.holistic.HolisticLabStatus
import com.gymtracker.app.domain.holistic.StackOptimizationItem
import com.gymtracker.app.domain.holistic.SupplementLabGapEngine
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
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
 * clinic/doctor names, attachment paths, or free-text personal/medical notes; zero HRV)
 * sourced from [HolisticHealthSnapshot] and [SupplementLabGapEngine].
 */
object AiPayloadBuilder {

    const val MAX_EXERCISE_GOALS = 10
    const val MAX_PAIN_ZONES = 8
    const val MAX_STACK_ITEMS = 15
    const val MAX_FLAGGED_LABS = 15
    const val MAX_STACK_OPTIMIZATIONS = 10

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
        lbmKg: Double?,
        holisticSnapshot: HolisticHealthSnapshot? = snapshot.holisticSnapshot,
        stackOptimizations: List<StackOptimizationItem> = snapshot.stackOptimizations
    ): String {
        val recentVitals = vitals.filter {
            !it.date.isBefore(snapshot.startDate) && !it.date.isAfter(snapshot.endDate) && it.deletedAt == null
        }
        val holisticVitals = holisticSnapshot?.sleepVitals
        val avgSleepHours = recentVitals.mapNotNull { it.sleepMinutes?.div(60.0) }
            .takeIf { it.isNotEmpty() }?.average()?.let { (it * 10.0).roundToInt() / 10.0 }
            ?: holisticVitals?.avgSleepMinutes?.let { (it / 6.0).roundToInt() / 10.0 }
        val avgRhr = recentVitals.mapNotNull { it.restingHr?.toDouble() }
            .takeIf { it.isNotEmpty() }?.average()?.roundToInt()
            ?: holisticVitals?.avgRhr
        val avgSpo2 = recentVitals.mapNotNull { it.spo2Avg }
            .takeIf { it.isNotEmpty() }?.average()?.let { (it * 10.0).roundToInt() / 10.0 }
            ?: holisticVitals?.avgSpo2
        val minNightSpo2 = recentVitals.mapNotNull { it.spo2MinNight }.minOrNull()
            ?.let { (it * 10.0).roundToInt() / 10.0 }
            ?: holisticVitals?.spo2MinNight
        val avgRespRate = recentVitals.mapNotNull { it.respiratoryRateAvg }
            .takeIf { it.isNotEmpty() }?.average()?.let { (it * 10.0).roundToInt() / 10.0 }
            ?: holisticVitals?.avgRespRate
        val avgSteps = recentVitals.mapNotNull { it.steps?.toDouble() }
            .takeIf { it.isNotEmpty() }?.average()?.roundToInt()
            ?: holisticVitals?.avgDailySteps

        val archRows = recentVitals.filter {
            it.sleepDeepMinutes != null && it.sleepLightMinutes != null && it.sleepRemMinutes != null
        }
        val avgDeepPct = archRows.mapNotNull { r ->
            val act = (r.sleepDeepMinutes ?: 0) + (r.sleepLightMinutes ?: 0) + (r.sleepRemMinutes ?: 0)
            if (act > 0) (r.sleepDeepMinutes ?: 0) * 100.0 / act else null
        }.takeIf { it.isNotEmpty() }?.average()?.let { (it * 10.0).roundToInt() / 10.0 }
            ?: holisticVitals?.avgDeepPct
        val avgRemPct = archRows.mapNotNull { r ->
            val act = (r.sleepDeepMinutes ?: 0) + (r.sleepLightMinutes ?: 0) + (r.sleepRemMinutes ?: 0)
            if (act > 0) (r.sleepRemMinutes ?: 0) * 100.0 / act else null
        }.takeIf { it.isNotEmpty() }?.average()?.let { (it * 10.0).roundToInt() / 10.0 }
            ?: holisticVitals?.avgRemPct
        val avgEfficiencyPct = recentVitals.mapNotNull { it.sleepEfficiencyPct }
            .takeIf { it.isNotEmpty() }?.average()?.let { (it * 10.0).roundToInt() / 10.0 }
            ?: holisticVitals?.avgSleepEfficiencyPct
        val avgOdi3 = recentVitals.mapNotNull { it.spo2Odi3 }
            .takeIf { it.isNotEmpty() }?.average()?.let { (it * 10.0).roundToInt() / 10.0 }
            ?: holisticVitals?.avgOdi3
        val latestStagesSource = recentVitals.lastOrNull { it.sleepStagesSource != null }?.sleepStagesSource
            ?: holisticVitals?.latestSleepStagesSource
        val avgFragmentCount = recentVitals.mapNotNull { it.sleepFragmentCount?.toDouble() }
            .takeIf { it.isNotEmpty() }?.average()?.let { (it * 10.0).roundToInt() / 10.0 }
            ?: holisticVitals?.avgSleepFragmentCount
        val sleepDebt3dMinutes = holisticVitals?.sleepDebt3dMinutes
            ?: recentVitals.lastOrNull { it.sleepDebt3dMinutes != null }?.sleepDebt3dMinutes
        val avgHrNadirPct = holisticVitals?.avgSleepHrNadirPct
            ?: recentVitals.mapNotNull { it.sleepHrNadirPct }.takeIf { it.isNotEmpty() }?.average()?.let { (it * 1000.0).roundToInt() / 1000.0 }
        val avgHrMinNight = holisticVitals?.avgSleepHrMinNight
            ?: recentVitals.mapNotNull { it.sleepHrMinNight }.takeIf { it.isNotEmpty() }?.average()?.let { (it * 10.0).roundToInt() / 10.0 }

        val effectiveGapItems = stackOptimizations.ifEmpty {
            holisticSnapshot?.let { SupplementLabGapEngine.evaluate(it) }.orEmpty()
        }

        val holisticFlaggedLabs = holisticSnapshot?.labsMedical?.markers
            ?.filter { it.status != HolisticLabStatus.OPTIMAL }
            .orEmpty()
        val legacyFlaggedLabs = if (holisticFlaggedLabs.isEmpty()) {
            labs.firstOrNull()?.markers
                ?.filter { it.deletedAt == null }
                ?.mapNotNull { m ->
                    val zone = LabReferenceCatalog.evaluateZoneForSex(
                        code = m.markerCode,
                        value = m.value,
                        labMin = m.labRefMin,
                        labMax = m.labRefMax,
                        optMin = m.athleteOptMin,
                        optMax = m.athleteOptMax,
                        isMale = isMale
                    )
                    if (zone == MarkerZone.OPTIMAL) null else Triple(m.markerCode, m.value, m.unit to zone.name)
                }.orEmpty()
        } else emptyList()

        val resolvedLbm = lbmKg ?: holisticSnapshot?.bodyComp?.latestLbmKg
        val resolvedFat = fatPercent ?: holisticSnapshot?.bodyComp?.latestFatPercent

        val payload = buildJsonObject {
            put("periodType", JsonPrimitive(periodType.name))
            put("startDate", JsonPrimitive(snapshot.startDate.toString()))
            put("endDate", JsonPrimitive(snapshot.endDate.toString()))
            put("athleteProfile", buildJsonObject {
                put("ageYears", JsonPrimitive(ageYears))
                put("sex", JsonPrimitive(if (isMale) "M" else "F"))
                put("heightCm", JsonPrimitive(heightCm))
                put("weightKg", JsonPrimitive(OneRmEngine.roundToTwoDecimals(weightKg)))
                resolvedFat?.let { put("fatPercent", JsonPrimitive((it * 10.0).roundToInt() / 10.0)) }
                resolvedLbm?.let { put("leanBodyMassKg", JsonPrimitive((it * 10.0).roundToInt() / 10.0)) }
                holisticSnapshot?.bodyComp?.weightDelta30dKg?.let { put("weightDelta30dKg", JsonPrimitive(it)) }
                holisticSnapshot?.bodyComp?.lbmDelta30dKg?.let { put("lbmDelta30dKg", JsonPrimitive(it)) }
                holisticSnapshot?.bodyComp?.avgRelativeStrengthPerKg?.let { put("avgRelativeStrengthPerKg", JsonPrimitive(it)) }
                holisticSnapshot?.bodyComp?.avgRelativeStrengthPerLbm?.let { put("avgRelativeStrengthPerLbm", JsonPrimitive(it)) }
            })
            put("trainingSummary", buildJsonObject {
                put("workouts", JsonPrimitive(snapshot.workoutCount))
                put("totalTonnageKg", JsonPrimitive(snapshot.totalTonnageKg))
                put("totalWorkSets", JsonPrimitive(snapshot.totalWorkSets))
                put("avgDurationMin", JsonPrimitive(snapshot.avgDurationMin))
                put("overallRecoveryPercent", JsonPrimitive(recovery.overallReadinessPercent))
                holisticSnapshot?.training?.mesocycle?.let { meso ->
                    if (meso.enabled) {
                        put("mesocyclePhase", JsonPrimitive(meso.phase.name))
                        put("mesocycleWeek", JsonPrimitive(meso.weekNumber))
                        put("mesocycleTotalWeeks", JsonPrimitive(meso.totalWeeks))
                    }
                }
                holisticSnapshot?.training?.recentPrs?.size?.let { put("recentPrCount", JsonPrimitive(it)) }
            })
            put("muscleVolumes", buildJsonArray {
                val plainByGroup = holisticSnapshot?.training?.muscleVolumes?.associateBy { it.group }.orEmpty()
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
            if (holisticSnapshot != null && holisticSnapshot.training.exerciseGoals.isNotEmpty()) {
                put("exerciseGoals", buildJsonArray {
                    holisticSnapshot.training.exerciseGoals.take(MAX_EXERCISE_GOALS).forEach { g ->
                        add(buildJsonObject {
                            put("exercise", JsonPrimitive(g.nameEn))
                            g.currentBestE1rmKg?.let { put("currentE1rmKg", JsonPrimitive(it)) }
                            put("targetWeightKg", JsonPrimitive(g.targetWeightKg))
                            g.progressPercent?.let { put("progressPercent", JsonPrimitive(it)) }
                            put("isPriorityLift", JsonPrimitive(g.isPriorityLift))
                        })
                    }
                })
            }
            put("vitalsSummary", buildJsonObject {
                avgSleepHours?.let { put("avgSleepHours", JsonPrimitive(it)) }
                sleepDebt3dMinutes?.let { put("sleepDebt3dMinutes", JsonPrimitive(it)) }
                avgHrNadirPct?.let { put("sleepHrNadirPct", JsonPrimitive(it)) }
                avgHrMinNight?.let { put("sleepHrMinNight", JsonPrimitive(it)) }
                avgRhr?.let { put("avgRestingHrBpm", JsonPrimitive(it)) }
                holisticVitals?.baselineRhr14d?.let { put("rhrBaseline14d", JsonPrimitive(it)) }
                holisticVitals?.rhrDeltaVsBaseline?.let { put("rhrDeltaVsBaseline", JsonPrimitive(it)) }
                avgSpo2?.let { put("avgSpo2Percent", JsonPrimitive(it)) }
                minNightSpo2?.let { put("spo2MinNight", JsonPrimitive(it)) }
                avgRespRate?.let { put("avgRespRate", JsonPrimitive(it)) }
                holisticVitals?.baselineRespRate14d?.let { put("respRateBaseline14d", JsonPrimitive(it)) }
                holisticVitals?.respRateDeltaVsBaseline?.let { put("respRateDeltaVsBaseline", JsonPrimitive(it)) }
                avgDeepPct?.let { put("deepPct", JsonPrimitive(it)) }
                avgRemPct?.let { put("remPct", JsonPrimitive(it)) }
                avgEfficiencyPct?.let { put("efficiencyPct", JsonPrimitive(it)) }
                avgOdi3?.let { put("odi3", JsonPrimitive(it)) }
                latestStagesSource?.let { put("sleepStagesSource", JsonPrimitive(it)) }
                avgFragmentCount?.let { put("fragmentCount", JsonPrimitive(it)) }
                avgSteps?.let { put("avgDailySteps", JsonPrimitive(it)) }
                holisticVitals?.gymDecision?.let { put("gymReadinessDecision", JsonPrimitive(it.name)) }
            })
            put("activePainZones", buildJsonArray {
                snapshot.activePainZones
                    .sortedByDescending { it.painLevel1To10 }
                    .take(MAX_PAIN_ZONES)
                    .forEach { p ->
                        add(buildJsonObject {
                            put("bodyZone", JsonPrimitive(p.bodyZone.name))
                            put("level1To10", JsonPrimitive(p.painLevel1To10))
                        })
                    }
            })
            if (holisticSnapshot == null) {
                put("supplementCategories", buildJsonArray {
                    stack.filter { it.item.category != SupplementCategory.PROTEIN }
                        .map { it.item.category.name }.distinct().take(MAX_STACK_ITEMS).forEach { cat ->
                            add(JsonPrimitive(cat))
                        }
                })
            }
            if (holisticSnapshot != null) {
                put("stackAdherence", buildJsonArray {
                    holisticSnapshot.stack.items
                        .filter { it.tag != IngredientTag.PROTEIN && it.category != SupplementCategory.PROTEIN }
                        .take(MAX_STACK_ITEMS)
                        .forEach { item ->
                            add(buildJsonObject {
                                put("category", JsonPrimitive(item.category.name))
                                put("tag", JsonPrimitive(item.tag.name))
                                put("adherencePercent", JsonPrimitive(item.adherencePercent))
                                put("takenDays", JsonPrimitive(item.takenDays))
                                put("scheduledDays", JsonPrimitive(item.scheduledDays))
                                put("avgDailyDoseNormalized", JsonPrimitive(item.avgDailyDoseNormalized))
                                put("unit", JsonPrimitive(item.normalizedUnit.name))
                                put("missedDayStreak", JsonPrimitive(item.missedDayStreak))
                                put("isLowStock", JsonPrimitive(item.isLowStock))
                            })
                        }
                })
                put("caffeineSummary", buildJsonObject {
                    put("lateCaffeineNightsCount", JsonPrimitive(holisticSnapshot.stack.lateCaffeineNightsCount))
                    holisticSnapshot.stack.avgLateCaffeineNadirPct?.let { put("avgLateCaffeineNadirPct", JsonPrimitive(it)) }
                    holisticSnapshot.stack.avgCleanCaffeineNadirPct?.let { put("avgCleanCaffeineNadirPct", JsonPrimitive(it)) }
                    holisticSnapshot.stack.avgLateCaffeineEfficiencyPct?.let { put("avgLateCaffeineEfficiencyPct", JsonPrimitive(it)) }
                    holisticSnapshot.stack.avgCleanCaffeineEfficiencyPct?.let { put("avgCleanCaffeineEfficiencyPct", JsonPrimitive(it)) }
                })
                val nut = holisticSnapshot.nutrition
                if (nut.loggedDaysCount > 0 || nut.adaptiveEnergy != null) {
                    put("nutritionSummary", buildJsonObject {
                        put("loggedDaysCount", JsonPrimitive(nut.loggedDaysCount))
                        put("validCalorieDaysCount", JsonPrimitive(nut.validCalorieDaysCount))
                        nut.avgDailyKcal?.let { put("avgDailyKcal", JsonPrimitive(it)) }
                        put("targetKcal", JsonPrimitive(nut.targetKcal))
                        nut.calorieAdherencePercent?.let { put("calorieAdherencePercent", JsonPrimitive(it)) }
                        nut.calorieDeltaVsTargetKcal?.let { put("calorieDeltaVsTargetKcal", JsonPrimitive(it)) }
                        nut.avgDailyFoodProteinG?.let { put("avgDailyFoodProteinG", JsonPrimitive(it)) }
                        nut.avgDailyStackProteinG?.let { put("avgDailyStackProteinG", JsonPrimitive(it)) }
                        nut.avgDailyTotalProteinG?.let { put("avgDailyTotalProteinG", JsonPrimitive(it)) }
                        put("targetProteinG", JsonPrimitive(nut.targetProteinG))
                        nut.proteinAdherencePercent?.let { put("proteinAdherencePercent", JsonPrimitive(it)) }
                        nut.proteinGPerKgBodyWeight?.let { put("proteinGPerKgBodyWeight", JsonPrimitive(it)) }
                        nut.proteinGPerKgLbm?.let { put("proteinGPerKgLbm", JsonPrimitive(it)) }
                        nut.avgDailyFatG?.let { put("avgDailyFatG", JsonPrimitive(it)) }
                        nut.avgDailyCarbsG?.let { put("avgDailyCarbsG", JsonPrimitive(it)) }
                        nut.avgDailyFiberG?.let { put("avgDailyFiberG", JsonPrimitive(it)) }
                        put("lateMealNightsCount", JsonPrimitive(nut.lateMealNightsCount))
                        nut.avgLastMealTimeLocal?.let { put("avgLastMealTimeLocal", JsonPrimitive(it)) }
                        nut.avgLateMealNadirPct?.let { put("avgLateMealNadirPct", JsonPrimitive(it)) }
                        nut.avgEarlyMealNadirPct?.let { put("avgEarlyMealNadirPct", JsonPrimitive(it)) }
                        nut.avgLateMealHrMinNight?.let { put("avgLateMealHrMinNight", JsonPrimitive(it)) }
                        nut.avgEarlyMealHrMinNight?.let { put("avgEarlyMealHrMinNight", JsonPrimitive(it)) }
                        nut.adaptiveEnergy?.let { ae ->
                            put("adaptiveEnergy", buildJsonObject {
                                put("status", JsonPrimitive(ae.status.name))
                                put("confidence", JsonPrimitive(ae.confidence.name))
                                put("validCalorieDays", JsonPrimitive(ae.validCalorieDays))
                                ae.avgDailyKcal?.let { put("avgDailyKcal14d", JsonPrimitive(it)) }
                                ae.estimatedTdeeKcal?.let { put("estimatedTdeeKcal", JsonPrimitive(it)) }
                                ae.actualWeeklyWeightDeltaKg?.let { put("actualWeeklyWeightDeltaKg", JsonPrimitive(it)) }
                                put("targetWeeklyWeightDeltaKg", JsonPrimitive(ae.targetWeeklyWeightDeltaKg))
                                put("recommendedKcal", JsonPrimitive(ae.recommendedKcal))
                                put("calorieDeltaKcal", JsonPrimitive(ae.calorieDeltaKcal))
                                put("lbmRiskFlag", JsonPrimitive(ae.lbmRiskFlag))
                                put("plateauFlag", JsonPrimitive(ae.plateauFlag))
                            })
                        }
                    })
                }
            }
            put("flaggedLabMarkers", buildJsonArray {
                if (holisticFlaggedLabs.isNotEmpty()) {
                    holisticFlaggedLabs.take(MAX_FLAGGED_LABS).forEach { m ->
                        add(buildJsonObject {
                            put("code", JsonPrimitive(m.code))
                            put("value", JsonPrimitive(m.value))
                            put("unit", JsonPrimitive(m.canonicalUnit))
                            put("status", JsonPrimitive(m.status.name))
                            put("exactZone", JsonPrimitive(m.exactZone.name))
                            put("isStale6m", JsonPrimitive(m.isStale6m))
                        })
                    }
                } else {
                    legacyFlaggedLabs.take(MAX_FLAGGED_LABS).forEach { (code, value, unitAndZone) ->
                        add(buildJsonObject {
                            put("code", JsonPrimitive(code))
                            put("value", JsonPrimitive(value))
                            put("unit", JsonPrimitive(unitAndZone.first))
                            put("status", JsonPrimitive(unitAndZone.second))
                        })
                    }
                }
            })
            if (effectiveGapItems.isNotEmpty()) {
                put("stackOptimizations", buildJsonArray {
                    effectiveGapItems.take(MAX_STACK_OPTIMIZATIONS).forEach { item ->
                        add(buildJsonObject {
                            put("id", JsonPrimitive(item.id))
                            put("type", JsonPrimitive(item.type.name))
                            item.targetTag?.let { put("targetTag", JsonPrimitive(it.name)) }
                            put("safetyBadge", JsonPrimitive(item.safetyBadge.name))
                            put("actionType", JsonPrimitive(item.actionType.name))
                            item.suggestedDose?.let { put("suggestedDose", JsonPrimitive(it)) }
                            item.suggestedUnit?.let { put("suggestedUnit", JsonPrimitive(it.name)) }
                        })
                    }
                })
            }
        }
        return compactJson.encodeToString(payload)
    }

    fun buildPreWorkoutPayloadJson(
        day: RoutineDayWithExercises?,
        recovery: MuscleRecoverySnapshot,
        latestVitals: DailyVitalsEntity?,
        activePainLogs: List<BodyPainLogEntity>,
        exerciseBestE1rms: Map<Long, Double>,
        holisticSnapshot: HolisticHealthSnapshot? = null,
        fueling: PreWorkoutFuelingContext? = null
    ): String {
        val dayReadiness = day?.let { MuscleRecoveryEngine.readinessForRoutineDay(it, recovery) }
            ?: recovery.overallReadinessPercent
        val recByGroup = recovery.items.associateBy { it.group }
        val sv = holisticSnapshot?.sleepVitals
        val payload = buildJsonObject {
            put("routineDayName", JsonPrimitive(day?.day?.name ?: "Freestyle"))
            put("dayReadinessPercent", JsonPrimitive(dayReadiness))
            put("overallReadinessPercent", JsonPrimitive(recovery.overallReadinessPercent))
            sv?.gymDecision?.let { put("gymReadinessDecision", JsonPrimitive(it.name)) }
            latestVitals?.let { v ->
                val actualSleep = (v.sleepDeepMinutes ?: 0) + (v.sleepLightMinutes ?: 0) + (v.sleepRemMinutes ?: 0)
                val deepPct = if (actualSleep > 0 && v.sleepDeepMinutes != null) {
                    (v.sleepDeepMinutes * 1000.0 / actualSleep).roundToInt() / 10.0
                } else null
                val remPct = if (actualSleep > 0 && v.sleepRemMinutes != null) {
                    (v.sleepRemMinutes * 1000.0 / actualSleep).roundToInt() / 10.0
                } else null
                put("latestVitals", buildJsonObject {
                    v.sleepMinutes?.let { put("sleepHours", JsonPrimitive((it / 6.0).roundToInt() / 10.0)) }
                    (v.sleepDebt3dMinutes ?: sv?.sleepDebt3dMinutes)?.let { put("sleepDebt3dMinutes", JsonPrimitive(it)) }
                    (v.sleepHrNadirPct ?: sv?.latestSleepHrNadirPct)?.let { put("sleepHrNadirPct", JsonPrimitive((it * 1000.0).roundToInt() / 1000.0)) }
                    (v.sleepHrMinNight ?: sv?.latestSleepHrMinNight)?.let { put("sleepHrMinNight", JsonPrimitive((it * 10.0).roundToInt() / 10.0)) }
                    v.restingHr?.let { put("restingHrBpm", JsonPrimitive(it)) }
                    sv?.rhrDeltaVsBaseline?.let { put("rhrDeltaVsBaseline", JsonPrimitive(it)) }
                    v.spo2Avg?.let { put("spo2Percent", JsonPrimitive((it * 10.0).roundToInt() / 10.0)) }
                    v.spo2MinNight?.let { put("spo2MinNight", JsonPrimitive((it * 10.0).roundToInt() / 10.0)) }
                    v.respiratoryRateAvg?.let { put("avgRespRate", JsonPrimitive((it * 10.0).roundToInt() / 10.0)) }
                    sv?.respRateDeltaVsBaseline?.let { put("respRateDeltaVsBaseline", JsonPrimitive(it)) }
                    deepPct?.let { put("deepPct", JsonPrimitive(it)) }
                    remPct?.let { put("remPct", JsonPrimitive(it)) }
                    v.sleepEfficiencyPct?.let { put("efficiencyPct", JsonPrimitive((it * 10.0).roundToInt() / 10.0)) }
                    v.spo2Odi3?.let { put("odi3", JsonPrimitive((it * 10.0).roundToInt() / 10.0)) }
                    v.sleepStagesSource?.let { put("sleepStagesSource", JsonPrimitive(it)) }
                    v.sleepFragmentCount?.let { put("fragmentCount", JsonPrimitive(it)) }
                })
            }
            if (holisticSnapshot != null) {
                holisticSnapshot.bodyComp.latestLbmKg?.let { put("leanBodyMassKg", JsonPrimitive(it)) }
                put("lateCaffeineNightsCount", JsonPrimitive(holisticSnapshot.stack.lateCaffeineNightsCount))
                holisticSnapshot.stack.overallAdherencePercent?.let { put("stackAdherencePercent", JsonPrimitive(it)) }
                val flaggedCodes = holisticSnapshot.labsMedical.markers
                    .filter { it.status != HolisticLabStatus.OPTIMAL }
                    .map { "${it.code}:${it.status.name}" }
                if (flaggedCodes.isNotEmpty()) {
                    put("flaggedLabCodes", buildJsonArray {
                        flaggedCodes.forEach { add(JsonPrimitive(it)) }
                    })
                }
            }
            if (fueling != null) {
                val assessment = PreWorkoutFuelingEngine.assess(fueling, isHeavySession = true)
                put("preWorkoutFueling", buildJsonObject {
                    put("status", JsonPrimitive(assessment.status.name))
                    fueling.minutesSinceLastMeal?.let { put("minutesSinceLastMeal", JsonPrimitive(it)) }
                    put("recent4hKcal", JsonPrimitive(fueling.recent4hKcal))
                    put("recent4hCarbsG", JsonPrimitive(fueling.recent4hCarbsG))
                    put("todayTotalKcal", JsonPrimitive(fueling.todayTotalKcal))
                    put("todayTotalCarbsG", JsonPrimitive(fueling.todayTotalCarbsG))
                    put("todayTotalProteinG", JsonPrimitive(fueling.todayTotalProteinG))
                    fueling.yesterdayTotalKcal?.let { put("yesterdayTotalKcal", JsonPrimitive(it)) }
                    fueling.yesterdayTotalCarbsG?.let { put("yesterdayTotalCarbsG", JsonPrimitive(it)) }
                    put("targetKcal", JsonPrimitive(fueling.targetKcal))
                    put("targetCarbsG", JsonPrimitive(fueling.targetCarbsG))
                    put("activeCaffeineMgNow", JsonPrimitive(fueling.activeCaffeineMgNow))
                    put("caffeineSleepStatus", JsonPrimitive(fueling.caffeineSleepStatus.name))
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
        isUk: Boolean,
        fueling: PreWorkoutFuelingContext? = null
    ): PreWorkoutBriefingDraft {
        val dayName = day?.day?.name ?: if (isUk) "Вільне тренування" else "Freestyle Workout"
        val readiness = day?.let { MuscleRecoveryEngine.readinessForRoutineDay(it, recovery) }
            ?: recovery.overallReadinessPercent
        val sleepMin = latestVitals?.sleepMinutes
        val significantPain = activePainLogs.filter { it.deletedAt == null && it.painLevel1To10 >= 4 }
        val isDeloadRecommended = readiness < 60 || (sleepMin != null && sleepMin < 330) ||
            (latestVitals?.sleepDebt3dMinutes ?: 0) >= 180 ||
            (latestVitals?.sleepHrNadirPct ?: 0.0) > 0.78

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
        latestVitals?.sleepHrNadirPct?.takeIf { it > 0.72 }?.let { nadir ->
            val pct = (nadir * 100.0).roundToInt()
            bullets += if (isUk) {
                "Пізній мінімум нічного ЧСС ($pct% ночі) — додай розминку і знизь навантаження на 10%, якщо штанга відчувається важкою."
            } else {
                "Late overnight HR nadir ($pct% of night) — extend warm-up and trim load 10% if weights feel heavy."
            }
        }

        val fuelingAssessment = fueling?.let {
            val isHeavy = day == null || day.exercises.any { de -> de.exercise.type == ExerciseType.WEIGHTED }
            PreWorkoutFuelingEngine.assess(it, isHeavySession = isHeavy)
        }
        if (fuelingAssessment != null && fuelingAssessment.status != PreWorkoutFuelingStatus.NO_DATA) {
            bullets += if (isUk) fuelingAssessment.calloutUk else fuelingAssessment.calloutEn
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
            } else if (de.exercise.type != ExerciseType.CARDIO && bestE1 != null && bullets.size < 5) {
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

        val fuelingSummaryNote = when (fuelingAssessment?.status) {
            PreWorkoutFuelingStatus.FASTED -> if (isUk) " Попередження: вихід натщесерце — додай швидкі вуглеводи перед розминкою." else " Warning: heading in fasted — add quick carbs before warm-up."
            PreWorkoutFuelingStatus.LOW_CARBS_RECENT -> if (isUk) " Мало вуглеводів за останні 4 год — бажано перекусити перед важкою базою." else " Low carbs over the last 4h — grab a quick carb snack before heavy compounds."
            else -> ""
        }

        val summary = if (isUk) {
            "Готовність дня **$dayName**: **$readiness%**. " +
                (if (isDeloadRecommended) "Рекомендовано знизити інтенсивність на 10–15% або прибрати 1 сет на вправу."
                else "Умови оптимальні для планової прогресії навантажень.") + fuelingSummaryNote
        } else {
            "**$dayName** readiness: **$readiness%**. " +
                (if (isDeloadRecommended) "Trim working weight by 10–15% or drop 1 set per exercise today."
                else "Conditions look solid for progressive overload.") + fuelingSummaryNote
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
