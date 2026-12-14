package com.gymtracker.app.domain

import com.gymtracker.app.data.db.HealthEventEntity
import com.gymtracker.app.data.db.HealthEventType
import com.gymtracker.app.data.db.MedicalCaseEntity
import com.gymtracker.app.data.db.MedicalCaseStatus
import java.time.LocalDate
import java.time.temporal.ChronoUnit

enum class UnifiedEpisodeKind {
    ILLNESS,
    INJURY,
    MEDICAL_CASE
}

data class UnifiedEpisode(
    val key: String,
    val title: String,
    val kind: UnifiedEpisodeKind,
    val startDate: LocalDate,
    val endDate: LocalDate?,
    val isActive: Boolean,
    val medicalCaseId: Long? = null,
    val healthEventId: Long? = null,
    val notes: String? = null
)

data class HealthTimelineAnnotation(
    val date: LocalDate,
    val endDate: LocalDate?,
    val label: String,
    val kind: UnifiedEpisodeKind
)

data class UnifiedHealthStatus(
    val episodes: List<UnifiedEpisode>,
    val activeEpisodes: List<UnifiedEpisode>,
    val hasActiveIllness: Boolean,
    val activeIllnessTitles: List<String>,
    val activeInjuryTitles: List<String>,
    val recentResolvedIllnessDaysAgo: Long?
)

/**
 * Single source of truth unifying illness/injury status across `medical_cases` and `health_events`.
 *
 * Linked `(health_events.medicalCaseId == medical_cases.id)` rows are merged into a single
 * [UnifiedEpisode] so marking yourself sick and later attaching a doctor's visit never creates
 * duplicate active illnesses across the app.
 */
object UnifiedHealthStatusProvider {

    private val INJURY_KEYWORDS = listOf(
        "травм", "розтяг", "розрив", "забій", "перелом", "вивих", "тендин", "бурсит", "менiск", "меніск", "грижа",
        "injury", "sprain", "strain", "tear", "fracture", "tendon", "bursitis", "meniscus", "hernia", "impingement",
        "плеч", "колін", "поперек", "лікот", "зап'яст", "shoulder", "knee", "back", "elbow", "wrist", "hip"
    )

    fun evaluate(
        healthEvents: List<HealthEventEntity>,
        medicalCases: List<MedicalCaseEntity>,
        today: LocalDate = LocalDate.now()
    ): UnifiedHealthStatus {
        val cleanEvents = healthEvents.filter { it.deletedAt == null }
        val cleanCases = medicalCases.filter { it.deletedAt == null }
        val eventByCaseId = cleanEvents
            .filter { it.medicalCaseId != null }
            .associateBy { it.medicalCaseId!! }

        val episodes = mutableListOf<UnifiedEpisode>()
        val consumedEventIds = mutableSetOf<Long>()

        for (mc in cleanCases) {
            val linkedEv = eventByCaseId[mc.id]
            if (linkedEv != null) consumedEventIds += linkedEv.id

            val isActive = mc.status == MedicalCaseStatus.ACTIVE &&
                (mc.endDate == null || !mc.endDate.isBefore(today)) &&
                (linkedEv == null || linkedEv.endDate == null || !linkedEv.endDate.isBefore(today))

            val kind = when {
                linkedEv?.type == HealthEventType.INJURY -> UnifiedEpisodeKind.INJURY
                linkedEv?.type == HealthEventType.ILLNESS -> UnifiedEpisodeKind.ILLNESS
                looksLikeInjury("${mc.title} ${mc.summaryNotes.orEmpty()}") -> UnifiedEpisodeKind.INJURY
                else -> UnifiedEpisodeKind.ILLNESS
            }

            episodes += UnifiedEpisode(
                key = "case_${mc.id}",
                title = mc.title,
                kind = kind,
                startDate = minOf(mc.startDate, linkedEv?.startDate ?: mc.startDate),
                endDate = mc.endDate ?: linkedEv?.endDate,
                isActive = isActive,
                medicalCaseId = mc.id,
                healthEventId = linkedEv?.id,
                notes = mc.summaryNotes ?: linkedEv?.notes ?: linkedEv?.symptoms
            )
        }

        for (ev in cleanEvents) {
            if (ev.id in consumedEventIds) continue
            val isActive = ev.endDate == null || !ev.endDate.isBefore(today)
            val kind = when (ev.type) {
                HealthEventType.INJURY -> UnifiedEpisodeKind.INJURY
                HealthEventType.ILLNESS -> UnifiedEpisodeKind.ILLNESS
                HealthEventType.MEDICATION_COURSE -> UnifiedEpisodeKind.MEDICAL_CASE
            }
            episodes += UnifiedEpisode(
                key = "event_${ev.id}",
                title = ev.title,
                kind = kind,
                startDate = ev.startDate,
                endDate = ev.endDate,
                isActive = isActive,
                medicalCaseId = ev.medicalCaseId,
                healthEventId = ev.id,
                notes = ev.notes ?: ev.symptoms
            )
        }

        val sorted = episodes.sortedByDescending { it.startDate }
        val active = sorted.filter { it.isActive }
        val activeIllnesses = active.filter { it.kind == UnifiedEpisodeKind.ILLNESS }
        val activeInjuries = active.filter { it.kind == UnifiedEpisodeKind.INJURY }

        val recentResolvedIllnessDays = sorted
            .filter { !it.isActive && it.kind == UnifiedEpisodeKind.ILLNESS && it.endDate != null }
            .mapNotNull { ep ->
                val d = ChronoUnit.DAYS.between(ep.endDate!!, today)
                if (d in 1..7) d else null
            }
            .minOrNull()

        return UnifiedHealthStatus(
            episodes = sorted,
            activeEpisodes = active,
            hasActiveIllness = activeIllnesses.isNotEmpty(),
            activeIllnessTitles = activeIllnesses.map { it.title },
            activeInjuryTitles = activeInjuries.map { it.title },
            recentResolvedIllnessDaysAgo = recentResolvedIllnessDays
        )
    }

    fun hasActiveIllness(
        healthEvents: List<HealthEventEntity>,
        medicalCases: List<MedicalCaseEntity> = emptyList(),
        today: LocalDate = LocalDate.now()
    ): Boolean = evaluate(healthEvents, medicalCases, today).hasActiveIllness

    fun timelineAnnotations(
        healthEvents: List<HealthEventEntity>,
        medicalCases: List<MedicalCaseEntity>,
        today: LocalDate = LocalDate.now()
    ): List<HealthTimelineAnnotation> = evaluate(healthEvents, medicalCases, today).episodes.map { ep ->
        HealthTimelineAnnotation(
            date = ep.startDate,
            endDate = ep.endDate,
            label = ep.title,
            kind = ep.kind
        )
    }

    private fun looksLikeInjury(text: String): Boolean {
        val low = text.lowercase()
        return INJURY_KEYWORDS.any { low.contains(it) }
    }
}
