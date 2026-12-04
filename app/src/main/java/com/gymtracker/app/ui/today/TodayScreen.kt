package com.gymtracker.app.ui.today

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.foundation.background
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
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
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
import com.gymtracker.app.domain.GymReadinessDecision
import com.gymtracker.app.ui.common.formatDurationMinSec
import com.gymtracker.app.ui.common.formatInstantShort
import com.gymtracker.app.ui.common.isUkrainianLocale
import com.gymtracker.app.ui.common.labelRes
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
    onOpenSleepDetail: (String?) -> Unit = {},
    syncTrigger: Int = 0,
    viewModel: TodayViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val semantic = LocalAppSemanticColors.current
    val isUk = isUkrainianLocale()
    val lifecycleOwner = LocalLifecycleOwner.current
    var selectedBriefingDayId by rememberSaveable { mutableStateOf<Long?>(null) }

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

        // 1. Active Workout Resume Banner (if running)
        state.activeWorkout?.let { active ->
            item {
                ObsidianCard(
                    highlightedBorder = semantic.statusGood,
                    containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                    onClick = { onOpenActiveWorkout(active.workout.id) },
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
                                text = active.workout.title ?: stringResource(R.string.active_workout_title),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Button(
                            onClick = { onOpenActiveWorkout(active.workout.id) },
                            shape = RoundedCornerShape(20.dp),
                            modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                        ) {
                            Text(stringResource(R.string.action_resume), maxLines = 1)
                        }
                    }
                }
            }
        }

        // 2. Compact Readiness + GymReadinessDecision + Clickable Sleep Pill (-> SLEEP_DETAIL)
        val hasReadiness = state.readiness?.let { it.gymDecision != null && it.score0To100 != null } == true
        if (hasReadiness || state.latestSleepPill != null) {
            item {
                ObsidianCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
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
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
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
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        state.latestSleepPill?.let { pill ->
                            val parts = buildList {
                                add(stringResource(R.string.sleep_duration_hm, pill.actualSleepMinutes / 60, pill.actualSleepMinutes % 60))
                                pill.efficiencyPct?.let { add("$it%") }
                                pill.deepPct?.let { add(stringResource(R.string.today_sleep_pill_deep, it)) }
                            }
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                                onClick = { onOpenSleepDetail(pill.dateIso) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .defaultMinSize(minHeight = 48.dp)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.NightsStay,
                                        contentDescription = stringResource(R.string.today_sleep_pill_cd),
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Text(
                                        text = parts.joinToString(" • "),
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier.weight(1f),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // 3. Today's Planned Workout CTA (with Pre-Workout toggle + compact Pre-Workout AI Briefing)
        if (state.activeWorkout == null) {
            item {
                val days = state.routines.flatMap { it.days }.sortedBy { it.day.orderIndex }
                val briefingDay = days.firstOrNull { it.day.id == selectedBriefingDayId } ?: days.firstOrNull()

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
                                            modifier = Modifier.size(32.dp)
                                        ) {
                                            Icon(
                                                Icons.Default.Close,
                                                contentDescription = stringResource(R.string.action_cancel),
                                                modifier = Modifier.size(16.dp)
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

                        if (days.isNotEmpty()) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                days.forEach { d ->
                                    val (muscles, _) = computeRoutineDayMuscleBreakdown(d.exercises)
                                    ObsidianCard(
                                        containerColor = semantic.cardElevated,
                                        onClick = {
                                            selectedBriefingDayId = d.day.id
                                            viewModel.startWorkout(d.day.id, d.day.name, onOpenActiveWorkout)
                                        },
                                        modifier = Modifier.width(196.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(10.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            MiniBodyMap(muscleIntensity = muscles, modifier = Modifier.size(44.dp))
                                            Column(modifier = Modifier.weight(1f)) {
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

        // 3b. Compact Today's Nutrition Summary Card (-> Food sub-tab)
        item(key = "today_nutrition_summary") {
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

            ObsidianCard(
                onClick = onOpenFood,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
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
                            text = stringResource(R.string.today_nutrition_title),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.weight(1f)
                        )
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.16f),
                            onClick = onOpenFood
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Add,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(15.dp)
                                )
                                Text(
                                    text = stringResource(R.string.today_nutrition_add_food),
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary,
                                    maxLines = 1
                                )
                            }
                        }
                    }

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
                }
            }
        }

        // 4. Compact Today's Stack Progress Card (-> Stack)
        if (state.stackTotalToday > 0 || state.caffeineTotalTodayMg > 0) {
            item {
                val cafColor = when (state.caffeineSleepStatus) {
                    CaffeineSleepStatus.SAFE -> semantic.statusGood
                    CaffeineSleepStatus.MODERATE -> semantic.statusCaution
                    CaffeineSleepStatus.HIGH -> semantic.statusAlert
                }
                val bedH = state.bedtimeMinutesOfDay / 60
                val bedM = state.bedtimeMinutesOfDay % 60
                val bedLabel = if (bedH == 0 && bedM == 0) "24:00" else String.format(Locale.US, "%02d:%02d", bedH, bedM)

                ObsidianCard(
                    onClick = onOpenStack,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(Icons.Default.Medication, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = stringResource(
                                    R.string.today_stack_summary,
                                    state.stackTakenToday,
                                    state.stackTotalToday
                                ),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = stringResource(
                                    R.string.today_stack_caffeine_bed,
                                    bedLabel,
                                    state.caffeineBedtimeMg
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = if (state.caffeineTotalTodayMg > 0) cafColor else MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Icon(
                            Icons.AutoMirrored.Filled.KeyboardArrowRight,
                            contentDescription = stringResource(R.string.tab_stack),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        // 5. Daily Steps / Watch Activity Strip (-> WatchActivity)
        item {
            val sum = state.todaySummary
            ObsidianCard(
                onClick = onOpenWatchActivity,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Default.Watch, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Text(
                            text = stringResource(R.string.today_ohealth_card),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.weight(1f)
                        )
                        Icon(
                            Icons.AutoMirrored.Filled.KeyboardArrowRight,
                            contentDescription = stringResource(R.string.today_watch_details),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        MetricTile(stringResource(R.string.today_steps), sum?.steps?.toString() ?: "—")
                        MetricTile(
                            stringResource(R.string.today_distance),
                            sum?.distanceKm?.let { "${String.format(Locale.US, "%.1f", it)} ${stringResource(R.string.unit_km)}" } ?: "—"
                        )
                        MetricTile(
                            stringResource(R.string.today_active_kcal),
                            sum?.activeKcal?.let { "${it.roundToInt()}" } ?: "—"
                        )
                        MetricTile(
                            stringResource(R.string.today_rhr),
                            sum?.latestRestingHr?.let { "$it ${stringResource(R.string.unit_bpm)}" } ?: "—"
                        )
                    }
                    sum?.steps?.let { steps ->
                        val goal = state.dailyStepGoal.coerceAtLeast(1000)
                        val prog = (steps.toFloat() / goal.toFloat()).coerceIn(0f, 1f)
                        LinearProgressIndicator(
                            progress = { prog },
                            color = if (steps >= goal) semantic.statusGood else MaterialTheme.colorScheme.primary,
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
        }

        // Last Workout summary (no duplicate Import Jefit CSV CTA here — stays solely in Settings)
        state.lastWorkout?.let { last ->
            item {
                val (muscles, _) = computeWorkoutMuscleBreakdown(
                    exercises = last.exercises,
                    onlyCompleted = last.workout.source == DataSource.APP || last.workout.isInProgress
                )
                ObsidianCard(
                    onClick = { onOpenWorkoutSummary(last.workout.id) },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        MiniBodyMap(muscleIntensity = muscles, modifier = Modifier.size(60.dp))
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = stringResource(R.string.today_last_workout),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.weight(1f)
                                )
                                Text(
                                    text = stringResource(last.workout.hcStatus.labelRes()),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = semantic.statusGood
                                )
                            }
                            Text(
                                text = last.workout.title ?: stringResource(R.string.active_workout_title),
                                style = MaterialTheme.typography.titleMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = formatInstantShort(last.workout.startedAt),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            last.metrics?.let { m ->
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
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
                            Text(
                                text = pluralStringResource(R.plurals.workouts_count, state.totalWorkoutCount, state.totalWorkoutCount),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MetricTile(label: String, value: String) {
    Column {
        Text(value, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
