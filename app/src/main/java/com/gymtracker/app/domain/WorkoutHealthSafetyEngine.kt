package com.gymtracker.app.domain

import com.gymtracker.app.data.db.BodyPainLogEntity
import com.gymtracker.app.data.db.BodyZone
import com.gymtracker.app.data.db.CalorieTier
import com.gymtracker.app.data.db.ExerciseEntity
import com.gymtracker.app.data.db.ExerciseType
import com.gymtracker.app.data.db.HealthEventEntity
import com.gymtracker.app.data.db.HealthEventType
import com.gymtracker.app.data.db.LabReportWithMarkers
import com.gymtracker.app.data.db.MedicalCaseEntity
import com.gymtracker.app.data.db.MedicalCaseStatus
import com.gymtracker.app.data.db.MedicalPrescriptionEntity
import com.gymtracker.app.data.db.Muscle
import java.time.Instant
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.math.min

enum class SafetyLevel {
    OK,
    CAUTION,
    AVOID
}

enum class HealthFlagKind {
    ACTIVE_INJURY,
    RECENT_INJURY_90D,
    ACTIVE_PAIN_72H,
    RECURRENT_PAIN_90D,
    PAST_NOTE_DISCOMFORT,
    ACTIVE_ILLNESS,
    POST_ILLNESS_BRIDGE,
    NSAID_PAIN_MASKING,
    FLUOROQUINOLONE_TENDON,
    BETA_BLOCKER_HR,
    CHRONIC_EMR_CASE,
    LOW_FERRITIN_ENDURANCE,
    ELEVATED_CRP_INFLAMMATION,
    LOW_READINESS_VITALS,
    HIGH_RESPIRATORY_RATE,
    POOR_RESTORATIVE_SLEEP,
    ELEVATED_SPO2_ODI3
}

data class ExerciseSafetyAssessment(
    val exerciseId: Long,
    val level: SafetyLevel,
    val loadMultiplier: Double = 1.0,
    val extraRestSec: Int = 0,
    val forceMinRir: Int? = null,
    val flags: List<HealthFlagKind> = emptyList(),
    val headlineUk: String? = null,
    val headlineEn: String? = null,
    val detailUk: String? = null,
    val detailEn: String? = null,
    val safeAlternatives: List<ExerciseEntity> = emptyList(),
    val anonymizedTags: List<String> = emptyList()
)

data class WorkoutHealthContext(
    val today: LocalDate,
    val now: Instant,
    val allPainLogs: List<BodyPainLogEntity> = emptyList(),
    val healthEvents: List<HealthEventEntity> = emptyList(),
    val injuredMuscles: Set<RecoveryMuscleGroup> = emptySet(),
    val prescriptions: List<MedicalPrescriptionEntity> = emptyList(),
    val medicalCases: List<MedicalCaseEntity> = emptyList(),
    val labReports: List<LabReportWithMarkers> = emptyList(),
    val readiness: DailyReadinessSnapshot? = null,
    val recentExerciseNotes: Map<Long, List<String>> = emptyMap(),
    val latestRespiratoryRate: Double? = null,
    val baselineRespiratoryRate: Double? = null,
    val latestSleepEfficiencyPct: Double? = null,
    val latestSleepRestorativePct: Double? = null,
    val latestSpo2Odi3: Double? = null
)

/**
 * Pure domain safety engine that aggregates injuries (active + 90d history), recurrent pain,
 * past workout exercise notes, illness + 7-day return bridge, EMR prescriptions/cases, blood labs,
 * and watch readiness into per-exercise safety overlays & Zero-PII anonymized flags.
 */
object WorkoutHealthSafetyEngine {

    private val DISCOMFORT_NOTE_KEYWORDS = listOf(
        "бол", "тягн", "хруст", "дискомфорт", "простріл", "ниє", "пече", "защем",
        "травм", "розтяг", "колін", "плеч", "поперек", "лікот", "зап'яст", "шия",
        "pain", "hurt", "pinch", "ache", "strain", "tweaked", "tight", "soreness", "injury"
    )

    private val NSAID_KEYWORDS = listOf(
        "ібупрофен", "нурофен", "диклофенак", "мелоксикам", "німесил", "німесулід",
        "кеторолак", "кетопрофен", "целекоксиб", "аркоксія", "еторикоксиб", "напроксен",
        "ibuprofen", "diclofenac", "meloxicam", "nimesulide", "ketorolac", "naproxen", "celecoxib"
    )

