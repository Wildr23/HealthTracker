package com.gymtracker.app.domain

import com.gymtracker.app.data.db.DailyVitalsEntity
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
    RESTING_HR,
    HRV_MS,
    SPO2_PCT,
    WRIST_TEMP_C
}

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
    val latestHrvMs: Double?,
    val baselineHrv14d: Double?,
    val latestSpo2: Double?,
    val latestTempDeltaC: Double?,
    val signals: List<ReadinessSignal>
) {
    fun describeActiveInputs(isUk: Boolean): String {
        val parts = buildList {
            if (latestSleepMinutes != null) add(if (isUk) "Сон" else "Sleep")
            if (latestRhr != null) add(if (isUk) "ЧСС спокою" else "Resting HR")
            if (latestSpo2 != null) add("SpO₂")
            if (latestHrvMs != null) add("HRV")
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
        hasActiveIllness: Boolean = false
    ): DailyReadinessSnapshot {
        val sorted = vitalsAsc.filter { it.deletedAt == null }.sortedBy { it.date }
        val latest = sorted.lastOrNull()
        val latestSleep = sorted.lastOrNull { it.sleepMinutes != null }?.sleepMinutes
        val latestRhr = sorted.lastOrNull { it.restingHr != null }?.restingHr
        val latestHrv = sorted.lastOrNull { it.hrvMs != null }?.hrvMs
        val latestSpo2 = sorted.lastOrNull { it.spo2Avg != null }?.spo2Avg
        val latestTemp = sorted.lastOrNull { it.wristTempDeltaC != null }?.wristTempDeltaC

        val last7Sleep = sorted.takeLast(7).mapNotNull { it.sleepMinutes }
        val avgSleep7d = if (last7Sleep.isNotEmpty()) last7Sleep.average().roundToInt() else null

        val priorWindow = if (sorted.size > 1) sorted.dropLast(1).takeLast(14) else emptyList()
        val baselineRhr = priorWindow.mapNotNull { it.restingHr?.toDouble() }.takeIf { it.size >= 3 }?.average()
        val baselineHrv = priorWindow.mapNotNull { it.hrvMs }.takeIf { it.size >= 3 }?.average()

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

        if (latestHrv != null && baselineHrv != null && baselineHrv > 0.0) {
            val ratio = latestHrv / baselineHrv
            if (ratio <= 0.80) {
                score -= 16.0
                signals += ReadinessSignal(
                    id = "hrv_drop",
                    isWarning = true,
                    titleUk = "Просадка HRV (${latestHrv.roundToInt()} мс vs ${baselineHrv.roundToInt()})",
                    titleEn = "Low HRV (${latestHrv.roundToInt()} ms vs ${baselineHrv.roundToInt()})",
                    detailUk = "Вегетативна система не відновилась на 100% — зменш інтенсивність або зроби легке кардіо.",
                    detailEn = "Autonomic recovery is suppressed — consider lighter volume or active recovery."
                )
            } else if (ratio >= 1.10) {
                score += 6.0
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

        if (latest == null) {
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
            latestHrvMs = latestHrv,
            baselineHrv14d = baselineHrv,
            latestSpo2 = latestSpo2,
            latestTempDeltaC = latestTemp,
            signals = signals
        )
    }
}
