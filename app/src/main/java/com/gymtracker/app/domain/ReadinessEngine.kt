package com.gymtracker.app.domain

import com.gymtracker.app.data.db.DailyVitalsEntity
import com.gymtracker.app.data.db.HealthEventEntity
import com.gymtracker.app.data.db.HealthEventType
import com.gymtracker.app.data.db.WorkoutFull
import com.gymtracker.app.domain.sleep.SleepQualityAnalyzer
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale
import kotlin.math.roundToInt

enum class ReadinessStatus {
    PEAK,
    GOOD,
    MODERATE,
    LOW,
    UNAVAILABLE
}

enum class GymReadinessDecision {
    GREEN_PUSH,
    AMBER_AUTOREGULATE,
    RED_RECOVERY
}

enum class VitalsMetric {
    SLEEP_HOURS,
    DAILY_HR,
    RESTING_HR,
    SPO2_PCT,
    RESPIRATORY_RATE,
    WRIST_TEMP_C
}

data class LiveDaytimeHrSample(
    val time: Instant,
    val bpm: Int
)

data class LiveDaytimeHrContext(
    val todaySamples: List<LiveDaytimeHrSample>,
    val historicalDailyAvgBpms: List<Int> = emptyList(),
    val workoutWindowsToday: List<Pair<Instant, Instant>> = emptyList(),
    val now: Instant = Instant.now()
)

data class ReadinessSignal(
    val id: String,
    val isWarning: Boolean,
    val titleUk: String,
    val titleEn: String,
    val detailUk: String,
    val detailEn: String
)

data class DailyReadinessSnapshot(
    val score0To100: Int?,
    val status: ReadinessStatus,
    val latestSleepMinutes: Int?,
    val avgSleep7dMinutes: Int?,
    val latestRhr: Int?,
    val baselineRhr14d: Double?,
    val latestSpo2: Double?,
    val latestTempDeltaC: Double?,
    val signals: List<ReadinessSignal>,
    val liveHrLatestBpm: Int? = null,
    val liveHrRecentCalmBpm: Int? = null,
    val liveHrBaselineBpm: Double? = null,
    val liveHrUpdatedAt: Instant? = null,
    val latestRespiratoryRate: Double? = null,
    val baselineRespiratoryRate14d: Double? = null,
    val latestSpo2MinNight: Double? = null,
    val latestSleepEfficiencyPct: Double? = null,
    val latestSleepRestorativePct: Double? = null,
    val latestSpo2Odi3: Double? = null,
    val latestSleepStagesSource: String? = null,
    val latestSleepHrNadirPct: Double? = null,
    val latestSleepHrMinNight: Double? = null,
    val latestSleepDebt3dMinutes: Int? = null,
    val gymDecision: GymReadinessDecision? = null,
    val gymDecisionDriversEn: List<String> = emptyList(),
    val gymDecisionDriversUk: List<String> = emptyList(),
    val gymDecisionRationaleEn: String? = null,
    val gymDecisionRationaleUk: String? = null
) {
    fun describeActiveInputs(isUk: Boolean): String {
        val parts = buildList {
            if (latestSleepMinutes != null) add(if (isUk) "Сон" else "Sleep")
            if (latestSleepDebt3dMinutes != null && latestSleepDebt3dMinutes > 0) {
                add(if (isUk) "Борг сну (3д)" else "3d sleep debt")
            }
            if (latestSleepHrNadirPct != null) add(if (isUk) "Крива ЧСС ночі" else "Night HR nadir")
            if (latestRhr != null) add(if (isUk) "ЧСС спокою" else "Resting HR")
            if (liveHrRecentCalmBpm != null || liveHrLatestBpm != null) add(if (isUk) "Пульс (день)" else "Daytime HR")
            if (latestSpo2 != null || latestSpo2MinNight != null) add("SpO₂")
            if (latestRespiratoryRate != null) add(if (isUk) "Дихання" else "Resp. Rate")
            if (latestTempDeltaC != null) add(if (isUk) "Температура" else "Temp")
        }
        return if (parts.isEmpty()) {
            if (isUk) "Немає свіжих даних із годинника" else "No recent watch inputs synced yet"
        } else {
            val prefix = if (isUk) "На основі: " else "Based on: "
            prefix + parts.joinToString(", ")
        }
    }
}

object ReadinessEngine {

    private const val NADIR_EARLY_MAX = 0.55
    private const val NADIR_MODERATE_MAX = 0.72

