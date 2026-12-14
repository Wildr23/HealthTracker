package com.gymtracker.app.ui.insights

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.gymtracker.app.R
import com.gymtracker.app.data.db.PeriodicReportEntity
import com.gymtracker.app.data.db.ReportPeriodType
import com.gymtracker.app.domain.ai.ReportPillar
import com.gymtracker.app.domain.ai.ReportSectionStatus
import com.gymtracker.app.domain.ai.StructuredAiParser
import com.gymtracker.app.ui.common.formatDateShort
import com.gymtracker.app.ui.theme.LocalAppSemanticColors
import com.gymtracker.app.ui.theme.ObsidianCard

@Composable
fun StructuredPeriodicReportControlsCard(
    selectedType: ReportPeriodType,
    isGenerating: Boolean,
    onGenerate: () -> Unit,
    onCancel: () -> Unit = {},
    onExportPdf: () -> Unit = {},
    onExportMd: () -> Unit = {}
) {
    val semantic = LocalAppSemanticColors.current

    ObsidianCard(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Default.AutoAwesome,
                    contentDescription = null,
                    tint = semantic.statusCaution
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "${stringResource(R.string.insights_reports_title)} • ${
                        stringResource(
                            if (selectedType == ReportPeriodType.WEEKLY) R.string.insights_report_tab_weekly
                            else R.string.insights_report_tab_monthly
                        )
                    }",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f)
                )
            }

            Button(
                onClick = onGenerate,
                enabled = !isGenerating,
                shape = RoundedCornerShape(20.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 48.dp)
            ) {
                if (isGenerating) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary
                    )
                } else {
                    Icon(
                        imageVector = Icons.Default.Refresh,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                }
                Spacer(Modifier.width(6.dp))
                Text(
                    text = stringResource(R.string.insights_report_generate_refresh),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = onExportPdf,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = 48.dp)
                ) {
                    Text(stringResource(R.string.insights_export_pdf_btn), maxLines = 1)
                }
                OutlinedButton(
                    onClick = onExportMd,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = 48.dp)
                ) {
                    Text(stringResource(R.string.insights_export_md_btn), maxLines = 1)
                }
            }

            if (isGenerating) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    LinearProgressIndicator(modifier = Modifier.weight(1f))
                    OutlinedButton(
                        onClick = onCancel,
                        shape = RoundedCornerShape(16.dp)
                    ) {
                        Text(stringResource(R.string.action_cancel), maxLines = 1)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PeriodicReportV2Card(
    report: PeriodicReportEntity,
    isUk: Boolean,
    initiallyExpanded: Boolean,
    onDelete: () -> Unit,
    onActionRoute: (String) -> Unit
) {
    val semantic = LocalAppSemanticColors.current
    var expanded by rememberSaveable(report.id) { mutableStateOf(initiallyExpanded) }
    var showDeleteConfirm by rememberSaveable(report.id) { mutableStateOf(false) }
    val parsed = remember(report.id, report.aiSummaryMarkdown, report.actionItemsJson, isUk) {
        StructuredAiParser.parsePeriodicReport(
            rawSummary = report.aiSummaryMarkdown,
            actionItemsJson = report.actionItemsJson,
            startDate = report.startDate,
            endDate = report.endDate,
            periodType = report.periodType,
            isUk = isUk
        )
    }
    val periodTitle = stringResource(
        if (report.periodType == ReportPeriodType.WEEKLY) R.string.insights_report_tab_weekly
        else R.string.insights_report_tab_monthly
    )

    if (showDeleteConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = { Text(stringResource(R.string.confirm_delete_report_title)) },
            text = { Text(stringResource(R.string.confirm_delete_report_body)) },
            confirmButton = {
                TextButton(onClick = {
                    showDeleteConfirm = false
                    onDelete()
                }) {
                    Text(
                        stringResource(R.string.action_delete),
                        color = MaterialTheme.colorScheme.error
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }

    ObsidianCard(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 48.dp)
                    .clickable { expanded = !expanded },
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = periodTitle,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = parsed.periodLabel.ifBlank {
                            "${formatDateShort(report.startDate)} → ${formatDateShort(report.endDate)}"
                        },
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                    val provenanceText = if (parsed.usedAi) {
                        stringResource(
                            R.string.insights_report_badge_ai,
                            parsed.modelUsed?.takeIf { it.isNotBlank() } ?: "Gemini"
                        )
                    } else if (!parsed.offlineReason.isNullOrBlank()) {
                        stringResource(R.string.insights_report_badge_offline_reason, parsed.offlineReason)
                    } else {
                        stringResource(R.string.insights_report_badge_offline)
                    }
                    val provenanceColor = if (parsed.usedAi) semantic.statusGood else semantic.statusCaution
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = provenanceColor.copy(alpha = 0.14f),
                        modifier = Modifier.padding(top = 3.dp)
                    ) {
                        Text(
                            text = provenanceText,
                            style = MaterialTheme.typography.labelSmall,
                            color = provenanceColor,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }
                IconButton(onClick = { showDeleteConfirm = true }) {
                    Icon(
                        imageVector = Icons.Default.Delete,
                        contentDescription = stringResource(R.string.action_delete)
                    )
                }
                Icon(
                    imageVector = if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                    contentDescription = periodTitle
                )
            }

            AnimatedVisibility(visible = expanded) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))

                    if (parsed.overallScoreLabel.isNotBlank()) {
                        Text(
                            text = parsed.overallScoreLabel,
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    if (parsed.executiveVerdict.isNotBlank()) {
                        Text(
                            text = parsed.executiveVerdict,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }

                    parsed.sections.forEach { sec ->
                        val statusColor = when (sec.status) {
                            ReportSectionStatus.GOOD -> semantic.statusGood
                            ReportSectionStatus.CAUTION -> semantic.statusCaution
                            ReportSectionStatus.ATTENTION -> semantic.statusAlert
                        }
                        val statusLabel = stringResource(
                            when (sec.status) {
                                ReportSectionStatus.GOOD -> R.string.report_status_good
                                ReportSectionStatus.CAUTION -> R.string.report_status_caution
                                ReportSectionStatus.ATTENTION -> R.string.report_status_attention
                            }
                        )
                        val pillarLabel = stringResource(
                            when (sec.pillar) {
                                ReportPillar.TRAINING -> R.string.report_pillar_training
                                ReportPillar.SLEEP_RECOVERY -> R.string.report_pillar_sleep_recovery
                                ReportPillar.STACK_ADHERENCE -> R.string.report_pillar_stack_adherence
                                ReportPillar.LABS_OPTIMIZATION -> R.string.report_pillar_labs_optimization
                            }
                        )
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = semantic.cardElevated,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = sec.headline.ifBlank { pillarLabel },
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.SemiBold,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Surface(
                                        shape = RoundedCornerShape(6.dp),
                                        color = statusColor.copy(alpha = 0.16f)
                                    ) {
                                        Text(
                                            text = statusLabel,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = statusColor,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                        )
                                    }
                                }
                                sec.bullets.forEach { b ->
                                    Text(
                                        text = "• $b",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }

                    if (parsed.actionPlan.isNotEmpty()) {
                        Text(
                            text = stringResource(R.string.insights_action_items_title),
                            style = MaterialTheme.typography.labelLarge,
                            color = semantic.statusGood,
                            fontWeight = FontWeight.Bold
                        )
                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            parsed.actionPlan.forEach { act ->
                                val routeBadge = stringResource(
                                    when (act.targetRoute.uppercase()) {
                                        "GYM_GOALS" -> R.string.insights_route_gym_goals
                                        "STACK" -> R.string.insights_route_stack
                                        "FOOD" -> R.string.insights_route_food
                                        "LABS" -> R.string.insights_route_labs
                                        "SLEEP" -> R.string.insights_route_sleep
                                        else -> R.string.insights_route_recovery
                                    }
                                )
                                AssistChip(
                                    onClick = { onActionRoute(act.targetRoute) },
                                    label = {
                                        Text(
                                            text = "${act.title} • $routeBadge",
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    },
                                    trailingIcon = {
                                        Icon(
                                            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                            contentDescription = routeBadge,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                )
                            }
                        }
                    }

                    parsed.disclaimer?.takeIf { it.isNotBlank() }?.let { disc ->
                        Text(
                            text = disc,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}
