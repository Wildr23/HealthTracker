package com.gymtracker.app.ui.insights

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.automirrored.filled.TrendingUp
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.HorizontalRule
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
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
import com.gymtracker.app.domain.PrEngine
import com.gymtracker.app.domain.TrainingInsightsSnapshot
import com.gymtracker.app.domain.VolumeZoneStatus
import com.gymtracker.app.ui.components.labelRes
import com.gymtracker.app.ui.theme.LocalAppSemanticColors
import com.gymtracker.app.ui.theme.ObsidianCard
import java.util.Locale

@Composable
fun UnderTheHoodRawMetricsCard(
    snapshot: TrainingInsightsSnapshot,
    isUk: Boolean,
    onOpenExerciseDetail: (Long) -> Unit
) {
    val semantic = LocalAppSemanticColors.current
    var expanded by rememberSaveable { mutableStateOf(false) }

    val volumes = snapshot.muscleVolumes.filter { it.effectiveSets > 0.0 || it.mev > 0 }
    val prog = snapshot.progressing
    val plat = snapshot.plateaus
    val regr = snapshot.regressing

    ObsidianCard(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 48.dp)
                    .clickable { expanded = !expanded },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Build,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.insights_raw_hood_title),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = stringResource(R.string.insights_raw_hood_subtitle),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Icon(
                    imageVector = if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                    contentDescription = stringResource(R.string.insights_raw_hood_title)
                )
            }

            AnimatedVisibility(visible = expanded) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))

                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = stringResource(R.string.insights_volume_landmarks_title),
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = stringResource(R.string.insights_volume_plain_legend),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        volumes.forEach { mv ->
                            val zoneColor = when (mv.status) {
                                VolumeZoneStatus.BELOW_MEV -> MaterialTheme.colorScheme.onSurfaceVariant
                                VolumeZoneStatus.OPTIMAL_MAV -> semantic.statusGood
                                VolumeZoneStatus.APPROACHING_MRV -> semantic.statusCaution
                                VolumeZoneStatus.ABOVE_MRV -> semantic.statusAlert
                            }
                            val zoneLabel = when (mv.status) {
                                VolumeZoneStatus.BELOW_MEV -> stringResource(R.string.insights_vol_below_mev, mv.mev)
                                VolumeZoneStatus.OPTIMAL_MAV -> stringResource(R.string.insights_vol_optimal_mav, mv.mavLow, mv.mavHigh)
                                VolumeZoneStatus.APPROACHING_MRV -> stringResource(R.string.insights_vol_near_mrv, mv.mrv)
                                VolumeZoneStatus.ABOVE_MRV -> stringResource(R.string.insights_vol_above_mrv, mv.mrv)
                            }
                            val setsLabel = if (mv.effectiveSets % 1.0 == 0.0) {
                                "${mv.effectiveSets.toInt()}"
                            } else {
                                String.format(Locale.US, "%.1f", mv.effectiveSets)
                            }
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = stringResource(mv.group.labelRes()),
                                        style = MaterialTheme.typography.bodySmall,
                                        fontWeight = FontWeight.Medium
                                    )
                                    Text(
                                        text = "$setsLabel / ${mv.mavHigh} • $zoneLabel",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = zoneColor,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                                LinearProgressIndicator(
                                    progress = { (mv.effectiveSets.toFloat() / mv.mrv.coerceAtLeast(1).toFloat()).coerceIn(0f, 1f) },
                                    color = if (mv.status == VolumeZoneStatus.BELOW_MEV) MaterialTheme.colorScheme.primary else zoneColor,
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

                    if (prog.isNotEmpty() || plat.isNotEmpty() || regr.isNotEmpty()) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = stringResource(R.string.insights_progression_title),
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold
                            )
                            if (prog.isNotEmpty()) {
                                Text(
                                    text = stringResource(R.string.insights_growing_header),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = semantic.statusGood,
                                    fontWeight = FontWeight.Bold
                                )
                                prog.forEach { item ->
                                    RawTrendExerciseRow(
                                        name = if (isUk) item.nameUk else item.nameEn,
                                        badge = "+${String.format(Locale.US, "%.1f", item.deltaPercent)}%",
                                        sub = "${PrEngine.formatKg(item.latestE1rmKg)} ${stringResource(R.string.unit_kg)} e1RM",
                                        color = semantic.statusGood,
                                        icon = Icons.AutoMirrored.Filled.TrendingUp,
                                        onClick = { onOpenExerciseDetail(item.exerciseId) }
                                    )
                                }
                            }
                            if (plat.isNotEmpty()) {
                                Text(
                                    text = stringResource(R.string.insights_plateau_header),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = semantic.statusCaution,
                                    fontWeight = FontWeight.Bold
                                )
                                plat.forEach { item ->
                                    RawTrendExerciseRow(
                                        name = if (isUk) item.nameUk else item.nameEn,
                                        badge = stringResource(R.string.insights_sessions_short, item.sessionsCount),
                                        sub = "${PrEngine.formatKg(item.latestE1rmKg)} ${stringResource(R.string.unit_kg)} e1RM",
                                        color = semantic.statusCaution,
                                        icon = Icons.Default.HorizontalRule,
                                        onClick = { onOpenExerciseDetail(item.exerciseId) }
                                    )
                                }
                            }
                            if (regr.isNotEmpty()) {
                                Text(
                                    text = stringResource(R.string.insights_regressing_header),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = semantic.statusAlert,
                                    fontWeight = FontWeight.Bold
                                )
                                regr.forEach { item ->
                                    RawTrendExerciseRow(
                                        name = if (isUk) item.nameUk else item.nameEn,
                                        badge = "${String.format(Locale.US, "%.1f", item.deltaPercent)}%",
                                        sub = "${PrEngine.formatKg(item.latestE1rmKg)} ${stringResource(R.string.unit_kg)} e1RM",
                                        color = semantic.statusAlert,
                                        icon = Icons.Default.Warning,
                                        onClick = { onOpenExerciseDetail(item.exerciseId) }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RawTrendExerciseRow(
    name: String,
    badge: String,
    sub: String,
    color: Color,
    icon: ImageVector,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 48.dp)
            .clickable(onClick = onClick)
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(18.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = name,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = sub,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Surface(shape = RoundedCornerShape(8.dp), color = color.copy(alpha = 0.16f)) {
            Text(
                text = badge,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                color = color,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
            )
        }
    }
}