    private val FLUOROQUINOLONE_KEYWORDS = listOf(
        "ципрофлоксацин", "левофлоксацин", "моксифлоксацин", "офлоксацин", "норфлоксацин",
        "ciprofloxacin", "levofloxacin", "moxifloxacin", "ofloxacin", "norfloxacin"
    )

    private val BETA_BLOCKER_KEYWORDS = listOf(
        "бісопролол", "конкор", "метопролол", "небіволол", "небілет", "пропранолол", "карведилол",
        "bisoprolol", "metoprolol", "nebivolol", "propranolol", "carvedilol"
    )

    fun assessExercise(
        exercise: ExerciseEntity,
        allExercises: List<ExerciseEntity>,
        ctx: WorkoutHealthContext
    ): ExerciseSafetyAssessment {
        val exMuscles = setOf(exercise.primaryMuscle) + exercise.secondaryMuscles
        val primaryGroup = exercise.primaryMuscle.toRecoveryGroup()
        val flags = linkedSetOf<HealthFlagKind>()
        val anonTags = linkedSetOf<String>()
        val detailsUk = mutableListOf<String>()
        val detailsEn = mutableListOf<String>()

        var level = SafetyLevel.OK
        var loadMult = 1.0
        var extraRestSec = 0
        var minRir: Int? = null
        val affectedPainMuscles = mutableSetOf<Muscle>()

        fun escalate(newLevel: SafetyLevel) {
            if (newLevel.ordinal > level.ordinal) level = newLevel
        }

        fun capLoad(mult: Double) {
            loadMult = min(loadMult, mult)
        }

        fun requireRir(r: Int) {
            minRir = maxOf(minRir ?: 0, r)
        }

        // 1. Injured muscles marked in Muscle Recovery
        if (primaryGroup != null && primaryGroup in ctx.injuredMuscles) {
            flags += HealthFlagKind.ACTIVE_INJURY
            anonTags += "INJURED_MUSCLE:${primaryGroup.name}"
            escalate(SafetyLevel.AVOID)
            capLoad(0.70)
            requireRir(3)
            detailsUk += "Цільовий м'яз позначено як травмований — рекомендована заміна або легка реабілітація."
            detailsEn += "Target muscle is flagged as injured — swap exercise or keep rehab-only load."
        }

        // 2. Pain logs: active (72h) & recurrent (90d)
        val cutoff72h = ctx.now.minusSeconds(72 * 3600L)
        val cutoff90d = ctx.now.minusSeconds(90L * 86400L)
        val validPain = ctx.allPainLogs.filter { it.deletedAt == null && !it.loggedAt.isBefore(cutoff90d) }
        val activePain72h = validPain.filter { !it.loggedAt.isBefore(cutoff72h) && it.painLevel1To10 >= 4 }
        val hittingActivePain = activePain72h.filter { p -> p.bodyZone.affectedMuscles().any { it in exMuscles } }
        if (hittingActivePain.isNotEmpty()) {
            val worst = hittingActivePain.maxBy { it.painLevel1To10 }
            affectedPainMuscles += worst.bodyZone.affectedMuscles()
            flags += HealthFlagKind.ACTIVE_PAIN_72H
            anonTags += "ACTIVE_PAIN:${worst.bodyZone.name}:${worst.painLevel1To10}/10"
            if (worst.painLevel1To10 >= 6) {
                escalate(SafetyLevel.AVOID)
                capLoad(0.75)
                requireRir(3)
            } else {
                escalate(SafetyLevel.CAUTION)
                capLoad(0.85)
                requireRir(2)
            }
            detailsUk += "Активний біль (${worst.painLevel1To10}/10, ${EnumDisplayLabels.bodyZone(worst.bodyZone, isUk = true)}) — зменш вагу або заміни вправу."
            detailsEn += "Active pain (${worst.painLevel1To10}/10, ${EnumDisplayLabels.bodyZone(worst.bodyZone, isUk = false)}) — reduce load or swap exercise."
        }

        // Recurrent pain (>=2 logs in 90d in a zone affecting this exercise)
        val recurrentZones = validPain
            .groupBy { it.bodyZone }
            .filter { (zone, logs) -> logs.size >= 2 && zone.affectedMuscles().any { it in exMuscles } }
        if (recurrentZones.isNotEmpty() && HealthFlagKind.ACTIVE_PAIN_72H !in flags) {
            val topZone = recurrentZones.maxBy { it.value.size }.key
            affectedPainMuscles += topZone.affectedMuscles()
            flags += HealthFlagKind.RECURRENT_PAIN_90D
            anonTags += "RECURRENT_PAIN_90D:${topZone.name}"
            escalate(SafetyLevel.CAUTION)
            capLoad(0.92)
            requireRir(2)
            detailsUk += "Повторюваний дискомфорт за 90д (${EnumDisplayLabels.bodyZone(topZone, isUk = true)}) — додай підвідний сет, без відмови."
            detailsEn += "Recurrent 90d discomfort (${EnumDisplayLabels.bodyZone(topZone, isUk = false)}) — add extra warm-up set, avoid failure."
        }

        // 3. Unified illness/injury status across health_events + medical_cases
        val unifiedStatus = UnifiedHealthStatusProvider.evaluate(
            healthEvents = ctx.healthEvents,
            medicalCases = ctx.medicalCases,
            today = ctx.today
        )
        if (unifiedStatus.hasActiveIllness) {
            flags += HealthFlagKind.ACTIVE_ILLNESS
            anonTags += "ACTIVE_ILLNESS"
            escalate(SafetyLevel.AVOID)
            capLoad(0.75)
            requireRir(3)
            val titleHint = unifiedStatus.activeIllnessTitles.firstOrNull()?.let { " ($it)" } ?: ""
            detailsUk += "Активна хвороба$titleHint — легкий тонус або відпочинок."
            detailsEn += "Active illness$titleHint — light recovery movement or rest."
        } else if (unifiedStatus.recentResolvedIllnessDaysAgo != null) {
            val daysSinceEnd = unifiedStatus.recentResolvedIllnessDaysAgo
            flags += HealthFlagKind.POST_ILLNESS_BRIDGE
            anonTags += "POST_ILLNESS_BRIDGE_${daysSinceEnd}D"
            escalate(SafetyLevel.CAUTION)
            capLoad(0.85)
            requireRir(2)
            detailsUk += "Період відновлення після хвороби ($daysSinceEnd дн. тому) — помірне навантаження."
            detailsEn += "Post-illness return bridge ($daysSinceEnd d ago) — moderate load & volume."
        }

        val validEvents = ctx.healthEvents.filter { it.deletedAt == null }
        for (ev in validEvents) {
            when (ev.type) {
                HealthEventType.INJURY -> {
                    val isActive = ev.endDate == null || !ev.endDate.isBefore(ctx.today)
                    val daysSinceEnd = ev.endDate?.let { ChronoUnit.DAYS.between(it, ctx.today) } ?: 0L
                    val matchesExercise = eventTextMatchesMuscles("${ev.title} ${ev.symptoms.orEmpty()} ${ev.notes.orEmpty()}", exMuscles)
                    if (isActive && matchesExercise) {
                        flags += HealthFlagKind.ACTIVE_INJURY
                        anonTags += "ACTIVE_INJURY_EVENT"
                        escalate(SafetyLevel.AVOID)
                        capLoad(0.70)
                        requireRir(3)
                        detailsUk += "Активна травма (${ev.title}) — краще замінити вправу."
                        detailsEn += "Active injury (${ev.title}) — strongly consider swapping."
                    } else if (!isActive && daysSinceEnd in 1..90 && matchesExercise) {
                        flags += HealthFlagKind.RECENT_INJURY_90D
                        anonTags += "RECENT_INJURY_${daysSinceEnd}D_AGO"
                        escalate(SafetyLevel.CAUTION)
                        capLoad(0.90)
                        requireRir(2)
                        detailsUk += "Нещодавня травма ($daysSinceEnd дн. тому) — обережний крок ваги, RIR ≥ 2."
                        detailsEn += "Recent injury ($daysSinceEnd d ago) — conservative load jump, keep RIR >= 2."
                    }
                }
                HealthEventType.ILLNESS -> {
                    // Handled uniformly via UnifiedHealthStatusProvider above
                }
                HealthEventType.MEDICATION_COURSE -> Unit
            }
        }

        // 4. Past workout exercise notes (last 1-3 sessions)
        val pastNotes = ctx.recentExerciseNotes[exercise.id].orEmpty()
        val discomfortNote = pastNotes.firstOrNull { note ->
            val low = note.lowercase()
            DISCOMFORT_NOTE_KEYWORDS.any { it in low }
        }
        if (discomfortNote != null) {
            flags += HealthFlagKind.PAST_NOTE_DISCOMFORT
            anonTags += "PAST_EXERCISE_NOTE_DISCOMFORT"
            escalate(SafetyLevel.CAUTION)
            capLoad(0.95)
            requireRir(2)
            val snippet = discomfortNote.take(60)
            detailsUk += "Нотатка з минулого тренування: «$snippet» — перевір на розминці."
            detailsEn += "Past session note: \"$snippet\" — test carefully during warm-up."
        }

        // 5. Active EMR prescriptions & medication courses
        val activeMedTexts = buildList {
            ctx.prescriptions
                .filter { it.deletedAt == null && (it.endDate == null || !it.endDate.isBefore(ctx.today)) }
                .forEach { add("${it.medicationName} ${it.activeIngredient.orEmpty()}".lowercase()) }
            validEvents
                .filter { it.type == HealthEventType.MEDICATION_COURSE && (it.endDate == null || !it.endDate.isBefore(ctx.today)) }
                .forEach { add("${it.title} ${it.medications.orEmpty()}".lowercase()) }
        }
        if (activeMedTexts.any { med -> FLUOROQUINOLONE_KEYWORDS.any { it in med } }) {
            flags += HealthFlagKind.FLUOROQUINOLONE_TENDON
            anonTags += "MED_FLUOROQUINOLONE_TENDON_RISK"
            if (exercise.calorieTier != CalorieTier.TIER_3_ISOLATION) {
                escalate(SafetyLevel.AVOID)
                capLoad(0.70)
            } else {
                escalate(SafetyLevel.CAUTION)
                capLoad(0.80)
            }
            requireRir(3)
            detailsUk += "Фторхінолони: підвищений ризик для сухожиль — без важких/вибухових сетів!"
            detailsEn += "Fluoroquinolone antibiotic: elevated tendon risk — avoid heavy/explosive loading!"
        }
        if (activeMedTexts.any { med -> NSAID_KEYWORDS.any { it in med } }) {
            flags += HealthFlagKind.NSAID_PAIN_MASKING
            anonTags += "MED_NSAID_PAIN_MASKING"
            escalate(SafetyLevel.CAUTION)
            capLoad(0.90)
            requireRir(2)
            detailsUk += "НПЗЗ/знеболювальні притуплюють біль — без проходок і відмови!"
            detailsEn += "NSAID/analgesic active — pain signals masked, skip max attempts & failure!"
        }
        if (activeMedTexts.any { med -> BETA_BLOCKER_KEYWORDS.any { it in med } }) {
            flags += HealthFlagKind.BETA_BLOCKER_HR
            anonTags += "MED_BETA_BLOCKER_HR"
            detailsUk += "Бета-блокатор: пульс занижений — орієнтуйся на RPE/RIR."
            detailsEn += "Beta-blocker active: HR is blunted — pace sets by RPE/RIR."
        }

        // 6. Active/Chronic EMR cases
        val activeCases = ctx.medicalCases.filter {
            it.deletedAt == null && it.status in listOf(MedicalCaseStatus.ACTIVE, MedicalCaseStatus.CHRONIC)
        }
        for (mc in activeCases) {
            val text = "${mc.title} ${mc.summaryNotes.orEmpty()}"
            if (eventTextMatchesMuscles(text, exMuscles)) {
                flags += HealthFlagKind.CHRONIC_EMR_CASE
                anonTags += "EMR_CASE_OVERLAP"
                escalate(SafetyLevel.CAUTION)
                capLoad(0.92)
                requireRir(2)
                detailsUk += "Активний кейс у медкарті зачіпає цю зону — тримай техніку й контроль."
                detailsEn += "Active medical case overlaps this region — prioritize strict form & control."
                break
            }
        }

        // 7. Fresh blood labs (<= 90d): Ferritin/Hemoglobin & CRP
        val recentLab = ctx.labReports
            .filter { it.report.deletedAt == null && ChronoUnit.DAYS.between(it.report.reportDate, ctx.today) <= 90 }
            .maxByOrNull { it.report.reportDate }
        if (recentLab != null) {
            val markers = recentLab.markers.filter { it.deletedAt == null }
            val lowIron = markers.any { m ->
                (m.markerCode == "FERRITIN" && m.value < (m.athleteOptMin ?: 50.0)) ||
                    (m.markerCode == "HEMOGLOBIN" && m.value < (m.labRefMin ?: 135.0))
            }
            if (lowIron) {
                flags += HealthFlagKind.LOW_FERRITIN_ENDURANCE
                anonTags += "LAB_LOW_FERRITIN_OR_HB"
                extraRestSec += 30
                detailsUk += "Низький феритин/гемоглобін в аналізах — додай +30 с відпочинку."
                detailsEn += "Low ferritin/hemoglobin in recent labs — add +30s rest between sets."
            }
            val highCrp = markers.any { m ->
                (m.markerCode == "HS_CRP" || m.markerCode == "CRP") && m.value > (m.labRefMax ?: 5.0)
            }
            if (highCrp) {
                flags += HealthFlagKind.ELEVATED_CRP_INFLAMMATION
                anonTags += "LAB_ELEVATED_CRP"
                escalate(SafetyLevel.CAUTION)
                capLoad(0.90)
                requireRir(2)
                detailsUk += "Підвищений CRP (запалення) — помірна інтенсивність."
                detailsEn += "Elevated CRP inflammation marker — moderate session intensity."
            }
        }

        // 8. Readiness & Respiratory Rate
        val respRate = ctx.latestRespiratoryRate
        val respBase = ctx.baselineRespiratoryRate
        if (respRate != null && respBase != null && (respRate - respBase) >= 1.8) {
            flags += HealthFlagKind.HIGH_RESPIRATORY_RATE
            anonTags += "ELEVATED_RESP_RATE"
            escalate(SafetyLevel.CAUTION)
            capLoad(0.90)
            requireRir(2)
            detailsUk += "Підвищена частота дихання (+${String.format(java.util.Locale.US, "%.1f", respRate - respBase)}/хв) — ознака стресу/втоми."
            detailsEn += "Elevated respiratory rate (+${String.format(java.util.Locale.US, "%.1f", respRate - respBase)}/min) — early fatigue/illness sign."
        }
        val rScore = ctx.readiness?.score0To100
        val gymDecision = ctx.readiness?.gymDecision
        val isHeavyCompound = exercise.calorieTier == CalorieTier.TIER_1_LOWER_COMPOUND ||
            exercise.calorieTier == CalorieTier.TIER_2_UPPER_COMPOUND

        if (gymDecision == GymReadinessDecision.RED_RECOVERY || (rScore != null && rScore < 60 && level == SafetyLevel.OK)) {
            flags += HealthFlagKind.LOW_READINESS_VITALS
            anonTags += if (gymDecision != null) "READINESS_${gymDecision.name}" else "LOW_READINESS_$rScore"
            escalate(SafetyLevel.CAUTION)
            capLoad(if (gymDecision == GymReadinessDecision.RED_RECOVERY) 0.85 else 0.90)
            if (gymDecision == GymReadinessDecision.RED_RECOVERY) extraRestSec += 30
            requireRir(2)
            ctx.readiness?.gymDecisionRationaleUk?.let { detailsUk += it }
            ctx.readiness?.gymDecisionRationaleEn?.let { detailsEn += it }
        } else if (gymDecision == GymReadinessDecision.AMBER_AUTOREGULATE && isHeavyCompound && level == SafetyLevel.OK) {
            flags += HealthFlagKind.LOW_READINESS_VITALS
            anonTags += "READINESS_AMBER_AUTOREGULATE"
            escalate(SafetyLevel.CAUTION)
            capLoad(0.92)
            requireRir(1)
            ctx.readiness?.gymDecisionRationaleUk?.let { detailsUk += it }
            ctx.readiness?.gymDecisionRationaleEn?.let { detailsEn += it }
        }

        // 8b. Nocturnal SpO2 ODI-3 & sleep efficiency CNS caution for heavy compound lifts
        // (Estimated Deep/REM % alone never overrides a GREEN_PUSH direct-signal readiness verdict.)
        val effPct = ctx.latestSleepEfficiencyPct ?: ctx.readiness?.latestSleepEfficiencyPct
        val restPct = ctx.latestSleepRestorativePct ?: ctx.readiness?.latestSleepRestorativePct
        val odi3 = ctx.latestSpo2Odi3 ?: ctx.readiness?.latestSpo2Odi3
        if (isHeavyCompound && odi3 != null && odi3 >= 5.0) {
            flags += HealthFlagKind.ELEVATED_SPO2_ODI3
            anonTags += "ELEVATED_SPO2_ODI3"
            escalate(SafetyLevel.CAUTION)
            capLoad(0.95)
            extraRestSec += 30
            requireRir(2)
            detailsUk += "Підвищені нічні десатурації SpO₂ (ODI-3 ${String.format(java.util.Locale.US, "%.1f", odi3)}/год) — бережи ЦНС на важких базових (+30с відпочинку)."
            detailsEn += "Elevated overnight SpO₂ drops (ODI-3 ${String.format(java.util.Locale.US, "%.1f", odi3)}/h) — moderate CNS load on heavy compounds (+30s rest)."
        } else if (
            isHeavyCompound &&
            gymDecision != GymReadinessDecision.GREEN_PUSH &&
            ((effPct != null && effPct < 80.0) || (restPct != null && restPct < 30.0))
        ) {
            flags += HealthFlagKind.POOR_RESTORATIVE_SLEEP
            anonTags += "POOR_RESTORATIVE_SLEEP"
            escalate(SafetyLevel.CAUTION)
            capLoad(0.95)
            extraRestSec += 30
            requireRir(2)
            detailsUk += "Низьке відновлювальне вікно сну — залиш 2 RIR і +30с відпочинку на базовій вправі."
            detailsEn += "Lower restorative sleep share — keep 2 RIR and +30s rest on heavy compounds."
        }

        val alternatives = if (level != SafetyLevel.OK && exercise.type != ExerciseType.CARDIO) {
            findSafeAlternatives(exercise, allExercises, affectedPainMuscles, ctx.injuredMuscles)
        } else {
            emptyList()
        }

        val headlineUk = primaryHeadline(flags, isUk = true)
        val headlineEn = primaryHeadline(flags, isUk = false)

        return ExerciseSafetyAssessment(
            exerciseId = exercise.id,
            level = level,
            loadMultiplier = loadMult,
            extraRestSec = extraRestSec,
            forceMinRir = minRir,
            flags = flags.toList(),
            headlineUk = headlineUk,
            headlineEn = headlineEn,
            detailUk = detailsUk.take(2).joinToString(" ").takeIf { it.isNotBlank() },
            detailEn = detailsEn.take(2).joinToString(" ").takeIf { it.isNotBlank() },
            safeAlternatives = alternatives,
            anonymizedTags = anonTags.toList()
        )
    }

