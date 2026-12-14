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

    var showGoalSheet by rememberSaveable { mutableStateOf(false) }
    val selectedReportType = if (state.selectedPeriodDays <= 7) ReportPeriodType.WEEKLY else ReportPeriodType.MONTHLY
    var showReportHistory by rememberSaveable { mutableStateOf(false) }
    val chooserTitle = stringResource(R.string.insights_reports_title)
    val shareErrMsg = stringResource(R.string.settings_export_share_error)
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
            // Unified Period Switch (7D / Weekly | 30D / Monthly) — no duplicate Settings chip
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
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
            }

            // 1. Top 4 Plain-Language Pillar Status Cards (5-second scan)
            state.holisticSnapshot?.let { holistic ->
                item {
                    InsightsPillarStatusSection(
                        holistic = holistic,
                        isUk = isUk,
                        onOpenGymGoals = onOpenGymGoals,
                        onOpenSleepDetail = onOpenSleepDetail,
                        onOpenLabs = onOpenLabs,
                        onOpenFood = onOpenFood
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
                                StackOptimizationActionType.OPEN_FOOD -> onOpenFood()
                            }
                        }
                    )
                }
            }

            // 4. Structured Periodic Report Controls (synced with top 7D/30D period + Export PDF/MD)
            item {
                StructuredPeriodicReportControlsCard(
                    selectedType = selectedReportType,
                    isGenerating = state.isGeneratingReport,
                    onGenerate = { viewModel.generatePeriodicReport(selectedReportType, isUk) },
                    onCancel = { viewModel.cancelReportGeneration() },
                    onExportPdf = {
                        viewModel.exportReport(state.selectedPeriodDays, isPdf = true, isUk = isUk, chooserTitle = chooserTitle, shareErrorMsg = shareErrMsg)
                    },
                    onExportMd = {
                        viewModel.exportReport(state.selectedPeriodDays, isPdf = false, isUk = isUk, chooserTitle = chooserTitle, shareErrorMsg = shareErrMsg)
                    }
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
                val visibleReports = if (showReportHistory) filteredReports else filteredReports.take(1)
                itemsIndexed(visibleReports, key = { _, r -> r.id }) { idx, report ->
                    PeriodicReportV2Card(
                        report = report,
                        isUk = isUk,
                        initiallyExpanded = idx == 0,
                        onDelete = { viewModel.deleteReport(report.id) },
                        onActionRoute = routeHandler
                    )
                }
                if (filteredReports.size > 1) {
                    item(key = "insights_report_history_toggle") {
                        androidx.compose.material3.OutlinedButton(
                            onClick = { showReportHistory = !showReportHistory },
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 48.dp)
                        ) {
                            Text(
                                text = if (showReportHistory) {
                                    stringResource(R.string.insights_hide_report_history)
                                } else {
                                    stringResource(R.string.insights_view_report_history, filteredReports.size - 1)
                                }
                            )
                        }
                    }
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
