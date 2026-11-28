package com.gymtracker.app.ui.insights

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.TrendingUp
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.HorizontalRule
import androidx.compose.material.icons.filled.Insights
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gymtracker.app.R
import com.gymtracker.app.data.db.PeriodicReportEntity
import com.gymtracker.app.data.db.ReportPeriodType
import com.gymtracker.app.domain.CorrelationDirection
import com.gymtracker.app.domain.CorrelationInsight
import com.gymtracker.app.domain.CorrelationKind
import com.gymtracker.app.domain.PrEngine
import com.gymtracker.app.domain.VolumeZoneStatus
import com.gymtracker.app.ui.common.formatDateShort
import com.gymtracker.app.ui.common.isUkrainianLocale
import com.gymtracker.app.ui.components.labelRes
import com.gymtracker.app.ui.theme.CardElevated
import com.gymtracker.app.ui.theme.CoralEnergy
import com.gymtracker.app.ui.theme.ElectricBlue
import com.gymtracker.app.ui.theme.EmeraldRest
import com.gymtracker.app.ui.theme.GoldPr
import com.gymtracker.app.ui.theme.LocalAppSemanticColors
import com.gymtracker.app.ui.theme.ObsidianCard
import kotlinx.serialization.json.Json
import java.util.Locale
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun InsightsScreen(
    onOpenExerciseDetail: (Long) -> Unit = {},
    onOpenSettings: () -> Unit = {},
    viewModel: InsightsViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val isUk = isUkrainianLocale()
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(state.statusMessage) {
        state.statusMessage?.let { msg ->
            snackbarHostState.showSnackbar(msg)
            viewModel.clearStatusMessage()
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // 1. Period Filter + Top Summary KPIs
            item {
                val snap = state.snapshot
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf(
                                7 to R.string.insights_period_7d,
                                30 to R.string.insights_period_30d
                            ).forEach { (days, labelRes) ->
                                FilterChip(
                                    selected = state.selectedPeriodDays == days,
                                    onClick = { viewModel.setPeriodDays(days) },
                                    label = { Text(stringResource(labelRes), maxLines = 1) }
                                )
                            }
                        }
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = (if (state.hasGeminiKey) EmeraldRest else ElectricBlue).copy(alpha = 0.14f),
                            onClick = onOpenSettings
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    if (state.hasGeminiKey) Icons.Default.AutoAwesome else Icons.Default.Settings,
                                    contentDescription = null,
                                    tint = if (state.hasGeminiKey) EmeraldRest else ElectricBlue,
                                    modifier = Modifier.size(14.dp)
                                )
                                Text(
                                    text = stringResource(
                                        if (state.hasGeminiKey) R.string.insights_ai_ready_chip
                                        else R.string.insights_ai_setup_chip
                                    ),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (state.hasGeminiKey) EmeraldRest else ElectricBlue,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1
                                )
                            }
                        }
                    }

                    if (snap != null) {
                        val tons = String.format(Locale.US, "%.1f", snap.totalTonnageKg / 1000.0)
                        ObsidianCard(modifier = Modifier.fillMaxWidth()) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(14.dp),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                KpiCol(stringResource(R.string.insights_kpi_workouts), "${snap.workoutCount}")
                                KpiCol(stringResource(R.string.insights_kpi_sets), "${snap.totalWorkSets}")
                                KpiCol(stringResource(R.string.insights_kpi_tonnage), "$tons t")
                                KpiCol(stringResource(R.string.insights_kpi_readiness), "${state.recovery?.overallReadinessPercent ?: 100}%")
                            }
                        }
                    }
                }
            }

            // 2. Pre-Workout AI / Offline Briefing
            item {
                ObsidianCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.Psychology, contentDescription = null, tint = GoldPr)
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = stringResource(R.string.insights_briefing_title),
                                style = MaterialTheme.typography.titleMedium,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        if (state.routineDays.isNotEmpty()) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                state.routineDays.forEach { d ->
                                    FilterChip(
                                        selected = state.selectedRoutineDayId == d.day.id,
                                        onClick = { viewModel.selectRoutineDay(d.day.id) },
                                        label = { Text(d.day.name, maxLines = 1) }
                                    )
                                }
                            }
                        }
                        Button(
                            onClick = { viewModel.generatePreWorkoutBriefing(isUk) },
                            enabled = !state.isGeneratingBriefing,
                            shape = RoundedCornerShape(22.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            if (state.isGeneratingBriefing) {
                                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = Color.White)
                                Spacer(Modifier.width(8.dp))
                            }
                            Text(stringResource(R.string.insights_briefing_btn))
                        }

                        state.briefing?.let { br ->
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = CardElevated,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = br.readinessTag,
                                            style = MaterialTheme.typography.labelLarge,
                                            color = EmeraldRest,
                                            fontWeight = FontWeight.Bold
                                        )
                                        Text(
                                            text = if (br.usedAi) "Gemini AI" else "Offline",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = if (br.usedAi) GoldPr else ElectricBlue
                                        )
                                    }
                                    Text(
                                        text = br.summaryMarkdown.replace("**", ""),
                                        style = MaterialTheme.typography.bodyMedium
                                    )
                                    br.actionBullets.forEach { bullet ->
                                        Text(
                                            text = "• $bullet",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // 3. Muscle Volume vs MEV / MAV / MRV
            item {
                val volumes = state.snapshot?.muscleVolumes.orEmpty().filter { it.effectiveSets > 0.0 || it.mev > 0 }
                ObsidianCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.insights_volume_landmarks_title),
                            style = MaterialTheme.typography.titleMedium
                        )
                        if (volumes.isEmpty()) {
                            Text("—", style = MaterialTheme.typography.bodyMedium)
                        } else {
                            volumes.forEach { mv ->
                                val zoneColor = when (mv.status) {
                                    VolumeZoneStatus.BELOW_MEV -> MaterialTheme.colorScheme.onSurfaceVariant
                                    VolumeZoneStatus.OPTIMAL_MAV -> EmeraldRest
                                    VolumeZoneStatus.APPROACHING_MRV -> GoldPr
                                    VolumeZoneStatus.ABOVE_MRV -> CoralEnergy
                                }
                                val zoneLabel = when (mv.status) {
                                    VolumeZoneStatus.BELOW_MEV -> "< MEV (${mv.mev})"
                                    VolumeZoneStatus.OPTIMAL_MAV -> "MAV (${mv.mavLow}–${mv.mavHigh})"
                                    VolumeZoneStatus.APPROACHING_MRV -> "Near MRV (${mv.mrv})"
                                    VolumeZoneStatus.ABOVE_MRV -> "> MRV (${mv.mrv})"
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
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.Medium
                                        )
                                        Text(
                                            text = "$setsLabel / ${mv.mavHigh} • $zoneLabel",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = zoneColor,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    }
                                    LinearProgressIndicator(
                                        progress = { (mv.effectiveSets.toFloat() / mv.mrv.coerceAtLeast(1).toFloat()).coerceIn(0f, 1f) },
                                        color = if (mv.status == VolumeZoneStatus.BELOW_MEV) ElectricBlue else zoneColor,
                                        trackColor = LocalAppSemanticColors.current.cardElevated,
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
                    }
                }
            }

            // 4. Progression & Plateau Detector
            item {
                val snap = state.snapshot
                val prog = snap?.progressing.orEmpty()
                val plat = snap?.plateaus.orEmpty()
                val regr = snap?.regressing.orEmpty()

                ObsidianCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.insights_progression_title),
                            style = MaterialTheme.typography.titleMedium
                        )
                        if (prog.isEmpty() && plat.isEmpty() && regr.isEmpty()) {
                            Text(
                                text = stringResource(R.string.insights_progression_empty),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        } else {
                            if (prog.isNotEmpty()) {
                                Text(
                                    text = stringResource(R.string.insights_growing_header),
                                    style = MaterialTheme.typography.labelLarge,
                                    color = EmeraldRest,
                                    fontWeight = FontWeight.Bold
                                )
                                prog.forEach { item ->
                                    TrendExerciseRow(
                                        name = if (isUk) item.nameUk else item.nameEn,
                                        badge = "+${String.format(Locale.US, "%.1f", item.deltaPercent)}%",
                                        sub = "${PrEngine.formatKg(item.latestE1rmKg)} ${stringResource(R.string.unit_kg)} e1RM",
                                        color = EmeraldRest,
                                        icon = Icons.AutoMirrored.Filled.TrendingUp,
                                        onClick = { onOpenExerciseDetail(item.exerciseId) }
                                    )
                                }
                            }
                            if (plat.isNotEmpty()) {
                                Text(
                                    text = stringResource(R.string.insights_plateau_header),
                                    style = MaterialTheme.typography.labelLarge,
                                    color = GoldPr,
                                    fontWeight = FontWeight.Bold
                                )
                                plat.forEach { item ->
                                    TrendExerciseRow(
                                        name = if (isUk) item.nameUk else item.nameEn,
                                        badge = "${item.sessionsCount} sess.",
                                        sub = "${PrEngine.formatKg(item.latestE1rmKg)} ${stringResource(R.string.unit_kg)} e1RM",
                                        color = GoldPr,
                                        icon = Icons.Default.HorizontalRule,
                                        onClick = { onOpenExerciseDetail(item.exerciseId) }
                                    )
                                }
                            }
                            if (regr.isNotEmpty()) {
                                Text(
                                    text = stringResource(R.string.insights_regressing_header),
                                    style = MaterialTheme.typography.labelLarge,
                                    color = CoralEnergy,
                                    fontWeight = FontWeight.Bold
                                )
                                regr.forEach { item ->
                                    TrendExerciseRow(
                                        name = if (isUk) item.nameUk else item.nameEn,
                                        badge = "${String.format(Locale.US, "%.1f", item.deltaPercent)}%",
                                        sub = "${PrEngine.formatKg(item.latestE1rmKg)} ${stringResource(R.string.unit_kg)} e1RM",
                                        color = CoralEnergy,
                                        icon = Icons.Default.Warning,
                                        onClick = { onOpenExerciseDetail(item.exerciseId) }
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // 5. Cross-Module Correlations
            item {
                val corrs = state.snapshot?.correlations.orEmpty()
                ObsidianCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.Insights, contentDescription = null, tint = ElectricBlue)
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = stringResource(R.string.insights_correlations_title),
                                style = MaterialTheme.typography.titleMedium
                            )
                        }
                        if (corrs.isEmpty()) {
                            Text(
                                text = stringResource(R.string.insights_correlations_empty),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        } else {
                            corrs.forEach { corr ->
                                CorrelationCardRow(corr = corr, isUk = isUk)
                            }
                        }
                    }
                }
            }

            // 6. Periodic Reports (Weekly / Monthly)
            item {
                ObsidianCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.AutoAwesome, contentDescription = null, tint = GoldPr)
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = stringResource(R.string.insights_reports_title),
                                style = MaterialTheme.typography.titleMedium,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Button(
                                onClick = { viewModel.generatePeriodicReport(ReportPeriodType.WEEKLY, isUk) },
                                enabled = !state.isGeneratingReport,
                                shape = RoundedCornerShape(20.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Text(stringResource(R.string.insights_generate_weekly), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            OutlinedButton(
                                onClick = { viewModel.generatePeriodicReport(ReportPeriodType.MONTHLY, isUk) },
                                enabled = !state.isGeneratingReport,
                                shape = RoundedCornerShape(20.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Text(stringResource(R.string.insights_generate_monthly), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                        val chooserTitle = stringResource(R.string.export_share_chooser)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedButton(
                                onClick = { viewModel.exportDoctorCoachReport(30, isPdf = true, isUk = isUk, chooserTitle = chooserTitle) },
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Default.PictureAsPdf, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("PDF 30d", maxLines = 1)
                            }
                            OutlinedButton(
                                onClick = { viewModel.exportDoctorCoachReport(90, isPdf = true, isUk = isUk, chooserTitle = chooserTitle) },
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Default.PictureAsPdf, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("PDF 90d", maxLines = 1)
                            }
                        }
                        if (state.isGeneratingReport) {
                            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                        }
                    }
                }
            }

            items(state.reports, key = { it.id }) { report ->
                PeriodicReportCard(
                    report = report,
                    isUk = isUk,
                    onDelete = { viewModel.deleteReport(report.id) }
                )
            }
        }
    }
}

