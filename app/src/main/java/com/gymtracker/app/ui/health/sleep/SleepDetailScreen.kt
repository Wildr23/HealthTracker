package com.gymtracker.app.ui.health.sleep

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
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
import androidx.health.connect.client.PermissionController
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gymtracker.app.R
import com.gymtracker.app.ui.theme.LocalAppSemanticColors
import com.gymtracker.app.ui.theme.ObsidianCard
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SleepDetailScreen(
    onBack: () -> Unit,
    viewModel: SleepDetailViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val sem = LocalAppSemanticColors.current
    val locale = Locale.getDefault()
    val dateFormatter = remember(locale) { DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale) }
    val timeFormatter = remember(locale) { DateTimeFormatter.ofPattern("HH:mm", locale) }
    val zone = remember { ZoneId.systemDefault() }
    val snackbarHostState = remember { SnackbarHostState() }

    var showHrOverlay by rememberSaveable { mutableStateOf(true) }
    var showRrOverlay by rememberSaveable { mutableStateOf(false) }
    var showSpo2Overlay by rememberSaveable { mutableStateOf(true) }
    var inspectorExpanded by rememberSaveable { mutableStateOf(false) }
    var showExportConfirm by rememberSaveable { mutableStateOf(false) }

    val exportSuccessMsg = stringResource(R.string.sleep_export_success)
    val exportFailedMsg = stringResource(R.string.sleep_export_failed)

    val writePermLauncher = rememberLauncherForActivityResult(
        contract = PermissionController.createRequestPermissionResultContract()
    ) { granted ->
        viewModel.refreshSleepWritePermission()
        val req = viewModel.sleepWritePermissions()
        if (req.isNotEmpty() && granted.containsAll(req)) {
            showExportConfirm = true
        }
    }

    LaunchedEffect(state.exportOutcome) {
        when (state.exportOutcome) {
            SleepExportOutcome.SUCCESS -> {
                snackbarHostState.showSnackbar(exportSuccessMsg)
                viewModel.clearExportOutcome()
            }
            SleepExportOutcome.FAILED -> {
                snackbarHostState.showSnackbar(exportFailedMsg)
                viewModel.clearExportOutcome()
            }
            null -> Unit
        }
    }

    if (showExportConfirm) {
        AlertDialog(
            onDismissRequest = { showExportConfirm = false },
            title = { Text(stringResource(R.string.sleep_export_dialog_title)) },
            text = { Text(stringResource(R.string.sleep_export_dialog_body)) },
            confirmButton = {
                Button(
                    onClick = {
                        showExportConfirm = false
                        viewModel.exportStagesToHealthConnect()
                    },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                ) {
                    Text(stringResource(R.string.sleep_export_dialog_confirm))
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showExportConfirm = false },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                ) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }

    Scaffold(
        containerColor = sem.bg,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.sleep_detail_title), fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.action_back))
                    }
                },
                actions = {
                    IconButton(
                        onClick = viewModel::refreshFromHealthConnect,
                        modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                    ) {
                        Icon(Icons.Default.Refresh, contentDescription = stringResource(R.string.action_refresh))
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = sem.navBar)
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                IconButton(
                    onClick = viewModel::selectPreviousNight,
                    modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                ) {
                    Icon(
                        Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                        contentDescription = stringResource(R.string.sleep_nav_prev_cd)
                    )
                }
                Text(
                    text = state.selectedDate.format(dateFormatter),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
                IconButton(
                    onClick = viewModel::selectNextNight,
                    enabled = state.canGoNext,
                    modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                ) {
                    Icon(
                        Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        contentDescription = stringResource(R.string.sleep_nav_next_cd)
                    )
                }
            }

            when (state.loadState) {
                SleepLoadState.LOADING -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
                SleepLoadState.ERROR -> Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(
                            text = state.errorMessage ?: stringResource(R.string.sleep_empty_desc),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.error
                        )
                        Button(
                            onClick = viewModel::refreshFromHealthConnect,
                            modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                        ) {
                            Text(stringResource(R.string.sleep_retry_cta))
                        }
                    }
                }
                SleepLoadState.EMPTY -> Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(
                            text = stringResource(R.string.sleep_empty_title),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = stringResource(R.string.sleep_empty_desc),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Button(
                            onClick = viewModel::refreshFromHealthConnect,
                            modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                        ) {
                            Text(stringResource(R.string.sleep_sync_hc_cta))
                        }
                    }
                }
                SleepLoadState.CONTENT -> {
                    val content = state.content ?: return@Column
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        item {
                            SleepSummaryCard(
                                content = content,
                                timeFormatter = timeFormatter,
                                zone = zone,
                                locale = locale,
                                onToggleComparison = viewModel::setComparisonMode
                            )
                        }
                        item {
                            ObsidianCard(modifier = Modifier.fillMaxWidth()) {
                                Column(
                                    modifier = Modifier.padding(16.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Text(
                                        text = stringResource(R.string.sleep_hypnogram_title),
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold
                                    )
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        FilterChip(
                                            selected = showHrOverlay,
                                            onClick = { showHrOverlay = !showHrOverlay },
                                            label = { Text(stringResource(R.string.sleep_overlay_hr), maxLines = 1) }
                                        )
                                        FilterChip(
                                            selected = showRrOverlay,
                                            onClick = { showRrOverlay = !showRrOverlay },
                                            label = { Text(stringResource(R.string.sleep_overlay_rr), maxLines = 1) }
                                        )
                                        FilterChip(
                                            selected = showSpo2Overlay,
                                            onClick = { showSpo2Overlay = !showSpo2Overlay },
                                            label = { Text(stringResource(R.string.sleep_overlay_spo2_drops), maxLines = 1) }
                                        )
                                    }
                                    SleepHypnogramChart(
                                        sleepStartEpochMs = content.sleepStartEpochMs,
                                        sleepEndEpochMs = content.sleepEndEpochMs,
                                        segments = content.segments,
                                        hrSamples = content.hrSamples,
                                        rrSamples = content.rrSamples,
                                        spo2Samples = content.spo2Samples,
                                        desatEvents = content.desatEvents,
                                        showHrOverlay = showHrOverlay,
                                        showRrOverlay = showRrOverlay,
                                        showSpo2DropsOverlay = showSpo2Overlay,
                                        locale = locale
                                    )
                                }
                            }
                        }
                        item {
                            BreathingAndSpo2Card(content = content, locale = locale)
                        }
                        item {
                            RawInspectorCard(
                                content = content,
                                expanded = inspectorExpanded,
                                locale = locale,
                                onToggleExpand = { inspectorExpanded = !inspectorExpanded },
                                onWriteClick = {
                                    val perms = viewModel.sleepWritePermissions()
                                    if (state.sleepWriteGranted || perms.isEmpty()) {
                                        showExportConfirm = true
                                    } else {
                                        writePermLauncher.launch(perms)
                                    }
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}