    /**
     * Single shared readiness entry point used across Today, Stack, and Health so every screen
     * computes the exact same score from the exact same vitals, illness, workout-window, and live daytime HR inputs.
     */
    fun computeUnifiedReadiness(
        vitalsAsc: List<DailyVitalsEntity>,
        healthEvents: List<HealthEventEntity>,
        completedWorkouts: List<WorkoutFull>,
        todayHrSamples: List<LiveDaytimeHrSample>,
        dailyHrAvgByDate: Map<LocalDate, Int>,
        hcWorkoutWindowsToday: List<Pair<Instant, Instant>>,
        today: LocalDate = LocalDate.now(),
        zoneId: ZoneId = ZoneId.systemDefault(),
        now: Instant = Instant.now(),
        sleepTargetMinutes: Int = SleepQualityAnalyzer.DEFAULT_SLEEP_TARGET_MINUTES,
        medicalCases: List<com.gymtracker.app.data.db.MedicalCaseEntity> = emptyList()
    ): DailyReadinessSnapshot {
        val hasActiveIllness = UnifiedHealthStatusProvider.hasActiveIllness(
            healthEvents = healthEvents,
            medicalCases = medicalCases,
            today = today
        )
        val appWorkoutWindowsToday = completedWorkouts
            .filter {
                !it.workout.excludedFromStats &&
                    !it.workout.isInProgress &&
                    it.workout.deletedAt == null &&
                    it.workout.startedAt.atZone(zoneId).toLocalDate() == today
            }
            .map {
                it.workout.startedAt to (it.workout.endedAt ?: it.workout.startedAt.plusSeconds(45 * 60L))
            }
        val liveHrContext = if (todayHrSamples.isNotEmpty() || dailyHrAvgByDate.isNotEmpty()) {
            LiveDaytimeHrContext(
                todaySamples = todayHrSamples,
                historicalDailyAvgBpms = dailyHrAvgByDate
                    .filterKeys { it != today }
                    .values
                    .toList(),
                workoutWindowsToday = hcWorkoutWindowsToday + appWorkoutWindowsToday,
                now = now
            )
        } else {
            null
        }
        return computeReadiness(
            vitalsAsc = vitalsAsc,
            hasActiveIllness = hasActiveIllness,
            liveHr = liveHrContext,
            today = today,
            sleepTargetMinutes = sleepTargetMinutes
        )
    }