    private fun primaryHeadline(flags: Set<HealthFlagKind>, isUk: Boolean): String? {
        return when {
            HealthFlagKind.FLUOROQUINOLONE_TENDON in flags ->
                if (isUk) "Ризик сухожиль (антибіотик)" else "Tendon Risk (Antibiotic)"
            HealthFlagKind.ACTIVE_INJURY in flags ->
                if (isUk) "Активна травма — заміна" else "Active Injury — Swap"
            HealthFlagKind.ACTIVE_ILLNESS in flags ->
                if (isUk) "Активна хвороба" else "Active Illness"
            HealthFlagKind.ACTIVE_PAIN_72H in flags ->
                if (isUk) "Захист зони болю" else "Pain Zone Guard"
            HealthFlagKind.NSAID_PAIN_MASKING in flags ->
                if (isUk) "НПЗЗ: без відмови" else "NSAID: No Failure"
            HealthFlagKind.POST_ILLNESS_BRIDGE in flags ->
                if (isUk) "Повернення після хвороби" else "Post-Illness Bridge"
            HealthFlagKind.RECENT_INJURY_90D in flags || HealthFlagKind.RECURRENT_PAIN_90D in flags ->
                if (isUk) "Захист після травми" else "Post-Injury Guard"
            HealthFlagKind.PAST_NOTE_DISCOMFORT in flags ->
                if (isUk) "Був дискомфорт минулого разу" else "Prior Session Discomfort"
            HealthFlagKind.HIGH_RESPIRATORY_RATE in flags ->
                if (isUk) "Підвищене дихання" else "Elevated Resp. Rate"
            HealthFlagKind.ELEVATED_SPO2_ODI3 in flags ->
                if (isUk) "Нічна гіпоксія (ODI-3)" else "Overnight SpO₂ Drops"
            HealthFlagKind.POOR_RESTORATIVE_SLEEP in flags ->
                if (isUk) "Слабкий глибокий/REM сон" else "Low Restorative Sleep"
            HealthFlagKind.ELEVATED_CRP_INFLAMMATION in flags ->
                if (isUk) "Підвищений CRP" else "Elevated CRP"
            HealthFlagKind.LOW_FERRITIN_ENDURANCE in flags ->
                if (isUk) "+30с відпочинку (феритин)" else "+30s Rest (Ferritin)"
            else -> null
        }
    }

