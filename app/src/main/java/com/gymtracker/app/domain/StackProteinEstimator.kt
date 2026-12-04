package com.gymtracker.app.domain

import com.gymtracker.app.data.db.SupplementCategory
import com.gymtracker.app.data.db.SupplementItemEntity
import com.gymtracker.app.data.db.SupplementLogEntity
import com.gymtracker.app.data.db.SupplementUnit
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.roundToInt

data class StackProteinEntry(
    val supplementLogId: Long,
    val supplementId: Long,
    val nameEn: String,
    val nameUk: String,
    val dose: Double,
    val unit: SupplementUnit,
    val proteinG: Double,
    val estimatedKcal: Double,
    val takenAt: Instant
)

data class StackProteinContribution(
    val proteinG: Double = 0.0,
    val estimatedKcal: Double = 0.0,
    val entries: List<StackProteinEntry> = emptyList()
)

/**
 * Pure-Kotlin estimator that computes protein grams and estimated calories from logged
 * Stack protein supplements (e.g. Whey Protein, Egg Albumin, Casein, Isolate) for a
 * specific logical waking day without duplicating rows into `food_logs`.
 */
object StackProteinEstimator {

    const val DEFAULT_PROTEIN_G_PER_SCOOP: Double = 24.0
    const val DEFAULT_KCAL_PER_SCOOP: Double = 120.0
    const val POWDER_PROTEIN_RATIO: Double = 0.80
    const val POWDER_KCAL_PER_G: Double = 4.0
    const val KCAL_PER_G_PROTEIN_FALLBACK: Double = 4.5

    private val PROTEIN_NAME_KEYWORDS = listOf(
        "protein", "whey", "casein", "albumin", "isolate", "hydrolysate", "egg white",
        "протеїн", "білок", "альбумін", "казеїн", "ізолят", "сироватк"
    )

    private val EXPLICIT_PROTEIN_G_REGEX = Regex(
        """(\d+(?:[.,]\d+)?)\s*(?:g|г)\s*(?:protein|протеїн|білк)""",
        RegexOption.IGNORE_CASE
    )

    fun isProteinSupplement(item: SupplementItemEntity): Boolean {
        if (item.deletedAt != null) return false
        if (item.category == SupplementCategory.PROTEIN) return true
        val combined = "${item.nameEn} ${item.nameUk}".lowercase()
        return PROTEIN_NAME_KEYWORDS.any { combined.contains(it) }
    }

    /**
     * Estimates `(proteinG, estimatedKcal)` for a single supplement intake log.
     * Returns `null` if the supplement is not a protein source or dose <= 0.
     */
    fun estimateLogContribution(
        item: SupplementItemEntity,
        log: SupplementLogEntity
    ): Pair<Double, Double>? {
        if (!isProteinSupplement(item)) return null
        if (log.deletedAt != null || log.dose <= 0.0 || !log.dose.isFinite()) return null

        // If notes explicitly specify protein grams per serving (e.g. "24g protein"), honor it
        val explicitPerServing = item.notes?.let { notes ->
            EXPLICIT_PROTEIN_G_REGEX.find(notes)?.groupValues?.getOrNull(1)
                ?.replace(',', '.')
                ?.toDoubleOrNull()
        }
        if (explicitPerServing != null && explicitPerServing > 0.0) {
            val servings = if (item.defaultDose > 0.0) log.dose / item.defaultDose else log.dose
            val protein = round1(explicitPerServing * servings)
            val kcal = round1(protein * KCAL_PER_G_PROTEIN_FALLBACK)
            return protein to kcal
        }

        val (proteinRaw, kcalRaw) = when (item.unit) {
            SupplementUnit.SCOOP -> {
                (log.dose * DEFAULT_PROTEIN_G_PER_SCOOP) to (log.dose * DEFAULT_KCAL_PER_SCOOP)
            }
            SupplementUnit.G -> {
                val protein = log.dose * POWDER_PROTEIN_RATIO
                val kcal = log.dose * POWDER_KCAL_PER_G
                protein to kcal
            }
            SupplementUnit.ML -> {
                // Ready-to-drink protein shake (~10g protein per 100ml)
                val protein = log.dose * 0.10
                val kcal = protein * KCAL_PER_G_PROTEIN_FALLBACK
                protein to kcal
            }
            SupplementUnit.CAPSULE -> {
                // Amino/collagen/egg-albumin capsules (~1g protein per capsule)
                val protein = log.dose * 1.0
                val kcal = protein * 4.0
                protein to kcal
            }
            SupplementUnit.MG -> {
                val protein = (log.dose / 1000.0) * POWDER_PROTEIN_RATIO
                val kcal = protein * 4.0
                protein to kcal
            }
            SupplementUnit.MCG, SupplementUnit.IU -> return null
        }

        val protein = round1(proteinRaw.coerceAtLeast(0.0))
        val kcal = round1(kcalRaw.coerceAtLeast(0.0))
        if (protein <= 0.0) return null
        return protein to kcal
    }

    /**
     * Computes deduplicated [StackProteinContribution] for [logicalDate] using the
     * half-open waking-day window `[04:00, next 04:00)` from [StackDayClock].
     */
    fun computeForLogicalDate(
        logicalDate: LocalDate,
        items: List<SupplementItemEntity>,
        logs: List<SupplementLogEntity>,
        zoneId: ZoneId = ZoneId.systemDefault(),
        cutoffHour: Int = StackDayClock.DEFAULT_CUTOFF_HOUR
    ): StackProteinContribution {
        val (windowStart, windowEnd) = StackDayClock.windowForLogicalDate(logicalDate, zoneId, cutoffHour)
        val itemById = items.filter { it.deletedAt == null }.associateBy { it.id }

        val entries = logs
            .asSequence()
            .filter { it.deletedAt == null }
            .filter { !it.takenAt.isBefore(windowStart) && it.takenAt.isBefore(windowEnd) }
            .distinctBy { log ->
                // Guard against accidental duplicate log objects in memory (id > 0) or duplicate remoteId
                if (log.id > 0L) "id:${log.id}" else "rid:${log.remoteId}"
            }
            .sortedBy { it.takenAt }
            .mapNotNull { log ->
                val item = itemById[log.supplementId] ?: return@mapNotNull null
                val (proteinG, kcal) = estimateLogContribution(item, log) ?: return@mapNotNull null
                StackProteinEntry(
                    supplementLogId = log.id,
                    supplementId = item.id,
                    nameEn = item.nameEn,
                    nameUk = item.nameUk,
                    dose = log.dose,
                    unit = item.unit,
                    proteinG = proteinG,
                    estimatedKcal = kcal,
                    takenAt = log.takenAt
                )
            }
            .toList()

        return StackProteinContribution(
            proteinG = round1(entries.sumOf { it.proteinG }),
            estimatedKcal = round1(entries.sumOf { it.estimatedKcal }),
            entries = entries
        )
    }

    private fun round1(v: Double): Double = (v * 10.0).roundToInt() / 10.0
}
