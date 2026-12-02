package com.gymtracker.app.ui.gym.goals

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.gymtracker.app.R
import com.gymtracker.app.domain.ExerciseGoalProgress
import com.gymtracker.app.domain.PrEngine
import com.gymtracker.app.ui.theme.LocalAppSemanticColors

@Composable
fun ExerciseGoalInlineStrip(
    progress: ExerciseGoalProgress?,
    onEditGoal: () -> Unit,
    modifier: Modifier = Modifier
) {
    val semantic = LocalAppSemanticColors.current
    val unitKg = stringResource(R.string.unit_kg)

    if (progress == null) {
        Surface(
            onClick = onEditGoal,
            shape = RoundedCornerShape(12.dp),
            color = semantic.cardSurface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.6f)),
            modifier = modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 48.dp)
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Flag,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = stringResource(R.string.goals_inline_empty_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = stringResource(R.string.goals_inline_set),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Bold
                )
            }
        }
        return
    }

    val accent = semantic.statusGood
    Surface(
        onClick = onEditGoal,
        shape = RoundedCornerShape(12.dp),
        color = semantic.cardSurface,
        border = BorderStroke(1.dp, accent.copy(alpha = 0.55f)),
        modifier = modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 48.dp)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = if (progress.config.isPriorityLift) Icons.Default.Star else Icons.Default.Flag,
                    contentDescription = null,
                    tint = if (progress.config.isPriorityLift) semantic.statusCaution else accent,
                    modifier = Modifier.size(16.dp)
                )
                val curStr = progress.currentWeightKg?.let { PrEngine.formatKg(it) } ?: "—"
                val tgtStr = PrEngine.formatKg(progress.targetWeightKg)
                Text(
                    text = "$curStr → $tgtStr $unitKg (${progress.progressPercent}%)",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Icon(
                    imageVector = Icons.Default.Edit,
                    contentDescription = stringResource(R.string.goals_inline_edit),
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(16.dp)
                )
            }
            LinearProgressIndicator(
                progress = { progress.progressFraction },
                color = accent,
                trackColor = semantic.cardElevated,
                gapSize = 0.dp,
                drawStopIndicator = {},
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(RoundedCornerShape(3.dp))
            )
        }
    }
}

@Composable
fun ActiveExerciseGoalPill(
    progress: ExerciseGoalProgress,
    modifier: Modifier = Modifier
) {
    val semantic = LocalAppSemanticColors.current
    val accent = if (progress.isAchieved) semantic.statusGood else MaterialTheme.colorScheme.primary
    val targetStr = PrEngine.formatKg(progress.targetWeightKg)

    Surface(
        shape = RoundedCornerShape(10.dp),
        color = accent.copy(alpha = 0.14f),
        modifier = modifier
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(
                imageVector = if (progress.config.isPriorityLift) Icons.Default.Star else Icons.Default.Flag,
                contentDescription = null,
                tint = if (progress.config.isPriorityLift) semantic.statusCaution else accent,
                modifier = Modifier.size(13.dp)
            )
            Text(
                text = stringResource(R.string.goals_active_pill, targetStr, progress.progressPercent),
                style = MaterialTheme.typography.labelSmall,
                color = accent,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
