package com.gymtracker.app.ui.activity

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.DirectionsBike
import androidx.compose.material.icons.automirrored.filled.DirectionsRun
import androidx.compose.material.icons.automirrored.filled.DirectionsWalk
import androidx.compose.material.icons.filled.FitnessCenter
import androidx.compose.material.icons.filled.Hiking
import androidx.compose.material.icons.filled.Pool
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SelfImprovement
import androidx.compose.material.icons.filled.Stairs
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.filled.Watch
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gymtracker.app.R
import com.gymtracker.app.data.health.CachedWatchActivity
import com.gymtracker.app.domain.DailyEnergyBalanceCalculator
import com.gymtracker.app.ui.common.formatDateShort
import com.gymtracker.app.ui.common.formatDurationMinSec
import com.gymtracker.app.ui.common.formatInstantShort
import com.gymtracker.app.ui.components.EnergyBalancePairedBarChart
import com.gymtracker.app.ui.scale.ScaleBadgePill
import com.gymtracker.app.ui.theme.CoralEnergy
import com.gymtracker.app.ui.theme.ElectricBlue
import com.gymtracker.app.ui.theme.EmeraldRest
import com.gymtracker.app.ui.theme.GoldPr
import com.gymtracker.app.ui.theme.ObsidianCard
import java.time.Instant
import java.util.Locale
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun WatchActivityScreen(
    onBack: () -> Unit,
    onOpenConnectedDevices: () -> Unit,
    viewModel: WatchActivityViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var selectedDayIdx by remember(state.selectedDays) { mutableStateOf<Int?>(null) }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.action_back))
                    }
                },
                title = { Text(stringResource(R.string.watch_activity_title), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                actions = {
                    IconButton(onClick = viewModel::refresh) {
                        Icon(Icons.Default.Refresh, contentDescription = stringResource(R.string.action_refresh))
                    }
                }
            )
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (state.isSyncing) {
                item { LinearProgressIndicator(modifier = Modifier.fillMaxWidth()) }
            }

            if (state.permissionState != null && state.permissionState?.distanceReadGranted == false) {
                item {
                    ObsidianCard(highlightedBorder = GoldPr, modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(Icons.Default.Warning, contentDescription = null, tint = GoldPr)
                            Text(
                                text = stringResource(R.string.watch_distance_banner),
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.weight(1f)
                            )
                            Button(onClick = onOpenConnectedDevices, shape = RoundedCornerShape(16.dp)) {
                                Text(stringResource(R.string.action_setup), maxLines = 1)
                            }
                        }
                    }
                }
            }

            // Energy & Balance Paired Bar Chart Card (7D / 14D / 30D)
            item {
                val balances = state.dailyBalances
                val dates = balances.map { it.date }
                val burnValues = balances.map { it.estimatedTotalBurnKcal.toDouble() }
                val intakeValues = balances.map { it.intakeKcal.toDouble() }
                val summary = state.periodSummary
                val kcalUnit = stringResource(R.string.unit_kcal)

                ObsidianCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = stringResource(R.string.watch_energy_balance_title),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                        }

                        FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                            listOf(
                                7 to R.string.watch_activity_days_7,
                                14 to R.string.watch_activity_days_14,
                                30 to R.string.watch_activity_days_30
                            ).forEach { (d, lbl) ->
                                FilterChip(
                                    selected = state.selectedDays == d,
                                    onClick = { viewModel.selectDays(d) },
                                    label = { Text(stringResource(lbl), maxLines = 1) }
                                )
                            }
                        }

                        if (balances.isNotEmpty()) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                SummaryMiniStat(
                                    label = stringResource(R.string.watch_energy_avg_burn),
                                    value = "${summary.avgTotalBurnKcal} $kcalUnit"
                                )
                                SummaryMiniStat(
                                    label = stringResource(R.string.watch_energy_avg_active),
                                    value = "${summary.avgActiveKcal} $kcalUnit"
                                )
                                SummaryMiniStat(
                                    label = stringResource(R.string.watch_energy_avg_balance),
                                    value = summary.avgNetBalanceKcal?.let {
                                        "${DailyEnergyBalanceCalculator.formatSignedBalance(it)} $kcalUnit"
                                    } ?: "—",
                                    valueColor = summary.avgNetBalanceKcal?.let {
                                        if (it <= 0) EmeraldRest else GoldPr
                                    }
                                )
                            }

                            Row(
                                horizontalArrangement = Arrangement.spacedBy(14.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                ChartLegendItem(
                                    color = CoralEnergy,
                                    label = stringResource(R.string.watch_energy_legend_burn)
                                )
                                ChartLegendItem(
                                    color = ElectricBlue,
                                    label = stringResource(R.string.watch_energy_legend_intake)
                                )
                            }

                            EnergyBalancePairedBarChart(
                                dates = dates,
                                burnValues = burnValues,
                                intakeValues = intakeValues,
                                burnColor = CoralEnergy,
                                intakeColor = ElectricBlue,
                                selectedIndex = selectedDayIdx,
                                onSelectIndex = { selectedDayIdx = it }
                            )

                            selectedDayIdx?.takeIf { it in balances.indices }?.let { idx ->
                                val item = balances[idx]
                                val breakdown = if (item.smartGymDeltaKcal > 0) {
                                    stringResource(
                                        R.string.energy_balance_breakdown_with_gym,
                                        item.bmrKcal,
                                        item.watchActiveKcal,
                                        item.smartGymDeltaKcal
                                    )
                                } else {
                                    stringResource(
                                        R.string.energy_balance_breakdown_no_gym,
                                        item.bmrKcal,
                                        item.watchActiveKcal
                                    )
                                }
                                val signedBal = DailyEnergyBalanceCalculator.formatSignedBalance(item.netBalanceKcal)
                                Text(
                                    text = stringResource(
                                        R.string.watch_energy_selected_day_detail,
                                        formatDateShort(item.date),
                                        item.estimatedTotalBurnKcal,
                                        breakdown,
                                        item.intakeKcal,
                                        signedBal
                                    ),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = ElectricBlue,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }
                }
            }

            // Watch Workouts / Walks / Runs Filter & Feed
            item {
                Text(
                    text = stringResource(R.string.watch_activity_sessions_header),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
            }

            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf(
                        WatchActivityFilter.ALL to R.string.watch_filter_all,
                        WatchActivityFilter.WALK to R.string.watch_filter_walk,
                        WatchActivityFilter.RUN to R.string.watch_filter_run,
                        WatchActivityFilter.BIKE to R.string.watch_filter_bike,
                        WatchActivityFilter.OTHER to R.string.watch_filter_other
                    ).forEach { (flt, lbl) ->
                        FilterChip(
                            selected = state.filter == flt,
                            onClick = { viewModel.selectFilter(flt) },
                            label = { Text(stringResource(lbl), maxLines = 1) }
                        )
                    }
                }
            }

            if (state.activities.isEmpty()) {
                item {
                    ObsidianCard(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier.padding(16.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Default.Watch, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(
                                text = stringResource(R.string.watch_activity_empty),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            } else {
                items(state.activities, key = { it.id }) { session ->
                    WatchSessionRowCard(session = session)
                }
            }
        }
    }
}

@Composable
private fun ChartLegendItem(color: Color, label: String) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(color)
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun SummaryMiniStat(
    label: String,
    value: String,
    valueColor: Color? = null
) {
    Column {
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(
            text = value,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
            color = valueColor ?: MaterialTheme.colorScheme.onSurface
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WatchSessionRowCard(session: CachedWatchActivity) {
    val icon = activityIcon(session.exerciseTypeName)
    val typeLabel = stringResource(activityLabelRes(session.exerciseTypeName))
    val title = session.title?.takeIf { it.isNotBlank() } ?: typeLabel
    val kcal = session.totalKcal ?: session.activeKcal

    ObsidianCard(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(icon, contentDescription = null, tint = ElectricBlue, modifier = Modifier.size(28.dp))
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${formatInstantShort(Instant.ofEpochSecond(session.startEpochSec))} • ${formatDurationMinSec(session.durationSec.toInt())}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    session.distanceKm?.let { km ->
                        val paceStr = formatPaceOrSpeed(session.exerciseTypeName, km, session.durationSec)
                        ScaleBadgePill(
                            text = "${String.format(Locale.US, "%.2f", km)} ${stringResource(R.string.unit_km)}${paceStr?.let { " • $it" }.orEmpty()}",
                            color = EmeraldRest
                        )
                    }
                    kcal?.let { k ->
                        ScaleBadgePill(
                            text = "${k.roundToInt()} ${stringResource(R.string.unit_kcal)}",
                            color = CoralEnergy
                        )
                    }
                    session.avgHr?.let { hr ->
                        val minPart = session.minHr?.let { min ->
                            session.maxHr?.let { max -> " ($min–$max)" } ?: " (min $min)"
                        } ?: session.maxHr?.let { "/$it" }.orEmpty()
                        ScaleBadgePill(
                            text = "♥ $hr$minPart",
                            color = GoldPr
                        )
                    }
                }
            }
        }
    }
}

private fun formatPaceOrSpeed(type: String, km: Double, durationSec: Long): String? {
    if (km < 0.05 || durationSec < 10) return null
    return if (type.startsWith("BIKING")) {
        val kmh = km / (durationSec / 3600.0)
        String.format(Locale.US, "%.1f km/h", kmh)
    } else {
        val minPerKm = (durationSec / 60.0) / km
        val mins = minPerKm.toInt()
        val secs = ((minPerKm - mins) * 60.0).roundToInt().coerceIn(0, 59)
        String.format(Locale.US, "%d:%02d /km", mins, secs)
    }
}

private fun activityIcon(type: String): ImageVector = when (type) {
    "WALKING" -> Icons.AutoMirrored.Filled.DirectionsWalk
    "HIKING" -> Icons.Default.Hiking
    "RUNNING", "RUNNING_TREADMILL" -> Icons.AutoMirrored.Filled.DirectionsRun
    "BIKING", "BIKING_STATIONARY" -> Icons.AutoMirrored.Filled.DirectionsBike
    "SWIMMING_POOL", "SWIMMING_OPEN_WATER" -> Icons.Default.Pool
    "STAIR_CLIMBING" -> Icons.Default.Stairs
    "YOGA" -> Icons.Default.SelfImprovement
    else -> Icons.Default.FitnessCenter
}

@StringRes
private fun activityLabelRes(type: String): Int = when (type) {
    "WALKING" -> R.string.watch_type_walk
    "HIKING" -> R.string.watch_type_hike
    "RUNNING" -> R.string.watch_type_run
    "RUNNING_TREADMILL" -> R.string.watch_type_treadmill
    "BIKING" -> R.string.watch_type_bike
    "BIKING_STATIONARY" -> R.string.watch_type_bike_indoor
    "SWIMMING_POOL", "SWIMMING_OPEN_WATER" -> R.string.watch_type_swim
    "STAIR_CLIMBING" -> R.string.watch_type_stairs
    "HIIT" -> R.string.watch_type_hiit
    "YOGA" -> R.string.watch_type_yoga
    "ELLIPTICAL" -> R.string.watch_type_elliptical
    "ROWING_MACHINE" -> R.string.watch_type_rowing
    else -> R.string.watch_type_other
}
