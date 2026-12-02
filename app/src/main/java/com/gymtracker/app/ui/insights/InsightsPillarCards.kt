package com.gymtracker.app.ui.insights

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.FitnessCenter
import androidx.compose.material.icons.filled.Insights
import androidx.compose.material.icons.filled.LockClock
import androidx.compose.material.icons.filled.Medication
import androidx.compose.material.icons.filled.NightsStay
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.gymtracker.app.R
import com.gymtracker.app.domain.CorrelationDirection
import com.gymtracker.app.domain.GymReadinessDecision
import com.gymtracker.app.domain.HabitConnectionComparison
import com.gymtracker.app.domain.IngredientTag
import com.gymtracker.app.domain.MesocyclePhase
import com.gymtracker.app.domain.PrEngine
import com.gymtracker.app.domain.holistic.HolisticHealthSnapshot
import com.gymtracker.app.domain.holistic.PlainVolumeStatus
import com.gymtracker.app.ui.components.labelRes
import com.gymtracker.app.ui.theme.LocalAppSemanticColors
import com.gymtracker.app.ui.theme.ObsidianCard
import java.util.Locale
import kotlin.math.roundToInt

@Composable
fun InsightsPillarStatusSection(
    holistic: HolisticHealthSnapshot,
    isUk: Boolean,
    onOpenGymGoals: () -> Unit,
    onOpenSleepDetail: () -> Unit,
    onOpenLabs: () -> Unit
) {
    val semantic = LocalAppSemanticColors.current

    // 1. Gym Pillar
    val isDeloadPhase = holistic.training.mesocycle?.let { it.enabled && it.phase == MesocyclePhase.DELOAD } == true
    val overreached = holistic.training.muscleVolumes.filter { it.plainStatus == PlainVolumeStatus.OVERREACHED }
    val underTarget = holistic.training.muscleVolumes.filter { it.plainStatus == PlainVolumeStatus.UNDER_TARGET && it.mev > 0 }
    val gymColor = when {
        overreached.isNotEmpty() || (!isDeloadPhase && holistic.training.regressing.isNotEmpty()) -> semantic.statusAlert
        !isDeloadPhase && (holistic.training.workoutCount == 0 || holistic.training.plateaus.isNotEmpty()) -> semantic.statusCaution
        else -> semantic.statusGood
    }
    val gymSentence = buildGymPlainSentence(holistic, overreached, underTarget, isDeloadPhase, isUk)

    // 2. Sleep & Body Pillar
    val sv = holistic.sleepVitals
    val lateNadir = (sv.avgSleepHrNadirPct ?: sv.latestSleepHrNadirPct ?: 0.0) > 0.72
    val sleepColor = when {
        sv.gymDecision == GymReadinessDecision.RED_RECOVERY || (sv.sleepDebt3dMinutes ?: 0) >= 180 -> semantic.statusAlert
        sv.gymDecision == GymReadinessDecision.AMBER_AUTOREGULATE || lateNadir || sv.avgSleepMinutes == null -> semantic.statusCaution
        else -> semantic.statusGood
    }
    val sleepSentence = buildSleepBodyPlainSentence(holistic, isUk)

    // 3. Stack & Labs Pillar
    val outOfOpt = holistic.labsMedical.outOfOptimumCount
    val adh = holistic.stack.overallAdherencePercent
    val stackLabsColor = when {
        outOfOpt >= 3 || holistic.stack.lateCaffeineNightsCount >= 3 || (adh != null && adh < 60) -> semantic.statusAlert
        outOfOpt > 0 || holistic.stack.lateCaffeineNightsCount > 0 || (adh != null && adh < 80) -> semantic.statusCaution
        else -> semantic.statusGood
    }
    val stackLabsSentence = buildStackLabsPlainSentence(holistic, isUk)

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        PillarStatusCard(
            title = stringResource(R.string.insights_pillar_gym),
            sentence = gymSentence,
            statusColor = gymColor,
            icon = Icons.Default.FitnessCenter,
            onClick = onOpenGymGoals
        )
        PillarStatusCard(
            title = stringResource(R.string.insights_pillar_sleep_body),
            sentence = sleepSentence,
            statusColor = sleepColor,
            icon = Icons.Default.NightsStay,
            onClick = onOpenSleepDetail
        )
        PillarStatusCard(
            title = stringResource(R.string.insights_pillar_stack_labs),
            sentence = stackLabsSentence,
            statusColor = stackLabsColor,
            icon = Icons.Default.Medication,
            onClick = onOpenLabs
        )
    }
}

