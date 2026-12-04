package com.gymtracker.app.ui.insights

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gymtracker.app.R
import com.gymtracker.app.data.db.ReportPeriodType
import com.gymtracker.app.domain.holistic.StackOptimizationActionType
import com.gymtracker.app.domain.holistic.StackOptimizationItem
import com.gymtracker.app.ui.common.isUkrainianLocale
import com.gymtracker.app.ui.gym.goals.GoalEditorBottomSheet
import com.gymtracker.app.ui.theme.LocalAppSemanticColors
import com.gymtracker.app.ui.theme.ObsidianCard

@Composable
fun InsightsScreen(
    onOpenExerciseDetail: (Long) -> Unit = {},
    onOpenSettings: () -> Unit = {},
    onOpenGymGoals: () -> Unit = {},
    onOpenStack: (StackOptimizationItem?) -> Unit = {},
    onOpenFood: () -> Unit = {},
    onOpenLabs: () -> Unit = {},
    onOpenSleepDetail: () -> Unit = {},
    onOpenMuscleRecovery: () -> Unit = {},
    viewModel: InsightsViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val isUk = isUkrainianLocale()
    val semantic = LocalAppSemanticColors.current
    val snackbarHostState = remember { SnackbarHostState() }

    var selectedReportTypeName by rememberSaveable { mutableStateOf(ReportPeriodType.WEEKLY.name) }
    val selectedReportType = runCatching { ReportPeriodType.valueOf(selectedReportTypeName) }
        .getOrDefault(ReportPeriodType.WEEKLY)

    var showGoalSheet by rememberSaveable { mutableStateOf(false) }
    var editingGoalExerciseId by rememberSaveable { mutableStateOf<Long?>(null) }

    LaunchedEffect(state.statusMessage) {
        state.statusMessage?.let { msg ->
            snackbarHostState.showSnackbar(msg)
            viewModel.clearStatusMessage()
        }
    }

    val filteredReports = remember(state.reports, selectedReportType) {
        state.reports.filter { it.periodType == selectedReportType }
    }

    val routeHandler: (String) -> Unit = { route ->
        when (route.uppercase()) {
            "GYM_GOALS" -> onOpenGymGoals()
            "STACK" -> onOpenStack(null)
            "FOOD" -> onOpenFood()
            "LABS" -> onOpenLabs()
            "SLEEP" -> onOpenSleepDetail()
            "RECOVERY" -> onOpenMuscleRecovery()
            else -> onOpenMuscleRecovery()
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
            // Period Switch (7D | 30D) + AI Status Chip
            item {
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
                    val aiColor = if (state.hasGeminiKey) semantic.statusGood else MaterialTheme.colorScheme.primary
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = aiColor.copy(alpha = 0.14f),
                        onClick = onOpenSettings,
                        modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Icon(
                                imageVector = if (state.hasGeminiKey) Icons.Default.AutoAwesome else Icons.Default.Settings,
                                contentDescription = stringResource(
                                    if (state.hasGeminiKey) R.string.insights_ai_ready_chip
                                    else R.string.insights_ai_setup_chip
                                ),
                                tint = aiColor,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = stringResource(
                                    if (state.hasGeminiKey) R.string.insights_ai_ready_chip
                                    else R.string.insights_ai_setup_chip
                                ),
                                style = MaterialTheme.typography.labelMedium,
                                color = aiColor,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1
                            )
                        }
                    }
                }
            }

            // 1. Top 3 Plain-Language Pillar Status Cards (5-second scan)
            state.holisticSnapshot?.let { holistic ->
                item {
                    InsightsPillarStatusSection(
                        holistic = holistic,
                        isUk = isUk,
                        onOpenGymGoals = onOpenGymGoals,
                        onOpenSleepDetail = onOpenSleepDetail,
                        onOpenLabs = onOpenLabs
                    )
                }
            }

            // 2. "How Your Habits Connect" Card
            state.snapshot?.let { snap ->
                item {
                    HabitConnectionsCard(
                        connections = snap.habitConnections,
                        isUk = isUk
                    )
                }
            }

            // 3. "Stack & Labs Intelligence" Card
            state.holisticSnapshot?.let { holistic ->
                item {
                    StackAndLabsIntelligenceCard(
                        holistic = holistic,
                        optimizations = state.stackOptimizations,
                        isUk = isUk,
                        onAction = { opt ->
                            when (opt.actionType) {
                                StackOptimizationActionType.ADD_TO_STACK -> onOpenStack(opt)
                                StackOptimizationActionType.ADJUST_DOSE,
                                StackOptimizationActionType.OPEN_STACK -> onOpenStack(null)
                                StackOptimizationActionType.OPEN_LABS -> onOpenLabs()
                            }
                        }
                    )
                }
            }

            // 4. Structured Weekly / Monthly Report Controls + v2 Cards
            item {
                StructuredPeriodicReportControlsCard(
                    selectedType = selectedReportType,
                    isGenerating = state.isGeneratingReport,
                    onSelectType = { selectedReportTypeName = it.name },
                    onGenerate = { viewModel.generatePeriodicReport(selectedReportType, isUk) }
                )
            }

            if (filteredReports.isEmpty()) {
                item {
                    ObsidianCard(modifier = Modifier.fillMaxWidth()) {
                        Text(
                            text = stringResource(R.string.insights_report_empty),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(14.dp)
                        )
                    }
                }
            } else {
                itemsIndexed(filteredReports, key = { _, r -> r.id }) { idx, report ->
                    PeriodicReportV2Card(
                        report = report,
                        isUk = isUk,
                        initiallyExpanded = idx == 0,
                        onDelete = { viewModel.deleteReport(report.id) },
                        onActionRoute = routeHandler
                    )
                }
            }

            // 5. Mesocycle & Periodization Card (Single Home — links Priority Lift to GoalEditorBottomSheet)
            item {
                val priorityEx = state.cycleConfig.priorityExerciseId?.let { pid ->
                    state.allExercises.firstOrNull { it.id == pid }
                }
                val priorityGoal = priorityEx?.let { state.goalConfigsBySlug[it.slug] }
                MesocyclePeriodizationCard(
                    cycleConfig = state.cycleConfig,
                    mesocycle = state.mesocycle,
                    priorityExercise = priorityEx,
                    priorityGoalConfig = priorityGoal,
                    isUk = isUk,
                    onSaveCycleConfig = viewModel::saveTrainingCycleConfig,
                    onEditPriorityGoal = { ex ->
                        editingGoalExerciseId = ex?.id
                        showGoalSheet = true
                    }
                )
            }

            // 6. Collapsible "Under the Hood: Raw Metrics & Formulas" (Collapsed by Default)
            state.snapshot?.let { snap ->
                item {
                    UnderTheHoodRawMetricsCard(
                        snapshot = snap,
                        isUk = isUk,
                        onOpenExerciseDetail = onOpenExerciseDetail
                    )
                }
            }
        }
    }

    if (showGoalSheet) {
        val editEx = editingGoalExerciseId?.let { id -> state.allExercises.firstOrNull { it.id == id } }
        val editCfg = editEx?.let { state.goalConfigsBySlug[it.slug] }
        GoalEditorBottomSheet(
            allExercises = state.allExercises,
            bestE1rmByExerciseId = state.bestE1rmByExerciseId,
            maxWeightByExerciseId = state.maxWeightByExerciseId,
            existingConfigs = state.goalConfigsBySlug,
            initialExercise = editEx,
            initialConfig = editCfg,
            lockExercisePicker = false,
            isUk = isUk,
            onDismiss = { showGoalSheet = false },
            onSave = { ex, cfg ->
                viewModel.saveExerciseGoal(ex, cfg)
                showGoalSheet = false
            },
            onRemove = { ex ->
                viewModel.removeExerciseGoal(ex)
                showGoalSheet = false
            }
        )
    }
}
