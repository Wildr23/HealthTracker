package com.gymtracker.app.ui.insights

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.gymtracker.app.R
import com.gymtracker.app.data.db.ExerciseEntity
import com.gymtracker.app.data.prefs.ExerciseGoalConfig
import com.gymtracker.app.data.prefs.TrainingCycleConfig
import com.gymtracker.app.data.prefs.TrainingCycleFocus
import com.gymtracker.app.domain.MesocyclePhase
import com.gymtracker.app.domain.MesocycleState
import com.gymtracker.app.domain.PrEngine
import com.gymtracker.app.ui.common.localizedName
import com.gymtracker.app.ui.theme.LocalAppSemanticColors
import com.gymtracker.app.ui.theme.ObsidianCard
import java.time.LocalDate

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MesocyclePeriodizationCard(
    cycleConfig: TrainingCycleConfig,
    mesocycle: MesocycleState?,
    priorityExercise: ExerciseEntity?,
    priorityGoalConfig: ExerciseGoalConfig?,
    isUk: Boolean,
    onSaveCycleConfig: (TrainingCycleConfig) -> Unit,
    onEditPriorityGoal: (ExerciseEntity?) -> Unit
) {
    val semantic = LocalAppSemanticColors.current
    var showCycleDialog by rememberSaveable { mutableStateOf(false) }

    val phaseText = mesocycle?.let { meso ->
        stringResource(
            when (meso.phase) {
                MesocyclePhase.RAMP_UP -> R.string.insights_mesocycle_phase_ramp
                MesocyclePhase.ACCUMULATION -> R.string.insights_mesocycle_phase_acc
                MesocyclePhase.INTENSIFICATION -> R.string.insights_mesocycle_phase_int
                MesocyclePhase.DELOAD -> R.string.insights_mesocycle_phase_deload
            }
        )
    }

    ObsidianCard(
        onClick = { showCycleDialog = true },
        highlightedBorder = if (cycleConfig.enabled) MaterialTheme.colorScheme.primary.copy(alpha = 0.55f) else null,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Flag,
                    contentDescription = null,
                    tint = if (cycleConfig.enabled) semantic.statusCaution else MaterialTheme.colorScheme.primary
                )
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = if (cycleConfig.enabled && mesocycle != null && phaseText != null) {
                            stringResource(
                                R.string.insights_mesocycle_week_badge,
                                mesocycle.weekNumber,
                                mesocycle.totalWeeks,
                                phaseText
                            )
                        } else {
                            stringResource(R.string.insights_mesocycle_card_title)
                        },
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                    val subtitle = when {
                        cycleConfig.enabled && priorityExercise != null -> {
                            val unitKg = stringResource(R.string.unit_kg)
                            val goalPart = priorityGoalConfig?.let {
                                " → ${PrEngine.formatKg(it.targetWeightKg)} $unitKg"
                            }.orEmpty()
                            val deloadPart = if (mesocycle?.isAutoDeload == true) {
                                " • ${stringResource(R.string.insights_mesocycle_auto_deload)}"
                            } else ""
                            "★ ${priorityExercise.localizedName(isUk)}$goalPart$deloadPart"
                        }
                        cycleConfig.enabled -> stringResource(R.string.insights_mesocycle_active_sub)
                        else -> stringResource(R.string.insights_mesocycle_configure_hint)
                    }
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = stringResource(R.string.insights_mesocycle_card_title),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            OutlinedButton(
                onClick = { onEditPriorityGoal(priorityExercise) },
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 48.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Star,
                    contentDescription = null,
                    tint = semantic.statusCaution,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = stringResource(
                        if (priorityExercise != null) R.string.insights_mesocycle_edit_priority_goal
                        else R.string.insights_mesocycle_set_priority_goal
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }

    if (showCycleDialog) {
        var enabledDraft by rememberSaveable(cycleConfig.enabled) { mutableStateOf(cycleConfig.enabled) }
        var focusDraftName by rememberSaveable(cycleConfig.focus.name) { mutableStateOf(cycleConfig.focus.name) }
        var weeksDraft by rememberSaveable(cycleConfig.cycleWeeks) { mutableIntStateOf(cycleConfig.cycleWeeks) }
        var restartWeek1 by rememberSaveable(cycleConfig.enabled) { mutableStateOf(!cycleConfig.enabled) }
        val focusDraft = runCatching { TrainingCycleFocus.valueOf(focusDraftName) }
            .getOrDefault(TrainingCycleFocus.STRENGTH_PEAK)

        AlertDialog(
            onDismissRequest = { showCycleDialog = false },
            title = { Text(stringResource(R.string.insights_mesocycle_dialog_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = stringResource(R.string.insights_mesocycle_enable),
                            fontWeight = FontWeight.SemiBold
                        )
                        Switch(checked = enabledDraft, onCheckedChange = { enabledDraft = it })
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(
                            TrainingCycleFocus.STRENGTH_PEAK to R.string.insights_mesocycle_focus_strength,
                            TrainingCycleFocus.HYPERTROPHY to R.string.insights_mesocycle_focus_hypertrophy,
                            TrainingCycleFocus.RECOMP_CUT to R.string.insights_mesocycle_focus_recomp,
                            TrainingCycleFocus.GENERAL_FITNESS to R.string.insights_mesocycle_focus_fitness
                        ).forEach { (f, lblRes) ->
                            FilterChip(
                                selected = focusDraft == f,
                                onClick = { focusDraftName = f.name },
                                label = { Text(stringResource(lblRes), maxLines = 1) }
                            )
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(4, 6, 8).forEach { w ->
                            FilterChip(
                                selected = weeksDraft == w,
                                onClick = { weeksDraft = w },
                                label = { Text(stringResource(R.string.insights_mesocycle_weeks_fmt, w), maxLines = 1) }
                            )
                        }
                    }
                    if (enabledDraft) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = stringResource(R.string.insights_mesocycle_restart_week1),
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.weight(1f)
                            )
                            Switch(checked = restartWeek1, onCheckedChange = { restartWeek1 = it })
                        }
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    val startDate = if (restartWeek1 || cycleConfig.cycleStartDateIso.isNullOrBlank()) {
                        LocalDate.now().toString()
                    } else {
                        cycleConfig.cycleStartDateIso
                    }
                    onSaveCycleConfig(
                        cycleConfig.copy(
                            enabled = enabledDraft,
                            focus = focusDraft,
                            cycleStartDateIso = startDate,
                            cycleWeeks = weeksDraft
                        )
                    )
                    showCycleDialog = false
                }) {
                    Text(stringResource(R.string.action_save))
                }
            },
            dismissButton = {
                TextButton(onClick = { showCycleDialog = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }
}
