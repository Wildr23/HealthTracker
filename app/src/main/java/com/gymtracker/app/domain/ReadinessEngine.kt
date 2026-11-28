package com.gymtracker.app.domain

import com.gymtracker.app.data.db.DailyVitalsEntity
import java.time.Instant
import java.util.Locale
import kotlin.math.roundToInt

enum class ReadinessStatus {
    PEAK,
    GOOD,
    MODERATE,
    LOW
}

enum class VitalsMetric {
    SLEEP_HOURS,
    DAILY_HR,
    RESTING_HR,
    SPO2_PCT,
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
    val score0To100: Int,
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
    val liveHrUpdatedAt: Instant? = null
) {
    fun describeActiveInputs(isUk: Boolean): String {
        val parts = buildList {
            if (latestSleepMinutes != null) add(if (isUk) "Сон" else "Sleep")
            if (latestRhr != null) add(if (isUk) "ЧСС спокою" else "Resting HR")
            if (liveHrRecentCalmBpm != null || liveHrLatestBpm != null) add(if (isUk) "Пульс (день)" else "Daytime HR")
            if (latestSpo2 != null) add("SpO₂")
            if (latestTempDeltaC != null) add(if (isUk) "Температура" else "Temp")
        }
        return if (parts.isEmpty()) {
            if (isUk) "Немає даних із годинника" else "No watch inputs synced yet"
        } else {
            val prefix = if (isUk) "На основі: " else "Based on: "
            prefix + parts.joinToString(", ")
        }
    }
}

object ReadinessEngine {

