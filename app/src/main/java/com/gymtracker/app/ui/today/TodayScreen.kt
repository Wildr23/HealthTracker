package com.gymtracker.app.ui.today

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.FitnessCenter
import androidx.compose.material.icons.filled.Medication
import androidx.compose.material.icons.filled.NightsStay
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.Restaurant
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.Watch
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.health.connect.client.PermissionController
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gymtracker.app.R
import com.gymtracker.app.data.db.DataSource
import com.gymtracker.app.domain.CaffeineSleepStatus
import com.gymtracker.app.domain.DailyEnergyBalanceCalculator
import com.gymtracker.app.domain.GymReadinessDecision
import com.gymtracker.app.ui.common.formatDurationMinSec
import com.gymtracker.app.ui.common.formatInstantShort
import com.gymtracker.app.ui.common.isUkrainianLocale
import com.gymtracker.app.ui.common.labelRes
import com.gymtracker.app.ui.common.openWatchCompanionApp
import com.gymtracker.app.ui.common.resolveWatchSourceDisplayName
import com.gymtracker.app.ui.components.MiniBodyMap
import com.gymtracker.app.ui.components.computeRoutineDayMuscleBreakdown
import com.gymtracker.app.ui.components.computeWorkoutMuscleBreakdown
import com.gymtracker.app.ui.theme.LocalAppSemanticColors
import com.gymtracker.app.ui.theme.ObsidianCard
import java.util.Locale
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TodayScreen(
    onOpenActiveWorkout: (Long) -> Unit,
    onOpenWorkoutSummary: (Long) -> Unit,
    onOpenWatchActivity: () -> Unit = {},
    onOpenStack: () -> Unit = {},
    onOpenFood: () -> Unit = {},
    onOpenFoodQuickAdd: () -> Unit = onOpenFood,
    onOpenSleepDetail: (String?) -> Unit = {},
    syncTrigger: Int = 0,
    viewModel: TodayViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val semantic = LocalAppSemanticColors.current
    val context = androidx.compose.ui.platform.LocalContext.current
    val watchDisplayName = remember(context, state.watchSourcePackage) {
        resolveWatchSourceDisplayName(context, state.watchSourcePackage)
    }
    val isUk = isUkrainianLocale()
    val lifecycleOwner = LocalLifecycleOwner.current
    var selectedBriefingDayId by rememberSaveable { mutableStateOf<Long?>(null) }
    var lastWorkoutExpanded by rememberSaveable { mutableStateOf(false) }

    val permLauncher = rememberLauncherForActivityResult(
        contract = PermissionController.createRequestPermissionResultContract()
    ) {
        viewModel.refreshHealth()
    }

    LaunchedEffect(syncTrigger) {
        if (syncTrigger > 0) viewModel.refreshHealth()
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.refreshHealthOnResume()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (state.isRefreshingHc) {
            item { LinearProgressIndicator(modifier = Modifier.fillMaxWidth()) }
        }

        // Single slim Health Connect / Pending Sync status chip (replaces redundant banners)
        val perm = state.permissionState
        val needsHcGrant = perm != null && !perm.coreReadGranted
        if (needsHcGrant || state.pendingHcCount > 0) {
            item {
                val chipColor = if (needsHcGrant) semantic.statusCaution else MaterialTheme.colorScheme.primary
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = chipColor.copy(alpha = 0.14f),
                    onClick = {
                        if (needsHcGrant) {
                            val req = viewModel.requiredPermissionsToRequest()
                            if (req.isNotEmpty()) permLauncher.launch(req)
                        } else {
                            viewModel.syncPendingNow()
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 48.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = if (needsHcGrant) Icons.Default.Watch else Icons.Default.Sync,
                            contentDescription = null,
                            tint = chipColor,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = if (needsHcGrant) {
                                stringResource(R.string.today_hc_permission_banner)
                            } else {
                                stringResource(R.string.today_pending_sync_banner, state.pendingHcCount)
                            },
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            text = stringResource(
                                if (needsHcGrant) R.string.today_grant_hc else R.string.today_sync_now
                            ),
                            style = MaterialTheme.typography.labelMedium,
                            color = chipColor,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }

        // BLOCK 1: Compact Top Summary Strip — Readiness pill + Sleep pill + Watch Steps/RHR
        val hasReadiness = state.readiness?.let { it.gymDecision != null && it.score0To100 != null } == true
        val sum = state.todaySummary
        val hasWatchPill = sum?.steps != null || sum?.latestRestingHr != null
        if (hasReadiness || state.latestSleepPill != null || hasWatchPill) {
            item(key = "today_top_summary_strip") {
                ObsidianCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        state.readiness?.let { rSnap ->
                            val decision = rSnap.gymDecision
                            val score = rSnap.score0To100
                            if (decision != null && score != null) {
                                val (decColor, decLabelRes) = when (decision) {
                                    GymReadinessDecision.GREEN_PUSH -> semantic.statusGood to R.string.readiness_decision_green
                                    GymReadinessDecision.AMBER_AUTOREGULATE -> semantic.statusCaution to R.string.readiness_decision_amber
                                    GymReadinessDecision.RED_RECOVERY -> semantic.statusAlert to R.string.readiness_decision_red
                                }
                                val rationale = if (isUk) rSnap.gymDecisionRationaleUk else rSnap.gymDecisionRationaleEn
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = decColor.copy(alpha = 0.14f),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                                        verticalArrangement = Arrangement.spacedBy(3.dp)
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Box(
                                                Modifier
                                                    .size(9.dp)
                                                    .clip(CircleShape)
                                                    .background(decColor)
                                            )
                                            Text(
                                                text = "${stringResource(R.string.today_readiness_pill_title, score)} • ${stringResource(decLabelRes)}",
                                                style = MaterialTheme.typography.labelLarge,
                                                fontWeight = FontWeight.Bold,
                                                color = decColor,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        if (!rationale.isNullOrBlank()) {
                                            Text(
                                                text = rationale,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurface,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        // Compact 2-pill row: Sleep (-> SleepDetail) + Watch Steps/RHR (-> WatchActivity)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            state.latestSleepPill?.let { pill ->
                                val parts = buildList {
                                    add(stringResource(R.string.sleep_duration_hm, pill.actualSleepMinutes / 60, pill.actualSleepMinutes % 60))
                                    pill.efficiencyPct?.let { add("$it%") }
                                }
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                                    onClick = { onOpenSleepDetail(pill.dateIso) },
                                    modifier = Modifier
                                        .weight(1f)
                                        .defaultMinSize(minHeight = 48.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.NightsStay,
                                            contentDescription = stringResource(R.string.today_sleep_pill_cd),
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Text(
                                            text = parts.joinToString(" • "),
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            modifier = Modifier.weight(1f),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }

                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = semantic.cardElevated,
                                onClick = onOpenWatchActivity,
                                modifier = Modifier
                                    .weight(1f)
                                    .defaultMinSize(minHeight = 48.dp)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Watch,
                                        contentDescription = stringResource(R.string.today_watch_details),
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    val watchLabel = buildList {
                                        sum?.steps?.let {
                                            add(stringResource(R.string.today_watch_steps_short, String.format(Locale.US, "%,d", it)))
                                        }
                                        sum?.latestRestingHr?.let {
                                            add(stringResource(R.string.today_watch_rhr_short, it))
                                        }
                                    }.ifEmpty { listOf(stringResource(R.string.today_watch_details)) }.joinToString(" • ")
                                    Text(
                                        text = watchLabel,
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier.weight(1f),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }

                        // Quick-launch watch companion pill (Garmin Connect / Health Sync / OHealth / Watch)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End
                        ) {
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f),
                                onClick = { openWatchCompanionApp(context, state.watchSourcePackage) }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Watch,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(13.dp)
                                    )
                                    Text(
                                        text = watchDisplayName,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.primary,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // BLOCK 2: Start / Resume Workout CTA Card (with day selector for AI Briefing)
        val activeWorkout = state.activeWorkout
        if (activeWorkout != null) {
            item(key = "today_resume_workout") {
                ObsidianCard(
                    highlightedBorder = semantic.statusGood,
                    containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                    onClick = { onOpenActiveWorkout(activeWorkout.workout.id) },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Default.PlayArrow, contentDescription = null, tint = semantic.statusGood)
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.today_resume_workout),
                                style = MaterialTheme.typography.titleMedium
                            )
                            Text(
                                text = activeWorkout.workout.title ?: stringResource(R.string.active_workout_title),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Button(
                            onClick = { onOpenActiveWorkout(activeWorkout.workout.id) },
                            shape = RoundedCornerShape(20.dp),
                            modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                        ) {
                            Text(stringResource(R.string.action_resume), maxLines = 1)
                        }
                    }
                }
            }
        } else {
            item(key = "today_start_workout") {
                val dayEntries = state.routines.flatMap { r ->
                    r.days.sortedBy { it.day.orderIndex }.map { d -> r.routine.name to d }
                }
                val selectedEntry = dayEntries.firstOrNull { it.second.day.id == selectedBriefingDayId }
                    ?: dayEntries.firstOrNull()
                val briefingDay = selectedEntry?.second
                val showRoutinePrefix = state.routines.size > 1

                ObsidianCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.today_start_workout),
                            style = MaterialTheme.typography.titleLarge
                        )

                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            FilterChip(
                                selected = state.tookPreWorkout,
                                onClick = { viewModel.setPreWorkout(!state.tookPreWorkout) },
                                leadingIcon = {
                                    Icon(
                                        Icons.Default.Bolt,
                                        contentDescription = null,
                                        tint = if (state.tookPreWorkout) semantic.statusCaution else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                },
                                label = {
                                    val preLabel = if (state.tookPreWorkout && state.recentPreWorkoutMinAgo != null) {
                                        stringResource(R.string.today_preworkout_logged_ago, state.recentPreWorkoutMinAgo!!)
                                    } else {
                                        stringResource(R.string.today_preworkout_toggle)
                                    }
                                    Text(preLabel, maxLines = 1)
                                }
                            )
                            AssistChip(
                                onClick = { viewModel.generatePreWorkoutBriefing(briefingDay, isUk) },
                                enabled = !state.isGeneratingBriefing,
                                leadingIcon = {
                                    if (state.isGeneratingBriefing) {
                                        CircularProgressIndicator(modifier = Modifier.size(15.dp), strokeWidth = 2.dp)
                                    } else {
                                        Icon(
                                            Icons.Default.Psychology,
                                            contentDescription = null,
                                            tint = semantic.statusCaution,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                },
                                label = { Text(stringResource(R.string.today_preworkout_brief_chip), maxLines = 1) }
                            )
                        }

                        state.briefingError?.let { err ->
                            Text(text = err, style = MaterialTheme.typography.labelSmall, color = semantic.statusAlert)
                        }

                        state.briefing?.let { br ->
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = semantic.cardElevated,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = br.readinessTag,
                                            style = MaterialTheme.typography.labelLarge,
                                            color = semantic.statusGood,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier.weight(1f)
                                        )
                                        IconButton(
                                            onClick = { viewModel.dismissBriefing() },
                                            modifier = Modifier.size(48.dp)
                                        ) {
                                            Icon(
                                                Icons.Default.Close,
                                                contentDescription = stringResource(R.string.action_cancel),
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                    }
                                    Text(
                                        text = br.summaryMarkdown.replace("**", ""),
                                        style = MaterialTheme.typography.bodySmall
                                    )
                                    br.actionBullets.take(3).forEach { bullet ->
                                        Text(
                                            text = "• $bullet",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }

                        if (dayEntries.isNotEmpty()) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                dayEntries.forEach { (routineName, d) ->
                                    val isSelected = briefingDay?.day?.id == d.day.id
                                    val (muscles, _) = computeRoutineDayMuscleBreakdown(d.exercises)
                                    ObsidianCard(
                                        containerColor = if (isSelected) {
                                            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                                        } else {
                                            semantic.cardElevated
                                        },
                                        highlightedBorder = if (isSelected) MaterialTheme.colorScheme.primary else null,
                                        onClick = { selectedBriefingDayId = d.day.id },
                                        modifier = Modifier.width(196.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(10.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            MiniBodyMap(muscleIntensity = muscles, modifier = Modifier.size(44.dp))
                                            Column(modifier = Modifier.weight(1f)) {
                                                if (showRoutinePrefix) {
                                                    Text(
                                                        text = routineName,
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = MaterialTheme.colorScheme.primary,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                }
                                                Text(
                                                    text = d.day.name,
                                                    style = MaterialTheme.typography.bodyLarge,
                                                    fontWeight = FontWeight.SemiBold,
                                                    maxLines = 2,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                Text(
                                                    text = "${d.exercises.size} ${stringResource(R.string.unit_ex_short)}",
                                                    style = MaterialTheme.typography.labelMedium,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        if (briefingDay != null) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Button(
                                    onClick = {
                                        viewModel.startWorkout(briefingDay.day.id, briefingDay.day.name, onOpenActiveWorkout)
                                    },
                                    shape = RoundedCornerShape(24.dp),
                                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                                    modifier = Modifier
                                        .weight(1f)
                                        .defaultMinSize(minHeight = 50.dp)
                                ) {
                                    Icon(Icons.Default.PlayArrow, contentDescription = null)
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        text = stringResource(R.string.today_start_selected_day, briefingDay.day.name),
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                OutlinedButton(
                                    onClick = { viewModel.startWorkout(null, null, onOpenActiveWorkout) },
                                    shape = RoundedCornerShape(24.dp),
                                    modifier = Modifier.defaultMinSize(minHeight = 50.dp)
                                ) {
                                    Icon(Icons.Default.FitnessCenter, contentDescription = stringResource(R.string.today_empty_workout), modifier = Modifier.size(18.dp))
                                }
                            }
                        } else {
                            Button(
                                onClick = { viewModel.startWorkout(null, null, onOpenActiveWorkout) },
                                shape = RoundedCornerShape(26.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(50.dp)
                            ) {
                                Icon(Icons.Default.FitnessCenter, contentDescription = null)
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = stringResource(R.string.today_empty_workout),
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }
            }
        }

        // BLOCK 3: Combined Fuel & Stack Card (Calories/Protein + 1-tap +Log Food + Single Energy Balance + Stack X/Y + Bedtime Caffeine)
        item(key = "today_fuel_stack_card") {
            val targetKcal = state.nutritionTargetKcal.coerceAtLeast(1)
            val consumedKcal = state.nutritionConsumedKcal
            val remKcal = (targetKcal - consumedKcal).coerceAtLeast(0)
            val kcalProg = (consumedKcal.toFloat() / targetKcal.toFloat()).coerceIn(0f, 1f)
            val isOverKcal = consumedKcal > targetKcal

            val targetProtein = state.nutritionTargetProteinG.coerceAtLeast(1)
            val consumedProtein = state.nutritionConsumedProteinG.roundToInt()
            val remProtein = (targetProtein - consumedProtein).coerceAtLeast(0)
            val proteinProg = (state.nutritionConsumedProteinG / targetProtein.toDouble()).toFloat().coerceIn(0f, 1f)

            val kcalUnit = stringResource(R.string.nutrition_kcal_unit)
            val gUnit = stringResource(R.string.nutrition_g_unit)
            val pShort = stringResource(R.string.nutrition_macro_protein).take(1)
            val fShort = stringResource(R.string.nutrition_macro_fat).take(1)
            val cShort = stringResource(R.string.nutrition_macro_carbs).take(1)

            val cafWarnActive = state.caffeineTotalTodayMg > 0 &&
                (state.caffeineSleepStatus == CaffeineSleepStatus.MODERATE || state.caffeineSleepStatus == CaffeineSleepStatus.HIGH)
            val cafBadgeColor = if (state.caffeineSleepStatus == CaffeineSleepStatus.HIGH) semantic.statusAlert else semantic.statusCaution
            val bedH = state.bedtimeMinutesOfDay / 60
            val bedM = state.bedtimeMinutesOfDay % 60
            val bedLabel = if (bedH == 0 && bedM == 0) "24:00" else String.format(Locale.US, "%02d:%02d", bedH, bedM)

            ObsidianCard(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(8.dp))
                                .clickable(onClick = onOpenFood)
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Restaurant,
                                contentDescription = null,
                                tint = semantic.statusGood,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = stringResource(R.string.today_fuel_stack_title),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.16f),
                            onClick = onOpenFoodQuickAdd,
                            modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Add,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = stringResource(R.string.today_log_food_cta),
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary,
                                    maxLines = 1
                                )
                            }
                        }
                    }

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .clickable(onClick = onOpenFood),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = stringResource(R.string.today_nutrition_kcal_label),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Text(
                                        text = "$consumedKcal / $targetKcal $kcalUnit",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = if (isOverKcal) semantic.statusAlert else MaterialTheme.colorScheme.onSurface
                                    )
                                }
                                LinearProgressIndicator(
                                    progress = { kcalProg },
                                    color = if (isOverKcal) semantic.statusAlert else MaterialTheme.colorScheme.primary,
                                    trackColor = semantic.cardElevated,
                                    gapSize = 0.dp,
                                    drawStopIndicator = {},
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(6.dp)
                                        .clip(RoundedCornerShape(3.dp))
                                )
                            }
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = stringResource(R.string.nutrition_macro_protein),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Text(
                                        text = "$consumedProtein / $targetProtein $gUnit",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                                LinearProgressIndicator(
                                    progress = { proteinProg },
                                    color = semantic.statusGood,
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

                        Text(
                            text = stringResource(
                                R.string.today_nutrition_remaining_line,
                                remKcal,
                                "$pShort ${remProtein}$gUnit",
                                "$fShort ${state.nutritionRemainingFatG.roundToInt()}$gUnit",
                                "$cShort ${state.nutritionRemainingCarbsG.roundToInt()}$gUnit"
                            ),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )

                        // Single Energy Balance strip (no duplicate Watch Energy Balance card)
                        state.todayEnergyBalance?.let { bal ->
                            val signedBalance = DailyEnergyBalanceCalculator.formatSignedBalance(bal.netBalanceKcal)
                            val balanceColor = if (bal.netBalanceKcal <= 0) semantic.statusGood else semantic.statusCaution
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = stringResource(R.string.energy_balance_burn_part, bal.estimatedTotalBurnKcal),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1
                                )
                                Text(
                                    text = "·",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = stringResource(R.string.energy_balance_net_part, signedBalance),
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = balanceColor,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }

                    if (state.stackTotalToday > 0 || state.caffeineTotalTodayMg > 0) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 48.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .clickable(onClick = onOpenStack)
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Medication,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp)
                            )
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = stringResource(
                                        R.string.today_stack_summary,
                                        state.stackTakenToday,
                                        state.stackTotalToday
                                    ),
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.SemiBold
                                )
                                if (!cafWarnActive && state.caffeineTotalTodayMg > 0) {
                                    Text(
                                        text = stringResource(R.string.today_stack_caffeine_bed, bedLabel, state.caffeineBedtimeMg),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            if (cafWarnActive) {
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = cafBadgeColor.copy(alpha = 0.16f)
                                ) {
                                    Text(
                                        text = "☕ ${state.caffeineBedtimeMg} ${stringResource(R.string.unit_mg)}",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = cafBadgeColor,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                    )
                                }
                            }
                            Icon(
                                Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                contentDescription = stringResource(R.string.tab_food_stack),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }

        // BLOCK 4: Compact Collapsible Last Workout Footer
        state.lastWorkout?.let { last ->
            item(key = "today_last_workout_footer") {
                val (muscles, _) = computeWorkoutMuscleBreakdown(
                    exercises = last.exercises,
                    onlyCompleted = last.workout.source == DataSource.APP || last.workout.isInProgress
                )
                ObsidianCard(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 48.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .clickable { lastWorkoutExpanded = !lastWorkoutExpanded },
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = stringResource(R.string.today_last_workout),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Text(
                                        text = "• ${formatInstantShort(last.workout.startedAt)}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1
                                    )
                                }
                                Text(
                                    text = last.workout.title ?: stringResource(R.string.active_workout_title),
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            last.metrics?.let { m ->
                                Text(
                                    text = "${formatDurationMinSec(m.durationSec)} • ${m.kcalSmartTotal.roundToInt()} ${stringResource(R.string.unit_kcal)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1
                                )
                            }
                            Icon(
                                imageVector = if (lastWorkoutExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        AnimatedVisibility(visible = lastWorkoutExpanded) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 10.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    MiniBodyMap(muscleIntensity = muscles, modifier = Modifier.size(52.dp))
                                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                        last.metrics?.let { m ->
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween
                                            ) {
                                                Text(formatDurationMinSec(m.durationSec), fontWeight = FontWeight.SemiBold)
                                                Text("${m.volumeKg.roundToInt()} ${stringResource(R.string.unit_kg)}")
                                                Text(
                                                    "${m.kcalSmartTotal.roundToInt()} ${stringResource(R.string.unit_kcal)}",
                                                    color = semantic.statusAlert,
                                                    fontWeight = FontWeight.SemiBold
                                                )
                                                Text(m.avgHr?.let { "♥ $it" } ?: "—")
                                            }
                                        }
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = pluralStringResource(R.plurals.workouts_count, state.totalWorkoutCount, state.totalWorkoutCount),
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                            TextButton(
                                                onClick = { onOpenWorkoutSummary(last.workout.id) },
                                                modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                                            ) {
                                                Text(stringResource(R.string.today_last_workout_open))
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