    fun computeReadiness(
        vitalsAsc: List<DailyVitalsEntity>,
        hasActiveIllness: Boolean = false,
        liveHr: LiveDaytimeHrContext? = null,
        today: LocalDate = LocalDate.now(),
        sleepTargetMinutes: Int = SleepQualityAnalyzer.DEFAULT_SLEEP_TARGET_MINUTES
    ): DailyReadinessSnapshot {
        val sorted = vitalsAsc.filter { it.deletedAt == null }.sortedBy { it.date }
        val staleCutoff = today.minusDays(2) // 48h freshness window
        val freshVitals = sorted.filter { v ->
            !v.date.isBefore(staleCutoff) && (
                v.sleepMinutes != null ||
                    v.restingHr != null ||
                    v.spo2Avg != null ||
                    v.spo2MinNight != null ||
                    v.respiratoryRateAvg != null ||
                    v.wristTempDeltaC != null ||
                    v.sleepEfficiencyPct != null ||
                    v.sleepHrNadirPct != null ||
                    v.sleepDebt3dMinutes != null
                )
        }

        val hasFreshLiveHr = liveHr?.todaySamples?.any { it.bpm in 35..220 } == true
        if (freshVitals.isEmpty() && !hasFreshLiveHr && !hasActiveIllness) {
            val last7Sleep = sorted.takeLast(7).mapNotNull { it.sleepMinutes }
            val avgSleep7d = if (last7Sleep.isNotEmpty()) last7Sleep.average().roundToInt() else null
            val priorWindow = if (sorted.size > 1) sorted.dropLast(1).takeLast(14) else emptyList()
            val baselineRhr = priorWindow.mapNotNull { it.restingHr?.toDouble() }.takeIf { it.size >= 3 }?.average()
            val baselineResp = priorWindow.mapNotNull { it.respiratoryRateAvg }.takeIf { it.size >= 3 }?.average()
            val signal = if (sorted.isEmpty()) {
                ReadinessSignal(
                    id = "no_vitals_yet",
                    isWarning = false,
                    titleUk = "Синхронізуй годинник або кільце",
                    titleEn = "Sync watch or smart ring",
                    detailUk = "Підтягни сон, RHR та SpO₂ з Health Connect, щоб бачити персональний індекс самопочуття.",
                    detailEn = "Pull sleep, RHR, and SpO₂ from Health Connect to track your personal wellbeing index."
                )
            } else {
                ReadinessSignal(
                    id = "stale_vitals",
                    isWarning = false,
                    titleUk = "Дані годинника застаріли (>48 год)",
                    titleEn = "Watch vitals stale (>48h)",
                    detailUk = "Синхронізуй останні дані сну й пульсу з Health Connect для розрахунку індексу.",
                    detailEn = "Sync recent sleep and HR data from Health Connect to compute today's readiness."
                )
            }
            return DailyReadinessSnapshot(
                score0To100 = null,
                status = ReadinessStatus.UNAVAILABLE,
                latestSleepMinutes = null,
                avgSleep7dMinutes = avgSleep7d,
                latestRhr = null,
                baselineRhr14d = baselineRhr,
                latestSpo2 = null,
                latestTempDeltaC = null,
                signals = listOf(signal),
                latestRespiratoryRate = null,
                baselineRespiratoryRate14d = baselineResp,
                latestSpo2MinNight = null,
                gymDecision = null
            )
        }

        val latestSleepRow = freshVitals.lastOrNull { it.sleepMinutes != null }
        val latestSleep = latestSleepRow?.sleepMinutes
        val latestRhr = freshVitals.lastOrNull { it.restingHr != null }?.restingHr
        val latestSpo2 = freshVitals.lastOrNull { it.spo2Avg != null }?.spo2Avg
        val latestSpo2MinNight = freshVitals.lastOrNull { it.spo2MinNight != null }?.spo2MinNight
        val latestRespRate = freshVitals.lastOrNull { it.respiratoryRateAvg != null }?.respiratoryRateAvg
        val latestTemp = freshVitals.lastOrNull { it.wristTempDeltaC != null }?.wristTempDeltaC
        val latestHrNadirPct = freshVitals.lastOrNull { it.sleepHrNadirPct != null }?.sleepHrNadirPct
        val latestHrMinNight = freshVitals.lastOrNull { it.sleepHrMinNight != null }?.sleepHrMinNight

        val latestArchRow = freshVitals.lastOrNull {
            it.sleepDeepMinutes != null && it.sleepLightMinutes != null && it.sleepRemMinutes != null
        }
        val latestEff = freshVitals.lastOrNull { it.sleepEfficiencyPct != null }?.sleepEfficiencyPct
        val latestRestorativePct = latestArchRow?.let { r ->
            val act = (r.sleepDeepMinutes ?: 0) + (r.sleepLightMinutes ?: 0) + (r.sleepRemMinutes ?: 0)
            if (act > 0) ((r.sleepDeepMinutes ?: 0) + (r.sleepRemMinutes ?: 0)) * 100.0 / act else null
        }
        val latestOdi3 = freshVitals.lastOrNull { it.spo2Odi3 != null }?.spo2Odi3
        val latestStagesSource = freshVitals.lastOrNull { it.sleepStagesSource != null }?.sleepStagesSource

        val last7Sleep = sorted.takeLast(7).mapNotNull { it.sleepMinutes }
        val avgSleep7d = if (last7Sleep.isNotEmpty()) last7Sleep.average().roundToInt() else null

        val priorWindow = if (sorted.size > 1) sorted.dropLast(1).takeLast(14) else emptyList()
        val baselineRhr = priorWindow.mapNotNull { it.restingHr?.toDouble() }.takeIf { it.size >= 3 }?.average()
        val baselineResp = priorWindow.mapNotNull { it.respiratoryRateAvg }.takeIf { it.size >= 3 }?.average()

        // Rolling 3-day sleep debt: prefer persisted value on latest fresh row, otherwise derive dynamically from last 3 nights
        val anchorDate = latestSleepRow?.date ?: today
        val last3NightsSleep = sorted
            .filter { !it.date.isBefore(anchorDate.minusDays(2)) && !it.date.isAfter(anchorDate) }
            .mapNotNull { it.sleepMinutes?.takeIf { m -> m > 0 } }
        val latestSleepDebt3d = freshVitals.lastOrNull { it.sleepDebt3dMinutes != null }?.sleepDebt3dMinutes
            ?: SleepQualityAnalyzer.computeRollingSleepDebt3dMinutes(last3NightsSleep, sleepTargetMinutes)

        var score = 82.0
        val signals = mutableListOf<ReadinessSignal>()
        val negativeDriversEn = mutableListOf<String>()
        val negativeDriversUk = mutableListOf<String>()
        val positiveDriversEn = mutableListOf<String>()
        val positiveDriversUk = mutableListOf<String>()

        // 1. Direct Signal: Single-night sleep duration + 3-day rolling sleep debt (~35% weight)
        if (latestSleep != null) {
            when {
                latestSleep >= sleepTargetMinutes -> {
                    score += 8.0
                    positiveDriversEn += "solid sleep"
                    positiveDriversUk += "повноцінний сон"
                    signals += ReadinessSignal(
                        id = "sleep_good",
                        isWarning = false,
                        titleUk = "Якісний сон (${formatHmUk(latestSleep)})",
                        titleEn = "Solid sleep (${formatHmEn(latestSleep)})",
                        detailUk = "Відновлення ЦНС та гормонального фону у нормі.",
                        detailEn = "CNS and hormonal recovery supported by full sleep."
                    )
                }
                latestSleep < 360 -> {
                    score -= 20.0
                    negativeDriversEn += "short sleep (${formatHmEn(latestSleep)})"
                    negativeDriversUk += "короткий сон (${formatHmUk(latestSleep)})"
                    signals += ReadinessSignal(
                        id = "sleep_low",
                        isWarning = true,
                        titleUk = "Дефіцит сну (${formatHmUk(latestSleep)})",
                        titleEn = "Sleep deficit (${formatHmEn(latestSleep)})",
                        detailUk = "Обмеж пізній кофеїн, додай вечірній релакс (Магній/Гліцин) та не форсуй PR.",
                        detailEn = "Cut afternoon caffeine, prioritize bedtime recovery, and avoid forcing heavy PRs."
                    )
                }
                latestSleep < 420 -> {
                    score -= 7.0
                }
            }
        }

        if (latestSleepDebt3d != null && latestSleepDebt3d >= 90) {
            val isHeavyDebt = latestSleepDebt3d >= 180
            score -= if (isHeavyDebt) 14.0 else 7.0
            negativeDriversEn += "${formatHmEn(latestSleepDebt3d)} 3d sleep debt"
            negativeDriversUk += "${formatHmUk(latestSleepDebt3d)} боргу сну за 3д"
            signals += ReadinessSignal(
                id = "sleep_debt_3d",
                isWarning = true,
                titleUk = "Накопичений борг сну: ${formatHmUk(latestSleepDebt3d)} за 3 дні",
                titleEn = "3-day sleep debt: ${formatHmEn(latestSleepDebt3d)}",
                detailUk = "Кілька коротких ночей поспіль виснажують ЦНС — тримай 1–2 RIR у запасі та лягай раніше.",
                detailEn = "Consecutive short nights compound CNS fatigue — keep 1–2 RIR in reserve and prioritize sleep tonight."
            )
        }

        // 2. Direct Signal: Overnight HR Nadir Timing ("Hammock Curve", ~25% weight) + Resting HR vs 14d baseline (~20%)
        val isLateNadir = latestHrNadirPct != null && latestHrNadirPct > NADIR_MODERATE_MAX
        if (latestHrNadirPct != null) {
            val pctInt = (latestHrNadirPct.coerceIn(0.0, 1.0) * 100.0).roundToInt()
            when {
                latestHrNadirPct <= NADIR_EARLY_MAX -> {
                    score += 5.0
                    positiveDriversEn += "early HR nadir"
                    positiveDriversUk += "ранній мінімум ЧСС"
                    signals += ReadinessSignal(
                        id = "hr_nadir_early",
                        isWarning = false,
                        titleUk = "Ранній мінімум нічного ЧСС ($pctInt% ночі)",
                        titleEn = "Early overnight HR nadir ($pctInt% of night)",
                        detailUk = "Серце швидко перейшло в режим глибокого відновлення — добрий вегетативний відгук.",
                        detailEn = "Heart rate settled early in the night — strong autonomic recovery curve."
                    )
                }
                latestHrNadirPct <= NADIR_MODERATE_MAX -> {
                    score -= 3.0
                }
                else -> {
                    score -= 14.0
                    negativeDriversEn += "late HR nadir ($pctInt% of night)"
                    negativeDriversUk += "пізній мінімум ЧСС ($pctInt% ночі)"
                    signals += ReadinessSignal(
                        id = "hr_nadir_late",
                        isWarning = true,
                        titleUk = "Пізній мінімум ЧСС ($pctInt% ночі)",
                        titleEn = "Late overnight HR nadir ($pctInt% of night)",
                        detailUk = "Пульс знижувався до самого ранку — ознака вечірнього стресу, пізньої їжі або втоми ЦНС.",
                        detailEn = "Heart rate stayed elevated until late morning — sign of evening stress, late meal, or CNS strain."
                    )
                }
            }
        }

        val rhrDiff = if (latestRhr != null && baselineRhr != null) latestRhr - baselineRhr else null
        if (rhrDiff != null && latestRhr != null && baselineRhr != null) {
            when {
                rhrDiff >= 5.0 -> {
                    score -= 16.0
                    negativeDriversEn += "RHR +${rhrDiff.roundToInt()} bpm"
                    negativeDriversUk += "RHR +${rhrDiff.roundToInt()} уд/хв"
                    signals += ReadinessSignal(
                        id = "rhr_elevated",
                        isWarning = true,
                        titleUk = "ЧСС спокою +${rhrDiff.roundToInt()} уд/хв вище норми",
                        titleEn = "Resting HR +${rhrDiff.roundToInt()} bpm above baseline",
                        detailUk = "Поточний $latestRhr vs база ${baselineRhr.roundToInt()}. Можлива перевтома, стрес або початок застуди.",
                        detailEn = "Current $latestRhr vs ${baselineRhr.roundToInt()} baseline. Sign of fatigue, stress, or early illness."
                    )
                }
                rhrDiff >= 3.0 -> {
                    score -= 8.0
                    negativeDriversEn += "RHR +${rhrDiff.roundToInt()} bpm"
                    negativeDriversUk += "RHR +${rhrDiff.roundToInt()} уд/хв"
                    signals += ReadinessSignal(
                        id = "rhr_slightly_elevated",
                        isWarning = true,
                        titleUk = "ЧСС спокою трохи вище бази (+${rhrDiff.roundToInt()} уд/хв)",
                        titleEn = "Resting HR slightly above baseline (+${rhrDiff.roundToInt()} bpm)",
                        detailUk = "Поточний $latestRhr vs база ${baselineRhr.roundToInt()} — стеж за самопочуттям на розминці.",
                        detailEn = "Current $latestRhr vs ${baselineRhr.roundToInt()} baseline — gauge warm-up bar speed."
                    )
                }
                rhrDiff <= -3.0 -> {
                    score += 4.0
                }
            }
        }

        // 3. Direct Signal: Respiratory Rate vs 14d baseline (~20%) + Severe Nocturnal SpO2 & Skin Temp alerts
        val respDelta = if (latestRespRate != null && baselineResp != null) latestRespRate - baselineResp else null
        if (respDelta != null && latestRespRate != null && baselineResp != null) {
            when {
                respDelta >= 1.8 -> {
                    score -= 16.0
                    negativeDriversEn += String.format(Locale.US, "resp. rate +%.1f/min", respDelta)
                    negativeDriversUk += String.format(Locale.US, "дихання +%.1f/хв", respDelta)
                    signals += ReadinessSignal(
                        id = "resp_rate_elevated",
                        isWarning = true,
                        titleUk = String.format(Locale.US, "Частота дихання +%.1f/хв вище бази", respDelta),
                        titleEn = String.format(Locale.US, "Respiratory rate +%.1f/min above baseline", respDelta),
                        detailUk = String.format(Locale.US, "Поточна %.1f vs база %.1f вдих/хв — ранній маркер застуди або перевантаження ЦНС.", latestRespRate, baselineResp),
                        detailEn = String.format(Locale.US, "Current %.1f vs %.1f br/min baseline — early sign of illness or CNS overload.", latestRespRate, baselineResp)
                    )
                }
                respDelta >= 1.2 -> {
                    score -= 8.0
                    negativeDriversEn += String.format(Locale.US, "resp. rate +%.1f/min", respDelta)
                    negativeDriversUk += String.format(Locale.US, "дихання +%.1f/хв", respDelta)
                    signals += ReadinessSignal(
                        id = "resp_rate_elevated",
                        isWarning = true,
                        titleUk = String.format(Locale.US, "Помірно підвищене дихання (+%.1f/хв)", respDelta),
                        titleEn = String.format(Locale.US, "Moderately elevated respiratory rate (+%.1f/min)", respDelta),
                        detailUk = String.format(Locale.US, "Поточна %.1f vs база %.1f вдих/хв — бережи ЦНС на важкій базі.", latestRespRate, baselineResp),
                        detailEn = String.format(Locale.US, "Current %.1f vs %.1f br/min baseline — keep heavy compounds controlled.", latestRespRate, baselineResp)
                    )
                }
            }
        }

        if (latestTemp != null && latestTemp >= 0.4) {
            score -= 18.0
            negativeDriversEn += String.format(Locale.US, "skin temp +%.1f°C", latestTemp)
            negativeDriversUk += String.format(Locale.US, "температура +%.1f°C", latestTemp)
            signals += ReadinessSignal(
                id = "temp_spike",
                isWarning = true,
                titleUk = String.format(Locale.US, "Температура шкіри +%.1f°C", latestTemp),
                titleEn = String.format(Locale.US, "Skin temperature +%.1f°C", latestTemp),
                detailUk = "Підвищення нічної температури часто передує вірусній інфекції за 1–2 дні.",
                detailEn = "Overnight temperature spike can precede viral illness by 1–2 days."
            )
        }

        if (latestSpo2 != null && latestSpo2 < 95.0) {
            score -= 12.0
            negativeDriversEn += String.format(Locale.US, "low SpO₂ (%.1f%%)", latestSpo2)
            negativeDriversUk += String.format(Locale.US, "низька SpO₂ (%.1f%%)", latestSpo2)
            signals += ReadinessSignal(
                id = "spo2_low",
                isWarning = true,
                titleUk = String.format(Locale.US, "Низька SpO₂: %.1f%%", latestSpo2),
                titleEn = String.format(Locale.US, "Low SpO₂: %.1f%%", latestSpo2),
                detailUk = "Перевір якість дихання уві сні та провітрювання спальні.",
                detailEn = "Check sleep breathing quality and bedroom ventilation."
            )
        }

        if (latestSpo2MinNight != null && latestSpo2MinNight < 90.0) {
            score -= 10.0
            negativeDriversEn += String.format(Locale.US, "SpO₂ dip %.0f%%", latestSpo2MinNight)
            negativeDriversUk += String.format(Locale.US, "падіння SpO₂ %.0f%%", latestSpo2MinNight)
            signals += ReadinessSignal(
                id = "spo2_night_dip",
                isWarning = true,
                titleUk = String.format(Locale.US, "Нічний мінімум SpO₂: %.0f%%", latestSpo2MinNight),
                titleEn = String.format(Locale.US, "Overnight SpO₂ nadir: %.0f%%", latestSpo2MinNight),
                detailUk = "Зафіксовано нічне падіння кисню нижче 90% — можливе погіршення відновлення сну.",
                detailEn = "Overnight oxygen dipped below 90% — may indicate disrupted sleep breathing."
            )
        }

        if (latestOdi3 != null && latestOdi3 >= 5.0) {
            score -= 12.0
            negativeDriversEn += String.format(Locale.US, "ODI-3 %.1f/h", latestOdi3)
            negativeDriversUk += String.format(Locale.US, "ODI-3 %.1f/год", latestOdi3)
            signals += ReadinessSignal(
                id = "spo2_odi3_elevated",
                isWarning = true,
                titleUk = String.format(Locale.US, "Підвищений нічний ODI-3: %.1f/год", latestOdi3),
                titleEn = String.format(Locale.US, "Elevated overnight ODI-3: %.1f/h", latestOdi3),
                detailUk = "Часті епізоди падіння SpO₂ ≥3% (≤94%) під час сну — знижуй інтенсивність важких базових сетів.",
                detailEn = "Frequent ≥3% SpO₂ desaturations (≤94%) during sleep — moderate heavy compound CNS demand."
            )
        }

        // Informational / tie-breaker signals (estimated sleep stages capped to <= 5% impact so estimation noise never sabotages gym decisions)
        if (latestEff != null && latestEff < 82.0) {
            score -= 3.0
            signals += ReadinessSignal(
                id = "sleep_efficiency_low",
                isWarning = true,
                titleUk = String.format(Locale.US, "Низька ефективність сну: %.0f%%", latestEff),
                titleEn = String.format(Locale.US, "Low sleep efficiency: %.0f%%", latestEff),
                detailUk = "Помітна фрагментація сну — закладай трохи більший відпочинок між сетами.",
                detailEn = "Noticeable sleep fragmentation — allow slightly longer rest between heavy sets."
            )
        }

        if (latestRestorativePct != null) {
            if (latestRestorativePct < 30.0) {
                score -= 3.0 // Capped <= 5% weight (informational tie-breaker only)
                signals += ReadinessSignal(
                    id = "sleep_restorative_low",
                    isWarning = false,
                    titleUk = String.format(Locale.US, "Оцінка Deep + REM: %.0f%% (інформаційно)", latestRestorativePct),
                    titleEn = String.format(Locale.US, "Estimated Deep + REM: %.0f%% (info)", latestRestorativePct),
                    detailUk = "Орієнтовна частка стадій сну нижча за 30% — враховується лише як вторинний контекст.",
                    detailEn = "Estimated stage share is below 30% — shown for context only without overriding direct recovery metrics."
                )
            } else if (latestRestorativePct >= 40.0) {
                score += 2.0 // Capped <= 5% weight
                signals += ReadinessSignal(
                    id = "sleep_restorative_good",
                    isWarning = false,
                    titleUk = String.format(Locale.US, "Сильна відновлювальна фаза (%.0f%% Deep+REM)", latestRestorativePct),
                    titleEn = String.format(Locale.US, "Strong restorative sleep (%.0f%% Deep+REM)", latestRestorativePct),
                    detailUk = "Достатня частка глибокого й REM-сну для силового прогресу.",
                    detailEn = "Solid Deep + REM architecture supporting heavy training output."
                )
            }
        }

        if (hasActiveIllness) {
            score -= 25.0
            negativeDriversEn += "active illness"
            negativeDriversUk += "активна хвороба"
            signals += ReadinessSignal(
                id = "active_illness",
                isWarning = true,
                titleUk = "Активна хвороба в журналі",
                titleEn = "Active illness logged",
                detailUk = "Пріоритет — сон, гідратація та пауза важких тренувань до одужання.",
                detailEn = "Prioritize sleep, hydration, and pause heavy training until recovered."
            )
        }

        // 4. Direct Signal: Non-workout daytime HR deviation
        var liveHrLatestBpm: Int? = null
        var liveHrRecentCalmBpm: Int? = null
        var liveHrBaselineBpm: Double? = null
        var liveHrUpdatedAt: Instant? = null
        var liveHrElevatedDelta = 0.0

        if (liveHr != null) {
            val validSamples = liveHr.todaySamples.filter { it.bpm in 35..220 }
            val latestSample = validSamples.maxByOrNull { it.time }
            liveHrLatestBpm = latestSample?.bpm
            liveHrUpdatedAt = latestSample?.time

            val calmSamples = validSamples.filter { s ->
                liveHr.workoutWindowsToday.none { (ws, we) ->
                    !s.time.isBefore(ws) && !s.time.isAfter(we.plusSeconds(30 * 60L))
                }
            }
            val recentCutoff = liveHr.now.minusSeconds(2 * 3600L)
            val recentWindow = calmSamples.filter { !it.time.isBefore(recentCutoff) && !it.time.isAfter(liveHr.now) }
            val recentPool = when {
                recentWindow.isNotEmpty() -> recentWindow
                calmSamples.isNotEmpty() -> calmSamples.takeLast(6)
                else -> validSamples.takeLast(6)
            }

            if (recentPool.isNotEmpty()) {
                val sortedBpms = recentPool.map { it.bpm }.sorted()
                val calmMedian = sortedBpms[sortedBpms.size / 2]
                liveHrRecentCalmBpm = calmMedian

                val validHist = liveHr.historicalDailyAvgBpms.filter { it in 45..130 }.sorted()
                val baseline = when {
                    validHist.size >= 3 -> validHist[validHist.size / 2].toDouble()
                    baselineRhr != null -> baselineRhr + 14.0
                    latestRhr != null -> latestRhr.toDouble() + 14.0
                    else -> 72.0
                }
                liveHrBaselineBpm = baseline

                val delta = calmMedian - baseline
                liveHrElevatedDelta = delta
                val nowDisplay = liveHrLatestBpm ?: calmMedian
                when {
                    delta >= 14.0 -> {
                        score -= 18.0
                        negativeDriversEn += "daytime HR +${delta.roundToInt()} bpm"
                        negativeDriversUk += "денний ЧСС +${delta.roundToInt()} уд/хв"
                        signals += ReadinessSignal(
                            id = "live_hr_high",
                            isWarning = true,
                            titleUk = "Підвищений денний пульс (+${delta.roundToInt()} уд/хв)",
                            titleEn = "Elevated daytime HR (+${delta.roundToInt()} bpm)",
                            detailUk = "Нещодавній фон ~$calmMedian уд/хв (норма ${baseline.roundToInt()}, зараз $nowDisplay). Ознака стресу, зневоднення, кофеїну або втоми.",
                            detailEn = "Recent resting background ~$calmMedian bpm vs ${baseline.roundToInt()} norm (now $nowDisplay bpm). Possible stress, dehydration, or fatigue."
                        )
                    }
                    delta >= 8.0 -> {
                        score -= 10.0
                        negativeDriversEn += "daytime HR +${delta.roundToInt()} bpm"
                        negativeDriversUk += "денний ЧСС +${delta.roundToInt()} уд/хв"
                        signals += ReadinessSignal(
                            id = "live_hr_elevated",
                            isWarning = true,
                            titleUk = "Помірно підвищений пульс (+${delta.roundToInt()} уд/хв)",
                            titleEn = "Moderately elevated HR (+${delta.roundToInt()} bpm)",
                            detailUk = "Денний фон ~$calmMedian уд/хв проти норми ${baseline.roundToInt()} (зараз $nowDisplay). Зроби паузу або попий води.",
                            detailEn = "Daytime background ~$calmMedian bpm vs ${baseline.roundToInt()} norm (now $nowDisplay bpm). Hydrate or take a short breather."
                        )
                    }
                    delta <= -5.0 && calmMedian >= 45 -> {
                        score += 6.0
                        signals += ReadinessSignal(
                            id = "live_hr_calm",
                            isWarning = false,
                            titleUk = "Спокійний денний фон (~$calmMedian уд/хв)",
                            titleEn = "Calm daytime background (~$calmMedian bpm)",
                            detailUk = "Останній замір: $nowDisplay уд/хв · нижче твоєї денної норми ${baseline.roundToInt()} уд/хв — добрий рівень відновлення.",
                            detailEn = "Latest sample: $nowDisplay bpm · below your daytime norm (${baseline.roundToInt()} bpm) — solid autonomic recovery."
                        )
                    }
                    else -> {
                        score += (-delta * 0.5).coerceIn(-4.0, 4.0)
                        signals += ReadinessSignal(
                            id = "live_hr_normal",
                            isWarning = false,
                            titleUk = "Денний фон у нормі (~$calmMedian уд/хв)",
                            titleEn = "Daytime background normal (~$calmMedian bpm)",
                            detailUk = "Медіана спокою ~$calmMedian уд/хв · останній замір: $nowDisplay уд/хв (норма ~${baseline.roundToInt()} уд/хв).",
                            detailEn = "Calm median ~$calmMedian bpm · latest sample: $nowDisplay bpm (daytime norm ~${baseline.roundToInt()} bpm)."
                        )
                    }
                }
            }
        }

        val finalScore = score.roundToInt().coerceIn(5, 100)
        val status = when {
            finalScore >= 85 -> ReadinessStatus.PEAK
            finalScore >= 68 -> ReadinessStatus.GOOD
            finalScore >= 48 -> ReadinessStatus.MODERATE
            else -> ReadinessStatus.LOW
        }

        // Practical 3-tier Gym Readiness Decision driven strictly by direct physiological signals
        val hasSevereSpo2 = (latestSpo2MinNight != null && latestSpo2MinNight < 90.0) ||
            (latestOdi3 != null && latestOdi3 >= 5.0)
        val hasHeavyDebt = latestSleepDebt3d != null && latestSleepDebt3d >= 180
        val hasModerateDebt = latestSleepDebt3d != null && latestSleepDebt3d >= 90

        val gymDecision = when {
            hasActiveIllness ||
                finalScore < 52 ||
                (latestTemp != null && latestTemp >= 0.4 && finalScore < 65) ||
                (isLateNadir && hasHeavyDebt && finalScore < 64) ||
                (hasSevereSpo2 && finalScore < 60) -> GymReadinessDecision.RED_RECOVERY
            finalScore < 72 ||
                isLateNadir ||
                hasModerateDebt ||
                hasSevereSpo2 ||
                (rhrDiff != null && rhrDiff >= 3.0) ||
                (respDelta != null && respDelta >= 1.2) ||
                liveHrElevatedDelta >= 8.0 -> GymReadinessDecision.AMBER_AUTOREGULATE
            else -> GymReadinessDecision.GREEN_PUSH
        }

        val topDriversEn = if (gymDecision == GymReadinessDecision.GREEN_PUSH) {
            positiveDriversEn.take(2)
        } else {
            negativeDriversEn.take(2)
        }
        val topDriversUk = if (gymDecision == GymReadinessDecision.GREEN_PUSH) {
            positiveDriversUk.take(2)
        } else {
            negativeDriversUk.take(2)
        }

        val rationaleEn = buildDecisionRationaleEn(gymDecision, topDriversEn)
        val rationaleUk = buildDecisionRationaleUk(gymDecision, topDriversUk)

        return DailyReadinessSnapshot(
            score0To100 = finalScore,
            status = status,
            latestSleepMinutes = latestSleep,
            avgSleep7dMinutes = avgSleep7d,
            latestRhr = latestRhr,
            baselineRhr14d = baselineRhr,
            latestSpo2 = latestSpo2,
            latestTempDeltaC = latestTemp,
            signals = signals,
            liveHrLatestBpm = liveHrLatestBpm,
            liveHrRecentCalmBpm = liveHrRecentCalmBpm,
            liveHrBaselineBpm = liveHrBaselineBpm,
            liveHrUpdatedAt = liveHrUpdatedAt,
            latestRespiratoryRate = latestRespRate,
            baselineRespiratoryRate14d = baselineResp,
            latestSpo2MinNight = latestSpo2MinNight,
            latestSleepEfficiencyPct = latestEff,
            latestSleepRestorativePct = latestRestorativePct,
            latestSpo2Odi3 = latestOdi3,
            latestSleepStagesSource = latestStagesSource,
            latestSleepHrNadirPct = latestHrNadirPct,
            latestSleepHrMinNight = latestHrMinNight,
            latestSleepDebt3dMinutes = latestSleepDebt3d,
            gymDecision = gymDecision,
            gymDecisionDriversEn = topDriversEn,
            gymDecisionDriversUk = topDriversUk,
            gymDecisionRationaleEn = rationaleEn,
            gymDecisionRationaleUk = rationaleUk
        )
    }

