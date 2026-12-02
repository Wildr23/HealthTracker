package com.gymtracker.app.ui.health.sleep

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.gymtracker.app.R
import com.gymtracker.app.domain.sleep.SleepStagesSource
import com.gymtracker.app.ui.theme.LocalAppSemanticColors
import com.gymtracker.app.ui.theme.ObsidianCard
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

@Composable
internal fun SleepSummaryCard(
    content: SleepNightContentUi,
    timeFormatter: DateTimeFormatter,
    zone: ZoneId,
    locale: Locale,
    onToggleComparison: (Boolean) -> Unit
) {
    val sem = LocalAppSemanticColors.current
    val bedTimeStr = Instant.ofEpochMilli(content.sleepStartEpochMs).atZone(zone).toLocalTime().format(timeFormatter)
    val wakeTimeStr = Instant.ofEpochMilli(content.sleepEndEpochMs).atZone(zone).toLocalTime().format(timeFormatter)
    val sourceLabel = when (content.source) {
        SleepStagesSource.NATIVE_HC -> stringResource(R.string.sleep_source_native)
        SleepStagesSource.ESTIMATED_HR_RR -> stringResource(R.string.sleep_source_est_hr_rr)
        SleepStagesSource.ESTIMATED_HR_ONLY -> stringResource(R.string.sleep_source_est_hr)
        SleepStagesSource.NONE -> stringResource(R.string.sleep_source_none)
    }

    ObsidianCard(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "$bedTimeStr – $wakeTimeStr",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)
                ) {
                    Text(
                        text = sourceLabel,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }

            Text(
                text = stringResource(
                    R.string.sleep_actual_vs_bed,
                    formatHmLocalized(content.actualSleepMin),
                    formatHmLocalized(content.timeInBedMin)
                ),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface
            )

            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = stringResource(R.string.sleep_efficiency_label, content.efficiencyPct.roundToInt()),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = stringResource(R.string.sleep_fragments_label, content.fragmentCount),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            if (content.sleepHrNadirPct != null && content.sleepHrNadirEpochMs != null) {
                val nadirPct = content.sleepHrNadirPct.coerceIn(0.0, 1.0)
                val nadirPctInt = (nadirPct * 100.0).roundToInt()
                val nadirTimeStr = Instant.ofEpochMilli(content.sleepHrNadirEpochMs)
                    .atZone(zone)
                    .toLocalTime()
                    .format(timeFormatter)
                val minBpmStr = content.sleepHrMinNight?.let { String.format(locale, "%.0f", it) } ?: "—"
                val (nadirColor, nadirTextRes) = when {
                    nadirPct <= 0.55 -> sem.statusGood to R.string.sleep_hr_nadir_early
                    nadirPct <= 0.72 -> sem.statusCaution to R.string.sleep_hr_nadir_moderate
                    else -> sem.statusAlert to R.string.sleep_hr_nadir_late
                }
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = nadirColor.copy(alpha = 0.14f)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(nadirColor)
                        )
                        Text(
                            text = stringResource(nadirTextRes, nadirTimeStr, nadirPctInt, minBpmStr),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Medium,
                            color = nadirColor
                        )
                    }
                }
            }

            if (content.bedtimeDeviationMin != null || content.wakeDeviationMin != null) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    content.bedtimeDeviationMin?.let { d ->
                        val sign = if (d >= 0) "+" else ""
                        Text(
                            text = stringResource(
                                R.string.sleep_regularity_bed,
                                stringResource(R.string.sleep_unit_min_signed, sign, d)
                            ),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    content.wakeDeviationMin?.let { d ->
                        val sign = if (d >= 0) "+" else ""
                        Text(
                            text = stringResource(
                                R.string.sleep_regularity_wake,
                                stringResource(R.string.sleep_unit_min_signed, sign, d)
                            ),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            SleepStageProportionBar(
                deepMin = content.deepMin,
                lightMin = content.lightMin,
                remMin = content.remMin,
                awakeMin = content.awakeMin
            )

            val totalSeg = (content.deepMin + content.lightMin + content.remMin + content.awakeMin).coerceAtLeast(1)
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                StageLegendItem(stringResource(R.string.sleep_stage_deep), content.deepMin, totalSeg, sem.sleepDeep, locale)
                StageLegendItem(stringResource(R.string.sleep_stage_light), content.lightMin, totalSeg, sem.sleepLight, locale)
                StageLegendItem(stringResource(R.string.sleep_stage_rem), content.remMin, totalSeg, sem.sleepRem, locale)
                StageLegendItem(stringResource(R.string.sleep_stage_awake), content.awakeMin, totalSeg, sem.sleepAwake, locale)
            }

            if (content.hasComparisonToggle) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(R.string.sleep_compare_toggle),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Switch(
                        checked = content.isShowingEstimatedComparison,
                        onCheckedChange = onToggleComparison
                    )
                }
            }
        }
    }
}