    private fun findSafeAlternatives(
        current: ExerciseEntity,
        allExercises: List<ExerciseEntity>,
        painMuscles: Set<Muscle>,
        injuredGroups: Set<RecoveryMuscleGroup>
    ): List<ExerciseEntity> {
        return allExercises
            .asSequence()
            .filter { cand ->
                cand.id != current.id &&
                    cand.deletedAt == null &&
                    !cand.isArchived &&
                    cand.type != ExerciseType.CARDIO &&
                    cand.primaryMuscle == current.primaryMuscle &&
                    cand.primaryMuscle !in painMuscles &&
                    cand.primaryMuscle.toRecoveryGroup() !in injuredGroups
            }
            .sortedByDescending { cand ->
                // Prefer safer isolation / machine alternatives over axial compounds when caution/avoid
                if (cand.calorieTier == CalorieTier.TIER_3_ISOLATION) 1 else 0
            }
            .take(2)
            .toList()
    }

    private fun eventTextMatchesMuscles(raw: String, muscles: Set<Muscle>): Boolean {
        val t = raw.lowercase()
        val matched = mutableSetOf<Muscle>()
        if (listOf("плеч", "shoulder", "дельт", "ротатор", "impingement").any { it in t }) {
            matched += listOf(Muscle.FRONT_DELTS, Muscle.SIDE_DELTS, Muscle.REAR_DELTS, Muscle.CHEST)
        }
        if (listOf("поперек", "спин", "гриж", "протруз", "lumbar", "lower back", "disc", "hernia").any { it in t }) {
            matched += listOf(Muscle.LOWER_BACK, Muscle.BACK, Muscle.GLUTES, Muscle.HAMSTRINGS)
        }
        if (listOf("колін", "меніск", "knee", "meniscus", "patella").any { it in t }) {
            matched += listOf(Muscle.QUADS, Muscle.HAMSTRINGS, Muscle.CALVES, Muscle.GLUTES)
        }
        if (listOf("лікот", "elbow", "епікондил", "epicondyl").any { it in t }) {
            matched += listOf(Muscle.BICEPS, Muscle.TRICEPS, Muscle.FOREARMS)
        }
        if (listOf("зап'яст", "кист", "wrist").any { it in t }) {
            matched += listOf(Muscle.FOREARMS, Muscle.BICEPS, Muscle.TRICEPS, Muscle.CHEST)
        }
        if (listOf("груд", "chest", "pec").any { it in t }) {
            matched += listOf(Muscle.CHEST)
        }
        return matched.any { it in muscles }
    }

    private fun zoneLabelUk(zone: BodyZone): String = when (zone) {
        BodyZone.LEFT_SHOULDER -> "ліве плече"
        BodyZone.RIGHT_SHOULDER -> "праве плече"
        BodyZone.LOWER_BACK -> "поперек"
        BodyZone.UPPER_BACK -> "верх спини"
        BodyZone.LEFT_KNEE -> "ліве коліно"
        BodyZone.RIGHT_KNEE -> "праве коліно"
        BodyZone.LEFT_ELBOW -> "лівий лікоть"
        BodyZone.RIGHT_ELBOW -> "правий лікоть"
        BodyZone.LEFT_WRIST -> "ліве зап'ястя"
        BodyZone.RIGHT_WRIST -> "праве зап'ястя"
        BodyZone.NECK -> "шия"
        BodyZone.LEFT_HIP -> "лівий таз"
        BodyZone.RIGHT_HIP -> "правий таз"
        BodyZone.CHEST -> "груди"
        BodyZone.ABS -> "прес"
    }
}