    private fun buildDecisionRationaleEn(
        decision: GymReadinessDecision,
        drivers: List<String>
    ): String {
        val prefix = drivers.takeIf { it.isNotEmpty() }
            ?.joinToString(" + ")
            ?.replaceFirstChar { it.uppercase(Locale.US) }
        return when (decision) {
            GymReadinessDecision.GREEN_PUSH ->
                if (prefix != null) "$prefix — train as planned and push target progressions."
                else "Recovered — train as planned and push target progressions."
            GymReadinessDecision.AMBER_AUTOREGULATE ->
                if (prefix != null) "$prefix — warm up and drop 10% load or 1 set if weights feel heavy."
                else "Mixed signals — warm up normally and drop 10% load or 1 set if weights feel heavy."
            GymReadinessDecision.RED_RECOVERY ->
                if (prefix != null) "$prefix — swap heavy compounds for light technique, pump work, or rest."
                else "High fatigue — swap heavy compounds for light technique, pump work, or a rest day."
        }
    }

    private fun buildDecisionRationaleUk(
        decision: GymReadinessDecision,
        drivers: List<String>
    ): String {
        val prefix = drivers.takeIf { it.isNotEmpty() }
            ?.joinToString(" + ")
            ?.replaceFirstChar { it.uppercase(Locale.forLanguageTag("uk")) }
        return when (decision) {
            GymReadinessDecision.GREEN_PUSH ->
                if (prefix != null) "$prefix — тренуйся за планом і прогресуй у робочих вагах."
                else "Добре відновлення — тренуйся за планом і прогресуй у робочих вагах."
            GymReadinessDecision.AMBER_AUTOREGULATE ->
                if (prefix != null) "$prefix — розімнись і зменш вагу на 10% або −1 підхід, якщо штанга важка."
                else "Змішані сигнали — розімнись і зменш вагу на 10% або −1 підхід, якщо відчуваєш втому."
            GymReadinessDecision.RED_RECOVERY ->
                if (prefix != null) "$prefix — заміни важку базу на легку техніку, пампінг або відпочинок."
                else "Висока втома — заміни важку базу на легку техніку, пампінг або день відпочинку."
        }
    }

    private fun formatHmEn(totalMinutes: Int): String {
        val h = totalMinutes / 60
        val m = totalMinutes % 60
        return if (h > 0 && m > 0) "${h}h ${m}m" else if (h > 0) "${h}h" else "${m}m"
    }

    private fun formatHmUk(totalMinutes: Int): String {
        val h = totalMinutes / 60
        val m = totalMinutes % 60
        return if (h > 0 && m > 0) "$h год $m хв" else if (h > 0) "$h год" else "$m хв"
    }
}