@Composable
private fun PillarStatusCard(
    title: String,
    sentence: String,
    statusColor: Color,
    icon: ImageVector,
    onClick: () -> Unit
) {
    ObsidianCard(
        onClick = onClick,
        highlightedBorder = statusColor.copy(alpha = 0.45f),
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 48.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(10.dp)
                    .clip(CircleShape)
                    .background(statusColor)
            )
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = statusColor,
                modifier = Modifier.size(18.dp)
            )
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = sentence,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Icon(
                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = title,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

@Composable
private fun buildGymPlainSentence(
    holistic: HolisticHealthSnapshot,
    overreached: List<com.gymtracker.app.domain.holistic.HolisticMuscleVolume>,
    underTarget: List<com.gymtracker.app.domain.holistic.HolisticMuscleVolume>,
    isDeloadPhase: Boolean,
    isUk: Boolean
): String {
    val t = holistic.training
    val parts = buildList {
        if (overreached.isNotEmpty()) {
            val first = overreached.first()
            val lbl = stringResource(first.group.labelRes())
            add(
                if (isUk) "$lbl: високий обсяг (${first.effectiveSets.roundToInt()} сет.)"
                else "$lbl volume high (${first.effectiveSets.roundToInt()} sets)"
            )
        } else if (!isDeloadPhase && underTarget.isNotEmpty() && t.workoutCount > 0) {
            val first = underTarget.first()
            val lbl = stringResource(first.group.labelRes())
            add(if (isUk) "$lbl нижче цілі" else "$lbl under target")
        } else {
            add(
                if (isUk) "${t.workoutCount} трен. • ${t.totalWorkSets} сетів"
                else "${t.workoutCount} workouts • ${t.totalWorkSets} work sets"
            )
        }
        t.progressing.firstOrNull()?.let { p ->
            val name = if (isUk) p.nameUk else p.nameEn
            add("$name +${String.format(Locale.US, "%.1f", p.deltaPercent)}%")
        } ?: t.recentPrs.firstOrNull()?.let { pr ->
            val name = if (isUk) pr.nameUk else pr.nameEn
            add("PR: $name ${PrEngine.formatKg(pr.bestE1rmKg)} ${stringResource(R.string.unit_kg)}")
        }
    }
    return parts.joinToString(" • ")
}

@Composable
private fun buildSleepBodyPlainSentence(
    holistic: HolisticHealthSnapshot,
    isUk: Boolean
): String {
    val sv = holistic.sleepVitals
    val bc = holistic.bodyComp
    val parts = buildList {
        sv.avgSleepMinutes?.let { mins ->
            add(stringResource(R.string.sleep_duration_hm, mins / 60, mins % 60))
        }
        sv.avgSleepEfficiencyPct?.let { eff ->
            add(if (isUk) "ефект. ${eff.roundToInt()}%" else "${eff.roundToInt()}% eff.")
        }
        sv.avgSleepHrNadirPct?.let { nadir ->
            val pct = (nadir * 100.0).roundToInt()
            add(
                when {
                    nadir <= 0.55 -> if (isUk) "ранній спад ЧСС ($pct%)" else "early HR drop ($pct%)"
                    nadir <= 0.72 -> if (isUk) "спад ЧСС $pct%" else "HR drop $pct%"
                    else -> if (isUk) "пізній спад ЧСС ($pct%)" else "late HR drop ($pct%)"
                }
            )
        } ?: sv.sleepDebt3dMinutes?.takeIf { it > 0 }?.let { debt ->
            add(if (isUk) "борг 3д: $debt хв" else "3d debt: ${debt}m")
        }
        bc.latestWeightKg?.let { w ->
            val delta = bc.weightDelta30dKg?.let { String.format(Locale.US, " (%+.1f)", it) }.orEmpty()
            add("${String.format(Locale.US, "%.1f", w)} ${stringResource(R.string.unit_kg)}$delta")
        }
    }
    return if (parts.isEmpty()) {
        if (isUk) "Синхронізуй Health Connect або ваги Xiaomi"
        else "Sync Health Connect or Xiaomi Scale to populate"
    } else {
        parts.joinToString(" • ")
    }
}

@Composable
private fun buildStackLabsPlainSentence(
    holistic: HolisticHealthSnapshot,
    isUk: Boolean
): String {
    val stack = holistic.stack
    val outOfOpt = holistic.labsMedical.outOfOptimumCount
    val parts = buildList {
        listOf(
            IngredientTag.CREATINE to (if (isUk) "Креатин" else "Creatine"),
            IngredientTag.PROTEIN to (if (isUk) "Протеїн" else "Protein"),
            IngredientTag.VITAMIN_D3 to "D3"
        ).forEach { (tag, label) ->
            stack.stapleByTag[tag]?.let { st ->
                add("$label ${st.adherencePercent}%")
            }
        }
        if (isEmpty() && stack.overallAdherencePercent != null) {
            add(if (isUk) "Стек ${stack.overallAdherencePercent}%" else "Stack ${stack.overallAdherencePercent}%")
        }
        if (holistic.labsMedical.markers.isNotEmpty()) {
            add(
                if (outOfOpt == 0) {
                    if (isUk) "аналізи в оптимумі" else "labs optimal"
                } else {
                    if (isUk) "$outOfOpt маркер. поза оптимумом" else "$outOfOpt lab marker(s) to watch"
                }
            )
        } else if (isEmpty()) {
            add(if (isUk) "Додай стек або аналізи крові" else "Add stack items or blood labs")
        }
    }
    return parts.joinToString(" • ")
}

@Composable
fun HabitConnectionsCard(
    connections: List<HabitConnectionComparison>,
    isUk: Boolean
) {
    val semantic = LocalAppSemanticColors.current

    ObsidianCard(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Default.Insights,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = stringResource(R.string.insights_habits_title),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
            }

            if (connections.isEmpty()) {
                Text(
                    text = stringResource(R.string.insights_habits_empty),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                connections.forEach { item ->
                    val accent = when {
                        !item.isUnlocked -> MaterialTheme.colorScheme.onSurfaceVariant
                        item.direction == CorrelationDirection.POSITIVE -> semantic.statusGood
                        item.direction == CorrelationDirection.NEGATIVE -> semantic.statusAlert
                        else -> MaterialTheme.colorScheme.primary
                    }
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = semantic.cardElevated,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                if (!item.isUnlocked) {
                                    Icon(
                                        imageVector = Icons.Default.LockClock,
                                        contentDescription = null,
                                        tint = accent,
                                        modifier = Modifier.size(15.dp)
                                    )
                                }
                                Text(
                                    text = if (isUk) item.titleUk else item.titleEn,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.weight(1f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (!item.isUnlocked) {
                                    Text(
                                        text = stringResource(
                                            R.string.insights_habits_progress_chip,
                                            item.pairedSamplesCount.coerceAtMost(item.requiredSamples),
                                            item.requiredSamples
                                        ),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                            Text(
                                text = if (isUk) item.summaryUk else item.summaryEn,
                                style = MaterialTheme.typography.bodySmall,
                                color = if (item.isUnlocked) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            if (!item.isUnlocked) {
                                val frac = (item.pairedSamplesCount.toFloat() / item.requiredSamples.coerceAtLeast(1).toFloat())
                                    .coerceIn(0f, 1f)
                                LinearProgressIndicator(
                                    progress = { frac },
                                    color = MaterialTheme.colorScheme.primary,
                                    trackColor = semantic.hairlineBorder,
                                    gapSize = 0.dp,
                                    drawStopIndicator = {},
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(4.dp)
                                        .clip(RoundedCornerShape(2.dp))
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