@Composable
private fun KpiCol(label: String, value: String) {
    Column {
        Text(value, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun TrendExerciseRow(
    name: String,
    badge: String,
    sub: String,
    color: Color,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(18.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(name, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(sub, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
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

@Composable
private fun CorrelationCardRow(corr: CorrelationInsight, isUk: Boolean) {
    val badgeColor = when (corr.direction) {
        CorrelationDirection.POSITIVE -> EmeraldRest
        CorrelationDirection.NEGATIVE -> CoralEnergy
        CorrelationDirection.NEUTRAL -> ElectricBlue
    }
    val pct = corr.primaryDeltaPercent?.let {
        val sign = if (it >= 0) "+" else ""
        "$sign${String.format(Locale.US, "%.1f", it)}%"
    }
    val (title, subtitle) = when (corr.kind) {
        CorrelationKind.SLEEP_VS_PERFORMANCE -> if (isUk) {
            "Сон ≥7 год ↔ Тоннаж у залі" to
                "Тоннаж ${pct ?: "—"} (${corr.sampleCountA} висп. vs ${corr.sampleCountB} недосип)" +
                (corr.secondaryDeltaValue?.let { " • Пульс ${if (it >= 0) "+" else ""}${it.roundToInt()} bpm" } ?: "")
        } else {
            "Sleep >=7h <-> Gym Tonnage" to
                "Tonnage ${pct ?: "—"} (${corr.sampleCountA} rested vs ${corr.sampleCountB} short sleep)"
        }
        CorrelationKind.RHR_VS_WORKOUT_HR -> if (isUk) {
            "Пульс спокою (RHR) ↔ Навантаження на серце" to
                "При підвищеному RHR пульс у залі ${corr.secondaryDeltaValue?.let { "${if (it >= 0) "+" else ""}${it.roundToInt()} bpm" } ?: pct ?: "—"}"
        } else {
            "Resting HR <-> Workout HR" to
                "On elevated RHR days, avg workout HR is ${corr.secondaryDeltaValue?.let { "${if (it >= 0) "+" else ""}${it.roundToInt()} bpm" } ?: pct ?: "—"}"
        }
        CorrelationKind.PREWORKOUT_VS_PERFORMANCE -> if (isUk) {
            "Передтрен ↔ Тоннаж та ЧСС" to
                "Тоннаж із передтреном ${pct ?: "—"} (${corr.sampleCountA} vs ${corr.sampleCountB} сесій)"
        } else {
            "Pre-Workout <-> Tonnage & HR" to
                "Session tonnage ${pct ?: "—"} (${corr.sampleCountA} with vs ${corr.sampleCountB} without)"
        }
        CorrelationKind.CAFFEINE_VS_SLEEP -> if (isUk) {
            "Кофеїн / пізній прийом ↔ Сон" to
                "Тривалість сну ${corr.secondaryDeltaValue?.let { "${if (it >= 0) "+" else ""}${String.format(Locale.US, "%.1f", it)} год" } ?: pct ?: "—"}"
        } else {
            "Caffeine Timing <-> Sleep" to
                "Sleep duration ${corr.secondaryDeltaValue?.let { "${if (it >= 0) "+" else ""}${String.format(Locale.US, "%.1f", it)}h" } ?: pct ?: "—"}"
        }
        CorrelationKind.BODY_COMP_VS_STRENGTH -> if (isUk) {
            "Ваги Xiaomi (LBM/вага) ↔ Відносна сила" to
                "Відносна сила ${pct ?: "—"} • Δ маси ${corr.secondaryDeltaValue?.let { "${if (it >= 0) "+" else ""}${String.format(Locale.US, "%.1f", it)} кг" } ?: "—"}"
        } else {
            "Xiaomi Body Comp <-> Relative Strength" to
                "Relative strength ${pct ?: "—"} • mass Δ ${corr.secondaryDeltaValue?.let { "${if (it >= 0) "+" else ""}${String.format(Locale.US, "%.1f", it)} kg" } ?: "—"}"
        }
    }

    Surface(
        shape = RoundedCornerShape(10.dp),
        color = CardElevated,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                if (pct != null) {
                    Text(pct, style = MaterialTheme.typography.labelLarge, color = badgeColor, fontWeight = FontWeight.Bold)
                }
            }
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun PeriodicReportCard(
    report: PeriodicReportEntity,
    isUk: Boolean,
    onDelete: () -> Unit
) {
    var expanded by remember(report.id) { mutableStateOf(true) }
    val actionItems = remember(report.actionItemsJson) {
        runCatching { Json.decodeFromString<List<String>>(report.actionItemsJson) }.getOrDefault(emptyList())
    }
    val periodTitle = when {
        isUk && report.periodType == ReportPeriodType.WEEKLY -> "Тижневий звіт"
        isUk -> "Місячний звіт"
        report.periodType == ReportPeriodType.WEEKLY -> "Weekly Report"
        else -> "Monthly Report"
    }

    ObsidianCard(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { expanded = !expanded },
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(periodTitle, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text(
                        text = "${formatDateShort(report.startDate)} → ${formatDateShort(report.endDate)}",
                        style = MaterialTheme.typography.labelMedium,
                        color = ElectricBlue
                    )
                }
                IconButton(onClick = onDelete) {
                    Icon(Icons.Default.Delete, contentDescription = stringResource(R.string.action_delete))
                }
                Icon(
                    if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                    contentDescription = null
                )
            }

            AnimatedVisibility(visible = expanded) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
                    Text(
                        text = report.aiSummaryMarkdown.replace("### ", "").replace("**", ""),
                        style = MaterialTheme.typography.bodyMedium
                    )
                    if (actionItems.isNotEmpty()) {
                        Text(
                            text = stringResource(R.string.insights_action_items_title),
                            style = MaterialTheme.typography.labelLarge,
                            color = EmeraldRest,
                            fontWeight = FontWeight.Bold
                        )
                        actionItems.forEach { act ->
                            Text(
                                text = "✓ $act",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }
}