@Composable
private fun StageLegendItem(label: String, mins: Int, total: Int, color: Color, locale: Locale) {
    val pct = (mins * 100.0 / total).roundToInt()
    Column(horizontalAlignment = Alignment.Start, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Box(Modifier.size(8.dp).clip(CircleShape).background(color))
            Text(text = label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Text(
            text = String.format(locale, stringResource(R.string.sleep_stage_min_pct), mins, pct),
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold
        )
    }
}

@Composable
internal fun BreathingAndSpo2Card(content: SleepNightContentUi, locale: Locale) {
    val showCaution = (content.odi3 != null && content.odi3 >= 5.0) ||
        (content.spo2Min != null && content.spo2Min < 90.0)

    ObsidianCard(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                text = stringResource(R.string.sleep_breathing_title),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                MetricCell(
                    label = stringResource(R.string.sleep_spo2_median),
                    value = content.spo2Median?.let { String.format(locale, "%.1f%%", it) } ?: "—"
                )
                MetricCell(
                    label = stringResource(R.string.sleep_spo2_nadir),
                    value = content.spo2Min?.let { String.format(locale, "%.0f%%", it) } ?: "—"
                )
                MetricCell(
                    label = stringResource(R.string.sleep_spo2_below95),
                    value = content.spo2PctBelow95?.let { String.format(locale, "%.1f%%", it) } ?: "—"
                )
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                MetricCell(
                    label = stringResource(R.string.sleep_spo2_odi3),
                    value = content.odi3?.let { String.format(locale, stringResource(R.string.sleep_odi_per_hour), it) } ?: "—"
                )
                MetricCell(
                    label = stringResource(R.string.sleep_spo2_rem_desat),
                    value = content.desatRemCount?.toString() ?: "—"
                )
            }
            content.rrAvg?.let { avg ->
                val minRr = content.rrMin ?: avg
                val maxRr = content.rrMax ?: avg
                Text(
                    text = String.format(locale, stringResource(R.string.sleep_rr_summary_row), avg, minRr, maxRr),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                content.rrBaseline14d?.let { base ->
                    Text(
                        text = String.format(locale, stringResource(R.string.sleep_rr_baseline_delta), base),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            if (showCaution) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.5f)
                ) {
                    Text(
                        text = stringResource(R.string.sleep_spo2_non_diagnostic_note),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.padding(10.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun MetricCell(label: String, value: String) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(text = label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(text = value, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun RawInspectorCard(
    content: SleepNightContentUi,
    expanded: Boolean,
    locale: Locale,
    onToggleExpand: () -> Unit,
    onWriteClick: () -> Unit
) {
    val meta = content.inspectorMeta
    ObsidianCard(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 48.dp)
                    .clickable(onClick = onToggleExpand),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.sleep_inspector_title),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )
                Icon(
                    imageVector = if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                    contentDescription = stringResource(R.string.sleep_inspector_expand_cd)
                )
            }

            AnimatedVisibility(visible = expanded) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (meta != null) {
                        val hrInt = meta.hrInt?.let { String.format(locale, "%.1f", it) } ?: "—"
                        val rrInt = meta.rrInt?.let { String.format(locale, "%.1f", it) } ?: "—"
                        val spInt = meta.spInt?.let { String.format(locale, "%.1f", it) } ?: "—"
                        Text(
                            text = stringResource(
                                R.string.sleep_inspector_samples,
                                meta.hrN, hrInt,
                                meta.rrN, rrInt,
                                meta.spN, spInt
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = stringResource(
                                R.string.sleep_inspector_origin,
                                meta.pkg.ifBlank { "—" }
                            ),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            InspectorStatusChip(
                                if (meta.rrAct) stringResource(R.string.sleep_inspector_rr_active)
                                else stringResource(R.string.sleep_inspector_rr_skipped)
                            )
                            InspectorStatusChip(
                                if (meta.rrFix) stringResource(R.string.sleep_inspector_rr_fix_yes)
                                else stringResource(R.string.sleep_inspector_rr_fix_no)
                            )
                            InspectorStatusChip(
                                if (meta.spGap) stringResource(R.string.sleep_inspector_spo2_gap_yes)
                                else stringResource(R.string.sleep_inspector_spo2_gap_no)
                            )
                        }
                    }
                    OutlinedButton(
                        onClick = onWriteClick,
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 48.dp)
                    ) {
                        Text(stringResource(R.string.sleep_export_btn))
                    }
                }
            }
        }
    }
}

@Composable
private fun InspectorStatusChip(text: String) {
    val sem = LocalAppSemanticColors.current
    Surface(shape = RoundedCornerShape(8.dp), color = sem.cardElevated) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
        )
    }
}

@Composable
private fun formatHmLocalized(totalMinutes: Int): String =
    stringResource(R.string.sleep_duration_hm, totalMinutes / 60, totalMinutes % 60)
