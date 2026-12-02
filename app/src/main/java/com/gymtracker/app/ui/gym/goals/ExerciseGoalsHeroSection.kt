package com.gymtracker.app.ui.gym.goals

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.gymtracker.app.R
import com.gymtracker.app.data.db.ExerciseEntity
import com.gymtracker.app.domain.ExerciseGoalProgress
import com.gymtracker.app.domain.PrEngine
import com.gymtracker.app.ui.common.formatDateShort
import com.gymtracker.app.ui.common.localizedName
import com.gymtracker.app.ui.theme.LocalAppSemanticColors
import com.gymtracker.app.ui.theme.ObsidianCard
import java.time.LocalDate
import java.util.Locale

data class ExerciseGoalCardUi(
    val exercise: ExerciseEntity,
    val progress: ExerciseGoalProgress,
    val currentMaxWeightKg: Double? = null
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MyGoalsHeroSection(
    goals: List<ExerciseGoalCardUi>,
    isUk: Boolean,
    onAddGoal: () -> Unit,
    onEditGoal: (ExerciseGoalCardUi) -> Unit,
    modifier: Modifier = Modifier
) {
    val semantic = LocalAppSemanticColors.current

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Flag,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp)
                )
                Text(
                    text = stringResource(R.string.goals_hero_title),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
            }
            TextButton(
                onClick = onAddGoal,
                modifier = Modifier.defaultMinSize(minHeight = 48.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Add,
                    contentDescription = stringResource(R.string.goals_add_btn),
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(4.dp))
                Text(stringResource(R.string.goals_add_btn), maxLines = 1)
            }
        }

        if (goals.isEmpty()) {
            ObsidianCard(
                onClick = onAddGoal,
                highlightedBorder = MaterialTheme.colorScheme.primary.copy(alpha = 0.4f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Flag,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(24.dp)
                    )
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = stringResource(R.string.goals_empty_title),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = stringResource(R.string.goals_empty_subtitle),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Icon(
                        imageVector = Icons.Default.Add,
                        contentDescription = stringResource(R.string.goals_add_btn),
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
            }
        } else if (goals.size == 1) {
            ExerciseGoalCard(
                item = goals.first(),
                isUk = isUk,
                onClick = { onEditGoal(goals.first()) },
                modifier = Modifier.fillMaxWidth()
            )
        } else {
            LazyRow(
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(end = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(goals, key = { it.exercise.id }) { goalItem ->
                    ExerciseGoalCard(
                        item = goalItem,
                        isUk = isUk,
                        onClick = { onEditGoal(goalItem) },
                        modifier = Modifier.width(276.dp)
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ExerciseGoalCard(
    item: ExerciseGoalCardUi,
    isUk: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val semantic = LocalAppSemanticColors.current
    val prog = item.progress
    val unitKg = stringResource(R.string.unit_kg)
    val accent = when {
        prog.isAchieved -> semantic.statusGood
        prog.config.isPriorityLift -> semantic.statusCaution
        else -> MaterialTheme.colorScheme.primary
    }

    ObsidianCard(
        onClick = onClick,
        highlightedBorder = if (prog.config.isPriorityLift || prog.isAchieved) accent.copy(alpha = 0.6f) else null,
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = item.exercise.localizedName(isUk),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                if (prog.config.isPriorityLift) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = semantic.statusCaution.copy(alpha = 0.16f)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Star,
                                contentDescription = stringResource(R.string.goals_priority_badge),
                                tint = semantic.statusCaution,
                                modifier = Modifier.size(12.dp)
                            )
                            Text(
                                text = stringResource(R.string.goals_priority_badge),
                                style = MaterialTheme.typography.labelSmall,
                                color = semantic.statusCaution,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1
                            )
                        }
                    }
                }
            }

            // Prominent Current -> Target row
            val curText = prog.currentWeightKg?.let { "${formatGoalKg1Decimal(it)} $unitKg" } ?: "—"
            val tgtText = "${formatGoalKg1Decimal(prog.targetWeightKg)} $unitKg"
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column {
                    Text(
                        text = "$curText → $tgtText",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = stringResource(R.string.goals_current_e1rm_label),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Text(
                    text = "${prog.progressPercent}%",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = accent
                )
            }

            LinearProgressIndicator(
                progress = { prog.progressFraction },
                color = if (prog.isAchieved) semantic.statusGood else MaterialTheme.colorScheme.primary,
                trackColor = semantic.cardElevated,
                gapSize = 0.dp,
                drawStopIndicator = {},
                modifier = Modifier
                    .fillMaxWidth()
                    .height(8.dp)
                    .clip(RoundedCornerShape(4.dp))
            )

            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = (if (prog.isAchieved) semantic.statusGood else MaterialTheme.colorScheme.primary).copy(alpha = 0.14f)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        if (prog.isAchieved) {
                            Icon(
                                imageVector = Icons.Default.CheckCircle,
                                contentDescription = null,
                                tint = semantic.statusGood,
                                modifier = Modifier.size(13.dp)
                            )
                        }
                        Text(
                            text = if (prog.isAchieved) {
                                stringResource(R.string.goals_achieved_badge)
                            } else {
                                stringResource(R.string.goals_to_go_kg, formatGoalKg1Decimal(prog.remainingKg))
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = if (prog.isAchieved) semantic.statusGood else MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1
                        )
                    }
                }

                prog.config.targetDateEpochDay?.let { epochDay ->
                    val targetDate = LocalDate.ofEpochDay(epochDay)
                    val dateColor = if (prog.isOverdue) semantic.statusAlert else MaterialTheme.colorScheme.onSurfaceVariant
                    val pacePart = when {
                        prog.isAchieved -> ""
                        prog.isOverdue -> " • ${stringResource(R.string.goals_overdue_label)}"
                        prog.requiredKgPerWeek != null -> " • ${
                            stringResource(
                                R.string.goals_pace_per_week,
                                String.format(Locale.US, "%.1f", prog.requiredKgPerWeek)
                            )
                        }"
                        else -> ""
                    }
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = semantic.cardElevated
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.CalendarMonth,
                                contentDescription = null,
                                tint = dateColor,
                                modifier = Modifier.size(12.dp)
                            )
                            Text(
                                text = "${formatDateShort(targetDate)}$pacePart",
                                style = MaterialTheme.typography.labelSmall,
                                color = dateColor,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun formatGoalKg1Decimal(kg: Double): String {
    val rounded = kotlin.math.round(kg * 10.0) / 10.0
    return if (rounded % 1.0 == 0.0) {
        String.format(Locale.US, "%.0f", rounded)
    } else {
        String.format(Locale.US, "%.1f", rounded)
    }
}