    fun computeReadiness(
        vitalsAsc: List<DailyVitalsEntity>,
        hasActiveIllness: Boolean = false,
        liveHr: LiveDaytimeHrContext? = null
    ): DailyReadinessSnapshot {
        val sorted = vitalsAsc.filter { it.deletedAt == null }.sortedBy { it.date }
        val latest = sorted.lastOrNull()
        val latestSleep = sorted.lastOrNull { it.sleepMinutes != null }?.sleepMinutes
        val latestRhr = sorted.lastOrNull { it.restingHr != null }?.restingHr
        val latestSpo2 = sorted.lastOrNull { it.spo2Avg != null }?.spo2Avg
        val latestTemp = sorted.lastOrNull { it.wristTempDeltaC != null }?.wristTempDeltaC

        val last7Sleep = sorted.takeLast(7).mapNotNull { it.sleepMinutes }
        val avgSleep7d = if (last7Sleep.isNotEmpty()) last7Sleep.average().roundToInt() else null

        val priorWindow = if (sorted.size > 1) sorted.dropLast(1).takeLast(14) else emptyList()
        val baselineRhr = priorWindow.mapNotNull { it.restingHr?.toDouble() }.takeIf { it.size >= 3 }?.average()

        var score = 82.0
        val signals = mutableListOf<ReadinessSignal>()

        if (latestSleep != null) {
            when {
                latestSleep >= 450 -> {
                    score += 8.0
                    signals += ReadinessSignal(
                        id = "sleep_good",
                        isWarning = false,
                        titleUk = "Якісний сон (${latestSleep / 60}г ${latestSleep % 60}хв)",
                        titleEn = "Solid sleep (${latestSleep / 60}h ${latestSleep % 60}m)",
                        detailUk = "Відновлення ЦНС та гормонального фону у нормі.",
                        detailEn = "CNS and hormonal recovery supported by full sleep."
                    )
                }
                latestSleep < 360 -> {
                    score -= 22.0
                    signals += ReadinessSignal(
                        id = "sleep_low",
                        isWarning = true,
                        titleUk = "Дефіцит сну (${latestSleep / 60}г ${latestSleep % 60}хв)",
                        titleEn = "Sleep deficit (${latestSleep / 60}h ${latestSleep % 60}m)",
                        detailUk = "Обмеж пізній кофеїн, додай вечірній релакс (Магній/Гліцин) та не форсуй PR.",
                        detailEn = "Cut afternoon caffeine, prioritize bedtime recovery, and avoid forcing heavy PRs."
                    )
                }
                latestSleep < 420 -> score -= 8.0
            }
        }

        if (latestRhr != null && baselineRhr != null) {
            val diff = latestRhr - baselineRhr
            if (diff >= 5.0) {
                score -= 16.0
                signals += ReadinessSignal(
                    id = "rhr_elevated",
                    isWarning = true,
                    titleUk = "ЧСС спокою +${diff.roundToInt()} уд/хв вище норми",
                    titleEn = "Resting HR +${diff.roundToInt()} bpm above baseline",
                    detailUk = "Поточний $latestRhr vs база ${baselineRhr.roundToInt()}. Можлива перевтома, стрес або початок застуди.",
                    detailEn = "Current $latestRhr vs ${baselineRhr.roundToInt()} baseline. Sign of fatigue, stress, or early illness."
                )
            } else if (diff <= -3.0) {
                score += 4.0
            }
        }

        if (latestTemp != null && latestTemp >= 0.4) {
            score -= 18.0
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
            signals += ReadinessSignal(
                id = "spo2_low",
                isWarning = true,
                titleUk = String.format(Locale.US, "Низька SpO₂: %.1f%%", latestSpo2),
                titleEn = String.format(Locale.US, "Low SpO₂: %.1f%%", latestSpo2),
                detailUk = "Перевір якість дихання уві сні та провітрювання спальні.",
                detailEn = "Check sleep breathing quality and bedroom ventilation."
            )
        }

        if (hasActiveIllness) {
            score -= 25.0
            signals += ReadinessSignal(
                id = "active_illness",
                isWarning = true,
                titleUk = "Активна хвороба в журналі",
                titleEn = "Active illness logged",
                detailUk = "Пріоритет — сон, гідратація та пауза важких тренувань до одужання.",
                detailEn = "Prioritize sleep, hydration, and pause heavy training until recovered."
            )
        }

        var liveHrLatestBpm: Int? = null
        var liveHrRecentCalmBpm: Int? = null
        var liveHrBaselineBpm: Double? = null
        var liveHrUpdatedAt: Instant? = null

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
                val nowDisplay = liveHrLatestBpm ?: calmMedian
                when {
                    delta >= 14.0 -> {
                        score -= 18.0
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
                            titleUk = "Спокійний денний пульс ($calmMedian уд/хв)",
                            titleEn = "Calm daytime HR ($calmMedian bpm)",
                            detailUk = "Нижче твоєї денної норми ${baseline.roundToInt()} уд/хв — добрий рівень відновлення.",
                            detailEn = "Below your daytime norm (${baseline.roundToInt()} bpm) — solid autonomic recovery."
                        )
                    }
                    else -> {
                        score += (-delta * 0.5).coerceIn(-4.0, 4.0)
                        signals += ReadinessSignal(
                            id = "live_hr_normal",
                            isWarning = false,
                            titleUk = "Денний пульс у нормі ($calmMedian уд/хв)",
                            titleEn = "Daytime HR normal ($calmMedian bpm)",
                            detailUk = "Останній замір: $nowDisplay уд/хв (твоя денна норма ~${baseline.roundToInt()} уд/хв).",
                            detailEn = "Latest sample: $nowDisplay bpm (daytime norm ~${baseline.roundToInt()} bpm)."
                        )
                    }
                }
            }
        }

        if (latest == null && liveHrLatestBpm == null) {
            signals += ReadinessSignal(
                id = "no_vitals_yet",
                isWarning = false,
                titleUk = "Синхронізуй годинник або кільце",
                titleEn = "Sync watch or smart ring",
                detailUk = "Підтягни сон, RHR та SpO₂ з Health Connect, щоб бачити персональний індекс самопочуття.",
                detailEn = "Pull sleep, RHR, and SpO₂ from Health Connect to track your personal wellbeing index."
            )
        }

        val finalScore = score.roundToInt().coerceIn(5, 100)
        val status = when {
            finalScore >= 85 -> ReadinessStatus.PEAK
            finalScore >= 68 -> ReadinessStatus.GOOD
            finalScore >= 48 -> ReadinessStatus.MODERATE
            else -> ReadinessStatus.LOW
        }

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
            liveHrUpdatedAt = liveHrUpdatedAt
        )
    }
}
