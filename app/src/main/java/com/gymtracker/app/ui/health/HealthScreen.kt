package com.gymtracker.app.ui.health

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.AccessibilityNew
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.Biotech
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.DocumentScanner
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FitnessCenter
import androidx.compose.material.icons.filled.Height
import androidx.compose.material.icons.filled.LocalHospital
import androidx.compose.material.icons.filled.MonitorWeight
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.Percent
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Straighten
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.filled.Watch
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.health.connect.client.PermissionController
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gymtracker.app.R
import com.gymtracker.app.data.db.BodyZone
import com.gymtracker.app.data.db.HealthEventEntity
import com.gymtracker.app.data.db.HealthEventType
import com.gymtracker.app.data.db.LabMarkerEntity
import com.gymtracker.app.data.db.LabReportEntity
import com.gymtracker.app.data.db.LabReportWithMarkers
import com.gymtracker.app.data.prefs.ScaleSourceMode
import com.gymtracker.app.domain.BodyCompositionMetric
import com.gymtracker.app.domain.GymReadinessDecision
import com.gymtracker.app.domain.BodyMetricRange
import com.gymtracker.app.domain.CheckupUrgency
import com.gymtracker.app.domain.LabPanelCategory
import com.gymtracker.app.domain.LabReferenceCatalog
import com.gymtracker.app.domain.MarkerZone
import com.gymtracker.app.domain.MetricDataPoint
import com.gymtracker.app.domain.ParsedLabReportDraft
import com.gymtracker.app.domain.PrEngine
import com.gymtracker.app.domain.ReadinessStatus
import com.gymtracker.app.domain.VitalsMetric
import java.io.File
import java.util.UUID
import com.gymtracker.app.ui.common.PhotoSourcePickerDialog
import com.gymtracker.app.ui.common.PrivateCameraCapture
import com.gymtracker.app.ui.common.formatDateShort
import com.gymtracker.app.ui.common.formatInstantShort
import com.gymtracker.app.ui.common.isUkrainianLocale
import com.gymtracker.app.ui.common.openWatchCompanionApp
import com.gymtracker.app.ui.common.resolveWatchSourceDisplayName
import com.gymtracker.app.ui.common.rememberPrivateCameraLauncher
import com.gymtracker.app.ui.components.BodyCompositionMetricChart
import com.gymtracker.app.ui.components.BodyMapCanvas
import com.gymtracker.app.ui.components.BodyMapMode
import com.gymtracker.app.ui.components.DailyHeartRateChart
import com.gymtracker.app.ui.components.LabMarkerTrendChart
import com.gymtracker.app.ui.components.VitalsTrendChart
import com.gymtracker.app.ui.health.sleep.SleepStageProportionBar
import com.gymtracker.app.ui.scale.ScaleBadgePill
import com.gymtracker.app.ui.scale.ScaleCompositionDashboardCard
import com.gymtracker.app.ui.scale.toDisplay
import com.gymtracker.app.ui.theme.CardElevated
import com.gymtracker.app.ui.theme.CoralEnergy
import com.gymtracker.app.ui.theme.ElectricBlue
import com.gymtracker.app.ui.theme.EmeraldRest
import com.gymtracker.app.ui.theme.GoldPr
import com.gymtracker.app.ui.theme.LocalAppSemanticColors
import com.gymtracker.app.ui.theme.ObsidianCard
import com.gymtracker.app.ui.theme.TealAccent
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HealthScreen(
    onOpenSleepDetail: (String?) -> Unit = {},
    onOpenWatchActivity: () -> Unit = {},
    onOpenXiaomiScale: () -> Unit = {},
    sharedEmrPath: String? = null,
    onSharedEmrPathHandled: () -> Unit = {},
    requestedTab: Int? = null,
    onRequestedTabConsumed: () -> Unit = {},
    syncTrigger: Int = 0,
    viewModel: HealthViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val isUk = isUkrainianLocale()
    val lifecycleOwner = LocalLifecycleOwner.current
    var selectedTab by rememberSaveable { mutableIntStateOf(0) }
    var medicalSubMode by rememberSaveable { mutableIntStateOf(0) } // 0 = Blood Labs, 1 = EMR & Visits
    var showBodyAnalyticsSheet by rememberSaveable { mutableStateOf(false) }
    var showBodyStatsSheet by rememberSaveable { mutableStateOf(false) }
    var queuedSharedPath by rememberSaveable { mutableStateOf<String?>(null) }
    val snackbarHostState = remember { SnackbarHostState() }
    val savedMsg = stringResource(R.string.health_stats_saved)
    val copiedMsg = stringResource(R.string.health_checkup_copied)
    val briefCopiedMsg = stringResource(R.string.health_emr_brief_copied)
    val rxAddedMsg = stringResource(R.string.health_emr_rx_added_snackbar)
    val openAttachErrMsg = stringResource(R.string.health_open_attachment_error)
    val scope = rememberCoroutineScope()

    val openAttachmentSafe: (String) -> Unit = { path ->
        if (!viewModel.openAttachment(path)) {
            scope.launch { snackbarHostState.showSnackbar(openAttachErrMsg) }
        }
    }

    LaunchedEffect(requestedTab) {
        if (requestedTab != null && requestedTab in 0..2) {
            selectedTab = requestedTab
            if (requestedTab == 1) medicalSubMode = 0
            onRequestedTabConsumed()
        }
    }

    LaunchedEffect(syncTrigger) {
        if (syncTrigger > 0) {
            viewModel.syncVitalsFromWatch()
        }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> {
                    viewModel.onHealthResumed()
                    viewModel.syncVitalsOnResume()
                }
                Lifecycle.Event.ON_STOP -> viewModel.onHealthStopped()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(sharedEmrPath) {
        if (!sharedEmrPath.isNullOrBlank()) {
            queuedSharedPath = sharedEmrPath
            if (state.emrBiometricLockEnabled && !state.emrSessionUnlocked) {
                selectedTab = 1
                medicalSubMode = 1
            }
            onSharedEmrPathHandled()
        }
    }

    LaunchedEffect(queuedSharedPath, state.emrBiometricLockEnabled, state.emrSessionUnlocked) {
        val path = queuedSharedPath
        if (!path.isNullOrBlank() && (!state.emrBiometricLockEnabled || state.emrSessionUnlocked)) {
            queuedSharedPath = null
            viewModel.scanVaultFile(path)
        }
    }

    LaunchedEffect(state.pendingOcrRouteTab) {
        val routeTab = state.pendingOcrRouteTab
        if (routeTab != null) {
            selectedTab = 1
            medicalSubMode = if (routeTab == 2) 1 else 0
            viewModel.consumePendingOcrRouteTab()
        }
    }

    LaunchedEffect(state.labImportMessage) {
        val msg = state.labImportMessage
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg)
            viewModel.clearLabImportMessage()
        }
    }

    LaunchedEffect(state.savedBannerVisible) {
        if (state.savedBannerVisible) {
            snackbarHostState.showSnackbar(savedMsg)
            viewModel.clearSavedBanner()
        }
    }

    LaunchedEffect(state.rxAddedBannerVisible) {
        if (state.rxAddedBannerVisible) {
            snackbarHostState.showSnackbar(rxAddedMsg)
            viewModel.clearRxAddedBanner()
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        TabRow(
            selectedTabIndex = selectedTab.coerceIn(0, 2),
            containerColor = MaterialTheme.colorScheme.background
        ) {
            TabLabel(selectedTab == 0, { selectedTab = 0 }, stringResource(R.string.health_tab_vitals_body))
            TabLabel(selectedTab == 1, { selectedTab = 1 }, stringResource(R.string.health_tab_medical_labs))
            TabLabel(selectedTab == 2, { selectedTab = 2 }, stringResource(R.string.health_tab_journal_pain))
        }

        SnackbarHost(snackbarHostState)

        // Single unified biometric lock ONLY on Medical & Labs (tab 1); Journal & Pain (tab 2) is unlocked for 2-tap logging
        val isProtectedTabLocked = state.emrBiometricLockEnabled && !state.emrSessionUnlocked && selectedTab == 1

        when {
            isProtectedTabLocked -> EmrBiometricLockCard(
                onUnlocked = viewModel::unlockEmrSession,
                onUnlockError = { err -> scope.launch { snackbarHostState.showSnackbar(err) } }
            )
            selectedTab == 0 -> VitalsReadinessTab(
                state = state,
                isUk = isUk,
                onPermissionsGranted = viewModel::refreshHcPermissionsAndSync,
                permissionsToRequest = viewModel::permissionsToRequest,
                onSelectMetric = viewModel::selectVitalsMetric,
                onSelectDays = viewModel::selectVitalsDays,
                onOpenLabs = {
                    selectedTab = 1
                    medicalSubMode = 0
                },
                onOpenSleepDetail = onOpenSleepDetail,
                onOpenWatchActivity = onOpenWatchActivity,
                onOpenXiaomiScale = onOpenXiaomiScale,
                onSyncScaleHc = viewModel::syncScaleFromHealthConnect,
                onOpenBodyAnalytics = { showBodyAnalyticsSheet = true },
                onOpenBodyStats = { showBodyStatsSheet = true }
            )
            selectedTab == 1 -> Column(modifier = Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = medicalSubMode == 0,
                        onClick = { medicalSubMode = 0 },
                        label = { Text(stringResource(R.string.health_tab_labs), maxLines = 1) }
                    )
                    FilterChip(
                        selected = medicalSubMode == 1,
                        onClick = { medicalSubMode = 1 },
                        label = { Text(stringResource(R.string.health_emr_sub_visits), maxLines = 1) }
                    )
                }
                if (medicalSubMode == 0) {
                    LabsAndCheckupTab(
                        state = state,
                        isUk = isUk,
                        onCopyCheckupList = {
                            scope.launch { snackbarHostState.showSnackbar(copiedMsg) }
                        },
                        onSaveReport = viewModel::saveLabReport,
                        onDeleteReport = viewModel::deleteLabReport,
                        onScanLabUri = viewModel::scanLabUri,
                        onImportArchiveUri = viewModel::importLabMarkdownArchiveUri,
                        onImportAttachment = viewModel::importAttachmentForVisit,
                        onCameraError = { err -> scope.launch { snackbarHostState.showSnackbar(err) } },
                        onOpenAttachment = openAttachmentSafe,
                        onDismissLabDraft = viewModel::dismissLabDraft,
                        onClearLabDraftAfterSave = viewModel::clearLabDraftAfterSave,
                        onSwitchDraftToVisit = viewModel::switchPendingLabDraftToVisit,
                        onEnhanceLabDraftWithGemini = { path -> viewModel.enhanceLabDraftWithGeminiVision(path) },
                        onConfirmArchiveImport = { drafts -> viewModel.confirmImportLabArchive(drafts, isUk) },
                        onDismissArchiveImport = viewModel::dismissLabArchiveDrafts
                    )
                } else {
                    EmrMedicalCardContent(
                        state = state,
                        isUk = isUk,
                        onScanUri = viewModel::scanPickedUri,
                        onImportAttachment = viewModel::importAttachmentForVisit,
                        onCameraError = { err -> scope.launch { snackbarHostState.showSnackbar(err) } },
                        onOpenAttachment = openAttachmentSafe,
                        onSaveVisit = viewModel::saveVisitWithPrescriptions,
                        onDeleteVisit = viewModel::deleteVisit,
                        onUpdateCaseStatus = viewModel::updateMedicalCaseStatus,
                        onSaveCase = viewModel::saveMedicalCase,
                        onDeleteCase = viewModel::deleteMedicalCase,
                        onImportRxToStack = viewModel::importPrescriptionToStack,
                        onDeleteRx = viewModel::deletePrescription,
                        onSaveAllergy = viewModel::saveAllergy,
                        onDeleteAllergy = viewModel::deleteAllergy,
                        onBuildDoctorBrief = { viewModel.buildDoctorBrief(isUk) },
                        onBriefCopied = { scope.launch { snackbarHostState.showSnackbar(briefCopiedMsg) } },
                        onEvaluateDraftAlerts = viewModel::evaluateDraftAlerts,
                        onDismissOcrDraft = viewModel::dismissOcrDraft,
                        onClearOcrDraftAfterSave = viewModel::clearOcrDraftAfterSave,
                        onSwitchDraftToLab = viewModel::switchPendingVisitDraftToLab,
                        onEnhanceOcrWithGemini = { path -> viewModel.enhanceVisitDraftWithGeminiVision(path) },
                        onRunDeepMedicalAi = { viewModel.runDeepMedicalAnalysis(isUk) },
                        onDismissDeepMedicalAi = viewModel::dismissDeepMedicalAnalysis
                    )
                }
            }
            else -> PainAndJournalTab(
                state = state,
                isUk = isUk,
                onLogPain = viewModel::logBodyPain,
                onDeletePain = viewModel::deletePainLog,
                onSaveEvent = viewModel::saveHealthEvent,
                onCloseEvent = viewModel::closeHealthEvent,
                onDeleteEvent = viewModel::deleteHealthEvent
            )
        }
    }

    if (showBodyAnalyticsSheet) {
        ModalBottomSheet(
            onDismissRequest = { showBodyAnalyticsSheet = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ) {
            Box(modifier = Modifier.height(600.dp)) {
                BodyAnalyticsTab(
                    state = state,
                    onSelectMetric = viewModel::selectMetric,
                    onSelectRange = viewModel::selectRange,
                    onToggleOverlay = viewModel::toggleWeightOverlay,
                    onAddWeight = { kg, date -> viewModel.addBodyWeight(kg, date) },
                    onToggleOutlier = viewModel::toggleOutlier,
                    onDeleteWeight = viewModel::deleteBodyWeight
                )
            }
        }
    }

    if (showBodyStatsSheet) {
        ModalBottomSheet(
            onDismissRequest = { showBodyStatsSheet = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ) {
            Box(modifier = Modifier.height(600.dp)) {
                BodyStatsFormTab(
                    state = state,
                    onSave = { kg, fat, waist, chest, arms, forearms, shoulders, hips, thighs, calves, neck, heightCm ->
                        viewModel.saveBodyStats(kg, fat, waist, chest, arms, forearms, shoulders, hips, thighs, calves, neck, heightCm)
                        showBodyStatsSheet = false
                    }
                )
            }
        }
    }
}

@Composable
private fun TabLabel(selected: Boolean, onClick: () -> Unit, label: String) {
    androidx.compose.material3.Tab(
        selected = selected,
        onClick = onClick,
        text = { Text(label, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis) }
    )
}

@Composable
private fun VitalsReadinessTab(
    state: HealthUiState,
    isUk: Boolean,
    onPermissionsGranted: () -> Unit,
    permissionsToRequest: () -> Set<String>,
    onSelectMetric: (VitalsMetric) -> Unit,
    onSelectDays: (Int) -> Unit,
    onOpenLabs: () -> Unit,
    onOpenSleepDetail: (String?) -> Unit,
    onOpenWatchActivity: () -> Unit,
    onOpenXiaomiScale: () -> Unit,
    onSyncScaleHc: () -> Unit,
    onOpenBodyAnalytics: () -> Unit,
    onOpenBodyStats: () -> Unit
) {
    val context = LocalContext.current
    val watchDisplayName = remember(context, state.watchSourcePackage) {
        resolveWatchSourceDisplayName(context, state.watchSourcePackage)
    }
    var showIntradayHrMode by rememberSaveable { mutableStateOf(false) }
    val permLauncher = rememberLauncherForActivityResult(
        contract = PermissionController.createRequestPermissionResultContract()
    ) {
        onPermissionsGranted()
    }
    val readiness = state.readiness
    val statusColor = when (readiness.status) {
        ReadinessStatus.PEAK -> EmeraldRest
        ReadinessStatus.GOOD -> ElectricBlue
        ReadinessStatus.MODERATE -> GoldPr
        ReadinessStatus.LOW -> CoralEnergy
        ReadinessStatus.UNAVAILABLE -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    val statusText = when (readiness.status) {
        ReadinessStatus.PEAK -> stringResource(R.string.health_readiness_peak)
        ReadinessStatus.GOOD -> stringResource(R.string.health_readiness_good)
        ReadinessStatus.MODERATE -> stringResource(R.string.health_readiness_mod)
        ReadinessStatus.LOW -> stringResource(R.string.health_readiness_low)
        ReadinessStatus.UNAVAILABLE -> stringResource(R.string.health_readiness_unavailable)
    }

    val filteredVitals = remember(state.vitals, state.selectedVitalsDays) {
        val cutoff = LocalDate.now().minusDays((state.selectedVitalsDays - 1).toLong())
        state.vitals.filter { !it.date.isBefore(cutoff) }
    }
    val points = remember(filteredVitals, state.dailyHrByDate, state.selectedVitalsMetric, state.selectedVitalsDays) {
        if (state.selectedVitalsMetric == VitalsMetric.DAILY_HR) {
            val cutoff = LocalDate.now().minusDays((state.selectedVitalsDays - 1).toLong())
            state.dailyHrByDate.entries
                .filter { !it.key.isBefore(cutoff) }
                .sortedBy { it.key }
                .map { it.key to it.value.avgBpm.toDouble() }
        } else {
            filteredVitals.mapNotNull { v ->
                val value = when (state.selectedVitalsMetric) {
                    VitalsMetric.SLEEP_HOURS -> v.sleepMinutes?.let { it / 60.0 }
                    VitalsMetric.DAILY_HR -> null
                    VitalsMetric.RESTING_HR -> v.restingHr?.toDouble()
                    VitalsMetric.SPO2_PCT -> v.spo2Avg
                    VitalsMetric.RESPIRATORY_RATE -> v.respiratoryRateAvg
                    VitalsMetric.WRIST_TEMP_C -> v.wristTempDeltaC
                } ?: return@mapNotNull null
                v.date to value
            }
        }
    }
    val baseline = when (state.selectedVitalsMetric) {
        VitalsMetric.SLEEP_HOURS -> readiness.avgSleep7dMinutes?.let { it / 60.0 }
        VitalsMetric.DAILY_HR -> readiness.liveHrBaselineBpm
        VitalsMetric.RESTING_HR -> readiness.baselineRhr14d
        VitalsMetric.RESPIRATORY_RATE -> readiness.baselineRespiratoryRate14d
        else -> null
    }
    val unitStr = when (state.selectedVitalsMetric) {
        VitalsMetric.SLEEP_HOURS -> "h"
        VitalsMetric.DAILY_HR, VitalsMetric.RESTING_HR -> "bpm"
        VitalsMetric.SPO2_PCT -> "%"
        VitalsMetric.RESPIRATORY_RATE -> "br/m"
        VitalsMetric.WRIST_TEMP_C -> "°C"
    }
    val metricColor = when (state.selectedVitalsMetric) {
        VitalsMetric.SLEEP_HOURS -> ElectricBlue
        VitalsMetric.DAILY_HR, VitalsMetric.RESTING_HR -> CoralEnergy
        VitalsMetric.SPO2_PCT -> TealAccent
        VitalsMetric.RESPIRATORY_RATE -> EmeraldRest
        VitalsMetric.WRIST_TEMP_C -> GoldPr
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (state.isSyncingVitals) {
            item { LinearProgressIndicator(modifier = Modifier.fillMaxWidth()) }
        }

        // 1. Morning Readiness Hero Card
        item {
            ObsidianCard(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center, modifier = Modifier.size(60.dp)) {
                            CircularProgressIndicator(
                                progress = { ((readiness.score0To100 ?: 0) / 100f).coerceIn(0f, 1f) },
                                color = statusColor,
                                trackColor = CardElevated,
                                strokeWidth = 6.dp,
                                strokeCap = StrokeCap.Round,
                                modifier = Modifier.fillMaxSize()
                            )
                            Text(
                                text = readiness.score0To100?.let { "$it%" } ?: "—",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.ExtraBold,
                                color = statusColor
                            )
                        }
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                text = stringResource(R.string.health_readiness_title),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = readiness.describeActiveInputs(isUk),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                ScaleBadgePill(text = statusText, color = statusColor)
                                Surface(
                                    shape = RoundedCornerShape(999.dp),
                                    color = ElectricBlue.copy(alpha = 0.14f),
                                    onClick = { openWatchCompanionApp(context, state.watchSourcePackage) }
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Watch,
                                            contentDescription = null,
                                            tint = ElectricBlue,
                                            modifier = Modifier.size(12.dp)
                                        )
                                        Text(
                                            text = watchDisplayName,
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.SemiBold,
                                            color = ElectricBlue,
                                            maxLines = 1
                                        )
                                    }
                                }
                            }
                        }
                    }

                    readiness.gymDecision?.let { decision ->
                        val sem = LocalAppSemanticColors.current
                        val (decColor, decLabelRes) = when (decision) {
                            GymReadinessDecision.GREEN_PUSH -> sem.statusGood to R.string.readiness_decision_green
                            GymReadinessDecision.AMBER_AUTOREGULATE -> sem.statusCaution to R.string.readiness_decision_amber
                            GymReadinessDecision.RED_RECOVERY -> sem.statusAlert to R.string.readiness_decision_red
                        }
                        val rationale = if (isUk) readiness.gymDecisionRationaleUk else readiness.gymDecisionRationaleEn
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = decColor.copy(alpha = 0.14f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Box(
                                        Modifier
                                            .size(8.dp)
                                            .clip(CircleShape)
                                            .background(decColor)
                                    )
                                    Text(
                                        text = stringResource(decLabelRes),
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = decColor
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

                    readiness.signals.forEach { sig ->
                        val c = if (sig.isWarning) GoldPr else EmeraldRest
                        Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                            Text(
                                text = if (isUk) sig.titleUk else sig.titleEn,
                                style = MaterialTheme.typography.labelLarge,
                                color = c,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = if (isUk) sig.detailUk else sig.detailEn,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }

        // 1b. Sleep Architecture Preview Card
        item {
            val latestSleepRow = remember(state.vitals) {
                state.vitals.lastOrNull { it.deletedAt == null && (it.sleepMinutes != null || it.sleepStagesJson != null) }
            }
            ObsidianCard(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = stringResource(R.string.health_sleep_preview_title),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        TextButton(
                            onClick = { onOpenSleepDetail(latestSleepRow?.date?.toString()) },
                            modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                        ) {
                            Text(stringResource(R.string.health_sleep_details_btn))
                        }
                    }
                    if (latestSleepRow != null) {
                        val mins = latestSleepRow.sleepMinutes ?: (
                            (latestSleepRow.sleepDeepMinutes ?: 0) +
                                (latestSleepRow.sleepLightMinutes ?: 0) +
                                (latestSleepRow.sleepRemMinutes ?: 0)
                            )
                        val deep = latestSleepRow.sleepDeepMinutes ?: 0
                        val light = latestSleepRow.sleepLightMinutes ?: mins
                        val rem = latestSleepRow.sleepRemMinutes ?: 0
                        val awake = latestSleepRow.sleepAwakeMinutes ?: 0
                        val actTotal = (deep + light + rem).coerceAtLeast(1)
                        val restPct = ((deep + rem) * 100.0 / actTotal).roundToInt()
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Text(
                                text = stringResource(R.string.sleep_duration_hm, mins / 60, mins % 60),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )
                            latestSleepRow.sleepEfficiencyPct?.let { eff ->
                                Text(
                                    text = stringResource(R.string.sleep_efficiency_label, eff.roundToInt()),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                            if (deep + rem > 0) {
                                Text(
                                    text = "Deep+REM $restPct%",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        SleepStageProportionBar(
                            deepMin = deep,
                            lightMin = light,
                            remMin = rem,
                            awakeMin = awake
                        )
                    } else {
                        Text(
                            text = stringResource(R.string.health_sleep_preview_empty),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        // 2. Single Unified Trends Chart Card (Today Intraday HR OR Multi-day Vitals Trends)
        item {
            val todaySamples = state.todayHrSamples
            val latestSample = todaySamples.maxByOrNull { it.time }
            val dayAvg = todaySamples.takeIf { it.isNotEmpty() }?.map { it.bpm }?.average()?.roundToInt()
            val dayMin = todaySamples.minOfOrNull { it.bpm }
            val dayMax = todaySamples.maxOfOrNull { it.bpm }
            val timeFmt = remember { DateTimeFormatter.ofPattern("HH:mm") }
            val zone = remember { ZoneId.systemDefault() }

            ObsidianCard(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        FilterChip(
                            selected = showIntradayHrMode,
                            onClick = { showIntradayHrMode = true },
                            label = { Text(stringResource(R.string.health_vitals_trend_today_hr), maxLines = 1) }
                        )
                        VitalsMetric.entries.forEach { vm ->
                            FilterChip(
                                selected = !showIntradayHrMode && state.selectedVitalsMetric == vm,
                                onClick = {
                                    showIntradayHrMode = false
                                    onSelectMetric(vm)
                                },
                                label = { Text(stringResource(vitalsMetricLabelRes(vm)), maxLines = 1) }
                            )
                        }
                    }

                    if (showIntradayHrMode) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column {
                                Text(
                                    text = latestSample?.let { "${it.bpm} ${stringResource(R.string.unit_bpm)}" } ?: "—",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = latestSample?.let {
                                        "${stringResource(R.string.health_vitals_hr_latest)} • ${it.time.atZone(zone).toLocalTime().format(timeFmt)}"
                                    } ?: stringResource(R.string.health_vitals_hr_latest),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Column {
                                Text(
                                    text = dayAvg?.let { "$it ${stringResource(R.string.unit_bpm)}" } ?: "—",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = stringResource(R.string.health_vitals_hr_avg),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Column {
                                Text(
                                    text = if (dayMin != null && dayMax != null) "$dayMin–$dayMax" else "—",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = stringResource(R.string.health_vitals_hr_range),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        if (todaySamples.isNotEmpty()) {
                            DailyHeartRateChart(
                                samples = todaySamples,
                                baselineBpm = readiness.liveHrBaselineBpm,
                                hrMax = state.hrMax
                            )
                        } else {
                            Text(
                                text = stringResource(R.string.health_vitals_today_hr_empty),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    } else {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf(7, 30, 90).forEach { days ->
                                FilterChip(
                                    selected = state.selectedVitalsDays == days,
                                    onClick = { onSelectDays(days) },
                                    label = { Text("${days}D", maxLines = 1) }
                                )
                            }
                        }

                        if (points.isNotEmpty()) {
                            VitalsTrendChart(
                                points = points,
                                baselineValue = baseline,
                                lineColor = metricColor,
                                unitLabel = unitStr
                            )
                            if (state.selectedVitalsMetric == VitalsMetric.RESTING_HR && state.isRhrEstimated) {
                                Text(
                                    text = stringResource(R.string.health_vitals_rhr_estimated_note),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        } else {
                            val hcPerm = state.hcPermState
                            val missingSpecificPerm = hcPerm != null && when (state.selectedVitalsMetric) {
                                VitalsMetric.WRIST_TEMP_C -> !hcPerm.skinTempReadGranted && !hcPerm.bodyTempReadGranted
                                VitalsMetric.RESPIRATORY_RATE -> !hcPerm.respiratoryRateReadGranted
                                else -> !hcPerm.coreReadGranted
                            }
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                val noteText = when {
                                    missingSpecificPerm -> stringResource(R.string.health_vitals_perm_missing_note)
                                    state.selectedVitalsMetric == VitalsMetric.WRIST_TEMP_C -> stringResource(R.string.health_vitals_temp_ohealth_note)
                                    else -> stringResource(R.string.health_vitals_no_data)
                                }
                                Text(
                                    text = noteText,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                if (missingSpecificPerm) {
                                    OutlinedButton(
                                        onClick = {
                                            val req = permissionsToRequest()
                                            if (req.isNotEmpty()) permLauncher.launch(req)
                                        },
                                        shape = RoundedCornerShape(14.dp)
                                    ) {
                                        Text(stringResource(R.string.health_vitals_grant_perm_btn))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // 3. Body Composition & Weight Section (with direct Weigh-In Scale CTA + Watch Activity link + Analytics/Stats)
        item {
            val latestKg = state.latestStats?.kg
            val latestFat = state.latestStats?.fatPercent
            ObsidianCard(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Default.MonitorWeight, contentDescription = null, tint = ElectricBlue)
                            Text(
                                text = stringResource(R.string.health_body_section_title),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        if (latestKg != null) {
                            Text(
                                text = buildString {
                                    append("${PrEngine.formatKg(latestKg)} ${stringResource(R.string.unit_kg)}")
                                    latestFat?.let { append(" • ${String.format(Locale.US, "%.1f%%", it)}") }
                                },
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = ElectricBlue
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (state.scaleSourceMode == ScaleSourceMode.HEALTH_CONNECT) {
                            Button(
                                onClick = onSyncScaleHc,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .defaultMinSize(minHeight = 48.dp)
                            ) {
                                Icon(Icons.Default.Sync, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(stringResource(R.string.scale_action_sync_hc), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        } else {
                            Button(
                                onClick = onOpenXiaomiScale,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .defaultMinSize(minHeight = 48.dp)
                            ) {
                                Icon(Icons.Default.MonitorWeight, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(stringResource(R.string.scale_action_weigh_in), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                        OutlinedButton(
                            onClick = onOpenWatchActivity,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .weight(1f)
                                .defaultMinSize(minHeight = 48.dp)
                        ) {
                            Icon(Icons.Default.Watch, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(R.string.health_watch_activity_cta), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = onOpenBodyAnalytics,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .weight(1f)
                                .defaultMinSize(minHeight = 48.dp)
                        ) {
                            Text(stringResource(R.string.health_body_sub_analytics), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        OutlinedButton(
                            onClick = onOpenBodyStats,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .weight(1f)
                                .defaultMinSize(minHeight = 48.dp)
                        ) {
                            Text(stringResource(R.string.health_body_tape_stats_btn), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }

        // 3. Quick Checkup Summary Card
        item {
            ObsidianCard(onClick = onOpenLabs, modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Icon(Icons.Default.Biotech, contentDescription = null, tint = ElectricBlue)
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.health_checkup_title),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = if (state.checkupPlan.dueNowCount > 0) {
                                stringResource(R.string.health_checkup_due_badge, state.checkupPlan.dueNowCount)
                            } else {
                                stringResource(R.string.health_checkup_all_ok)
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = if (state.checkupPlan.dueNowCount > 0) GoldPr else EmeraldRest
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LabsAndCheckupTab(
    state: HealthUiState,
    isUk: Boolean,
    onCopyCheckupList: () -> Unit,
    onSaveReport: (LabReportEntity, List<LabMarkerEntity>) -> Unit,
    onDeleteReport: (Long) -> Unit,
    onScanLabUri: (Uri, File?) -> Unit,
    onImportArchiveUri: (Uri) -> Unit,
    onImportAttachment: (Uri, File?, (String) -> Unit) -> Unit,
    onCameraError: (String) -> Unit = {},
    onOpenAttachment: (String) -> Unit,
    onDismissLabDraft: () -> Unit,
    onClearLabDraftAfterSave: () -> Unit = onDismissLabDraft,
    onSwitchDraftToVisit: () -> Unit,
    onEnhanceLabDraftWithGemini: (String?) -> Unit = {},
    onConfirmArchiveImport: (List<ParsedLabReportDraft>) -> Unit,
    onDismissArchiveImport: () -> Unit
) {
    val clipboard = LocalClipboardManager.current
    var prepExpanded by rememberSaveable { mutableStateOf(false) }
    var showAddLabEditor by rememberSaveable { mutableStateOf(false) }
    var editingReportId by rememberSaveable { mutableStateOf<Long?>(null) }
    var trendMarkerCode by rememberSaveable { mutableStateOf<String?>(null) }
    var pendingDeleteReportId by rememberSaveable { mutableStateOf<Long?>(null) }
    var showScanLabSourceDialog by rememberSaveable { mutableStateOf(false) }
    val editingReport = remember(state.labReports, editingReportId) {
        val id = editingReportId ?: return@remember null
        state.labReports.firstOrNull { it.report.id == id }
    }

    val scanLabPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) onScanLabUri(uri, null)
    }
    val scanLabCameraLauncher = rememberPrivateCameraLauncher(
        onPhotoCaptured = { uri, file -> onScanLabUri(uri, file) },
        onError = onCameraError
    )
    val importMdPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) onImportArchiveUri(uri)
    }

    val plan = state.checkupPlan

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (state.isOcrScanning) {
            item {
                ObsidianCard(highlightedBorder = ElectricBlue, modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(stringResource(R.string.health_emr_ocr_scanning), style = MaterialTheme.typography.labelLarge)
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    }
                }
            }
        }

        // 1. Smart Preventive Checkup Card + Quick Scan / Add / Import Actions
        item {
            ObsidianCard(
                highlightedBorder = if (plan.dueNowCount > 0) GoldPr else null,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Default.Biotech, contentDescription = null, tint = ElectricBlue)
                            Text(
                                text = stringResource(R.string.health_checkup_title),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        ScaleBadgePill(
                            text = if (plan.dueNowCount > 0) stringResource(R.string.health_checkup_due_badge, plan.dueNowCount)
                            else stringResource(R.string.health_checkup_all_ok),
                            color = if (plan.dueNowCount > 0) GoldPr else EmeraldRest
                        )
                    }

                    plan.items.forEach { item ->
                        val col = when (item.urgency) {
                            CheckupUrgency.DUE_NOW -> CoralEnergy
                            CheckupUrgency.SOON_30D -> GoldPr
                            CheckupUrgency.UP_TO_DATE -> EmeraldRest
                        }
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = if (isUk) item.titleUk else item.titleEn,
                                style = MaterialTheme.typography.labelLarge,
                                color = col,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = if (isUk) item.reasonUk else item.reasonEn,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    HorizontalDivider()
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { prepExpanded = !prepExpanded }
                            .padding(vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = stringResource(R.string.health_checkup_prep_title),
                            style = MaterialTheme.typography.labelLarge,
                            color = ElectricBlue,
                            fontWeight = FontWeight.SemiBold
                        )
                        Icon(
                            imageVector = if (prepExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                            contentDescription = null,
                            tint = ElectricBlue
                        )
                    }
                    AnimatedVisibility(visible = prepExpanded) {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            val list = if (isUk) plan.prepChecklist48hUk else plan.prepChecklist48hEn
                            list.forEach { line ->
                                Text(
                                    text = line,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }

                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = { showScanLabSourceDialog = true },
                            shape = RoundedCornerShape(16.dp)
                        ) {
                            Icon(Icons.Default.DocumentScanner, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(R.string.health_labs_scan_btn), maxLines = 1)
                        }
                        OutlinedButton(
                            onClick = {
                                editingReportId = null
                                showAddLabEditor = true
                            },
                            shape = RoundedCornerShape(16.dp)
                        ) {
                            Text(stringResource(R.string.health_labs_add_btn), maxLines = 1)
                        }
                        OutlinedButton(
                            onClick = { importMdPicker.launch(arrayOf("text/*", "application/octet-stream", "*/*")) },
                            shape = RoundedCornerShape(16.dp)
                        ) {
                            Text(stringResource(R.string.health_labs_import_md_btn), maxLines = 1)
                        }
                        OutlinedButton(
                            onClick = {
                                val text = if (isUk) plan.exportTextUk else plan.exportTextEn
                                clipboard.setText(AnnotatedString(text))
                                onCopyCheckupList()
                            },
                            shape = RoundedCornerShape(16.dp)
                        ) {
                            Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(R.string.health_checkup_copy_btn), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }

        // 2. Saved Lab Reports
        if (state.labReports.isEmpty()) {
            item {
                ObsidianCard(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = stringResource(R.string.health_labs_empty),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(16.dp)
                    )
                }
            }
        } else {
            items(state.labReports, key = { it.report.id }) { rwm ->
                ObsidianCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "${formatDateShort(rwm.report.reportDate)}${rwm.report.labName?.let { " • $it" }.orEmpty()}",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold
                                )
                                rwm.report.notes?.takeIf { it.isNotBlank() }?.let { n ->
                                    Text(n, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                IconButton(onClick = { editingReportId = rwm.report.id }) {
                                    Icon(Icons.Default.Edit, contentDescription = stringResource(R.string.health_labs_edit_title))
                                }
                                IconButton(onClick = { pendingDeleteReportId = rwm.report.id }) {
                                    Icon(Icons.Default.Delete, contentDescription = stringResource(R.string.action_delete))
                                }
                            }
                        }

                        rwm.report.attachmentPath?.takeIf { it.isNotBlank() }?.let { path ->
                            AssistChip(
                                onClick = { onOpenAttachment(path) },
                                leadingIcon = { Icon(Icons.Default.AttachFile, contentDescription = null, modifier = Modifier.size(15.dp)) },
                                label = {
                                    val name = File(path).name.take(22).ifBlank { "PDF / Photo" }
                                    Text(name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            )
                        }

                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            rwm.markers.forEach { m ->
                                val zone = LabReferenceCatalog.evaluateZoneForSex(
                                    code = m.markerCode,
                                    value = m.value,
                                    labMin = m.labRefMin,
                                    labMax = m.labRefMax,
                                    optMin = m.athleteOptMin,
                                    optMax = m.athleteOptMax,
                                    isMale = state.isMale
                                )
                                val chipColor = when (zone) {
                                    MarkerZone.OPTIMAL -> EmeraldRest
                                    MarkerZone.BELOW_OPT, MarkerZone.ABOVE_OPT -> ElectricBlue
                                    MarkerZone.BELOW_LAB, MarkerZone.ABOVE_LAB -> CoralEnergy
                                }
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = chipColor.copy(alpha = 0.16f),
                                    onClick = { trendMarkerCode = m.markerCode }
                                ) {
                                    Text(
                                        text = "${m.markerName}: ${m.value} ${m.unit}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = chipColor,
                                        fontWeight = FontWeight.SemiBold,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    val pendingLabDraft = state.pendingLabDraft
    if (showAddLabEditor || editingReport != null || pendingLabDraft != null) {
        LabReportEditorDialog(
            editingReport = editingReport,
            ocrDraft = pendingLabDraft,
            ocrAttachmentPath = state.pendingLabAttachmentPath,
            ocrError = state.pendingOcrError,
            isScanningOcr = state.isOcrScanning,
            hasGeminiApiKey = state.hasGeminiApiKey,
            isUk = isUk,
            isMale = state.isMale,
            onImportAttachment = onImportAttachment,
            onScanUri = onScanLabUri,
            onEnhanceWithGemini = onEnhanceLabDraftWithGemini,
            onSwitchToVisit = if (pendingLabDraft != null && pendingLabDraft.rawText.isNotBlank()) {
                onSwitchDraftToVisit
            } else null,
            onDismiss = {
                showAddLabEditor = false
                editingReportId = null
                if (pendingLabDraft != null) onDismissLabDraft()
            },
            onSave = { report, markers ->
                onSaveReport(report, markers)
                showAddLabEditor = false
                editingReportId = null
                if (pendingLabDraft != null) onClearLabDraftAfterSave()
            }
        )
    }

    if (state.pendingLabArchiveDrafts.isNotEmpty()) {
        val archiveDrafts = state.pendingLabArchiveDrafts
        AlertDialog(
            onDismissRequest = onDismissArchiveImport,
            title = { Text(stringResource(R.string.health_labs_archive_dialog_title)) },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    archiveDrafts.forEach { d ->
                        Text(
                            text = "• ${formatDateShort(d.reportDate)}${d.labName?.let { " • $it" }.orEmpty()} (${d.markers.size})",
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            },
            confirmButton = {
                Button(onClick = { onConfirmArchiveImport(archiveDrafts) }) {
                    Text(stringResource(R.string.health_labs_archive_import_btn, archiveDrafts.size))
                }
            },
            dismissButton = {
                TextButton(onClick = onDismissArchiveImport) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }

    trendMarkerCode?.let { code ->
        LabMarkerTrendDialog(
            code = code,
            state = state,
            isUk = isUk,
            onDismiss = { trendMarkerCode = null }
        )
    }

    pendingDeleteReportId?.let { id ->
        AlertDialog(
            onDismissRequest = { pendingDeleteReportId = null },
            title = { Text(stringResource(R.string.action_confirm_delete_title)) },
            text = { Text(stringResource(R.string.action_confirm_delete_body)) },
            confirmButton = {
                TextButton(onClick = {
                    onDeleteReport(id)
                    pendingDeleteReportId = null
                }) {
                    Text(stringResource(R.string.action_delete), color = CoralEnergy)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDeleteReportId = null }) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }

    if (showScanLabSourceDialog) {
        PhotoSourcePickerDialog(
            title = stringResource(R.string.photo_source_lab_title),
            galleryLabel = stringResource(R.string.photo_source_gallery_pdf),
            galleryIcon = Icons.Default.AttachFile,
            onTakePhoto = { scanLabCameraLauncher() },
            onPickGallery = { scanLabPicker.launch(arrayOf("application/pdf", "image/*")) },
            onDismiss = { showScanLabSourceDialog = false }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun LabReportEditorDialog(
    editingReport: LabReportWithMarkers?,
    ocrDraft: ParsedLabReportDraft?,
    ocrAttachmentPath: String?,
    ocrError: String?,
    isScanningOcr: Boolean = false,
    hasGeminiApiKey: Boolean = false,
    isUk: Boolean,
    isMale: Boolean = true,
    onImportAttachment: (Uri, File?, (String) -> Unit) -> Unit,
    onScanUri: (Uri, File?) -> Unit,
    onEnhanceWithGemini: (String?) -> Unit = {},
    onSwitchToVisit: (() -> Unit)?,
    onDismiss: () -> Unit,
    onSave: (LabReportEntity, List<LabMarkerEntity>) -> Unit
) {
    val seedKey = editingReport?.report?.id ?: ocrDraft?.rawText?.hashCode() ?: 0
    var dateStr by rememberSaveable(seedKey) {
        mutableStateOf(
            (editingReport?.report?.reportDate ?: ocrDraft?.reportDate ?: LocalDate.now()).toString()
        )
    }
    var labName by rememberSaveable(seedKey) {
        mutableStateOf(editingReport?.report?.labName ?: ocrDraft?.labName.orEmpty())
    }
    var notes by rememberSaveable(seedKey) {
        mutableStateOf(editingReport?.report?.notes ?: ocrDraft?.notes.orEmpty())
    }
    var attachmentPath by rememberSaveable(seedKey, ocrAttachmentPath) {
        mutableStateOf(editingReport?.report?.attachmentPath ?: ocrAttachmentPath)
    }
    val markerInputs = remember(seedKey) {
        mutableStateMapOf<String, String>().apply {
            editingReport?.markers?.forEach { m ->
                put(m.markerCode, m.value.toString())
            }
            ocrDraft?.markers?.forEach { m ->
                put(m.markerCode, m.value.toString())
            }
        }
    }

    var searchQuery by rememberSaveable { mutableStateOf("") }
    // -1 = Filled only tab, 0..4 = LabPanelCategory index
    var selectedTabIdx by rememberSaveable(seedKey) {
        val hasPreFilled = (editingReport?.markers?.isNotEmpty() == true) || (ocrDraft?.markers?.isNotEmpty() == true)
        mutableIntStateOf(if (hasPreFilled) -1 else 0)
    }
    var rawTextExpanded by rememberSaveable { mutableStateOf(false) }
    var showDiscardConfirm by rememberSaveable { mutableStateOf(false) }
    var pickerMode by rememberSaveable { mutableStateOf<String?>(null) }
    var activeCameraMode by rememberSaveable { mutableStateOf<String?>(null) }
    val dialogSnackbarHostState = remember { SnackbarHostState() }
    val dialogScope = rememberCoroutineScope()

    val attachPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) {
            onImportAttachment(uri, null) { vaulted -> attachmentPath = vaulted }
        }
    }
    val rescanPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) {
            onDismiss()
            onScanUri(uri, null)
        }
    }
    val dialogCameraLauncher = rememberPrivateCameraLauncher(
        onPhotoCaptured = { uri, file ->
            val mode = activeCameraMode
            activeCameraMode = null
            when (mode) {
                "rescan" -> {
                    onDismiss()
                    onScanUri(uri, file)
                }
                "attach" -> {
                    onImportAttachment(uri, file) { vaulted -> attachmentPath = vaulted }
                }
                else -> PrivateCameraCapture.cleanupTempCapture(file)
            }
        },
        onError = { msg ->
            activeCameraMode = null
            dialogScope.launch { dialogSnackbarHostState.showSnackbar(msg) }
        }
    )

    val existingByCode = remember(editingReport) {
        editingReport?.markers?.associateBy { it.markerCode }.orEmpty()
    }
    val parsedMarkers = markerInputs.entries.mapNotNull { (code, raw) ->
        val v = raw.replace(',', '.').toDoubleOrNull() ?: return@mapNotNull null
        val spec = LabReferenceCatalog.findByCode(code, isMale) ?: return@mapNotNull null
        val prev = existingByCode[spec.code]
        LabMarkerEntity(
            id = prev?.id ?: 0L,
            labReportId = editingReport?.report?.id ?: 0L,
            markerCode = spec.code,
            markerName = if (isUk) spec.nameUk else spec.nameEn,
            value = v,
            unit = spec.unit,
            labRefMin = spec.labRefMin,
            labRefMax = spec.labRefMax,
            athleteOptMin = spec.athleteOptMin,
            athleteOptMax = spec.athleteOptMax,
            remoteId = prev?.remoteId ?: UUID.randomUUID().toString()
        )
    }

    val visibleSpecs = remember(selectedTabIdx, searchQuery, markerInputs.toMap(), isMale) {
        val q = searchQuery.trim()
        val sexCatalog = LabReferenceCatalog.catalogForSex(isMale)
        if (q.isNotBlank()) {
            sexCatalog.filter { spec ->
                spec.nameUk.contains(q, ignoreCase = true) ||
                    spec.nameEn.contains(q, ignoreCase = true) ||
                    spec.code.contains(q, ignoreCase = true)
            }
        } else if (selectedTabIdx == -1) {
            sexCatalog.filter { !markerInputs[it.code].isNullOrBlank() }
        } else {
            val panel = LabPanelCategory.entries.getOrElse(selectedTabIdx) { LabPanelCategory.HORMONES }
            LabReferenceCatalog.byPanel(panel, isMale)
        }
    }

    val hasAnyInput = markerInputs.values.any { it.isNotBlank() } || labName.isNotBlank() || notes.isNotBlank() || attachmentPath != null
    val requestClose = {
        if (hasAnyInput) showDiscardConfirm = true else onDismiss()
    }

    val titleRes = when {
        editingReport != null -> R.string.health_labs_edit_title
        ocrDraft != null -> R.string.health_labs_ocr_review_title
        else -> R.string.health_labs_add_btn
    }

    Dialog(
        onDismissRequest = requestClose,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            dismissOnClickOutside = false,
            dismissOnBackPress = false
        )
    ) {
        BackHandler(onBack = requestClose)
        Scaffold(
            containerColor = MaterialTheme.colorScheme.background,
            snackbarHost = { SnackbarHost(dialogSnackbarHostState) },
            topBar = {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
                    navigationIcon = {
                        IconButton(onClick = requestClose) {
                            Icon(Icons.Default.Close, contentDescription = stringResource(R.string.action_close))
                        }
                    },
                    title = {
                        Text(
                            text = stringResource(titleRes),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    actions = {
                        TextButton(
                            enabled = parsedMarkers.isNotEmpty(),
                            onClick = {
                                val parsedDate = runCatching { LocalDate.parse(dateStr.trim()) }.getOrDefault(LocalDate.now())
                                val prevReport = editingReport?.report
                                val report = LabReportEntity(
                                    id = prevReport?.id ?: 0L,
                                    reportDate = parsedDate,
                                    labName = labName.trim().takeIf { it.isNotEmpty() },
                                    notes = notes.trim().takeIf { it.isNotEmpty() },
                                    attachmentPath = attachmentPath,
                                    remoteId = prevReport?.remoteId ?: UUID.randomUUID().toString()
                                )
                                onSave(report, parsedMarkers)
                            }
                        ) {
                            Text(
                                text = "${stringResource(R.string.action_save)} (${parsedMarkers.size})",
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                )
            }
        ) { innerPadding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .imePadding()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (ocrError != null && ocrDraft?.markers.isNullOrEmpty()) {
                    Text(
                        text = stringResource(R.string.health_emr_ocr_failed),
                        style = MaterialTheme.typography.bodySmall,
                        color = GoldPr
                    )
                }

                if (isScanningOcr) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                        Text(
                            text = stringResource(R.string.health_enhancing_vision_progress),
                            style = MaterialTheme.typography.labelSmall,
                            color = ElectricBlue
                        )
                    }
                }

                if (hasGeminiApiKey && !attachmentPath.isNullOrBlank()) {
                    AssistChip(
                        onClick = { onEnhanceWithGemini(attachmentPath) },
                        enabled = !isScanningOcr,
                        label = { Text(stringResource(R.string.health_ocr_gemini_btn)) }
                    )
                }

                if (onSwitchToVisit != null) {
                    AssistChip(
                        onClick = onSwitchToVisit,
                        label = { Text(stringResource(R.string.health_labs_switch_to_visit)) }
                    )
                }

                if (!ocrDraft?.rawText.isNullOrBlank()) {
                    ObsidianCard(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { rawTextExpanded = !rawTextExpanded },
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = stringResource(R.string.health_ocr_raw_text_toggle),
                                    style = MaterialTheme.typography.labelLarge,
                                    color = ElectricBlue,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Icon(
                                    if (rawTextExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                                    contentDescription = null,
                                    tint = ElectricBlue
                                )
                            }
                            AnimatedVisibility(visible = rawTextExpanded) {
                                SelectionContainer {
                                    Text(
                                        text = ocrDraft?.rawText.orEmpty(),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = dateStr,
                        onValueChange = { dateStr = it },
                        label = { Text(stringResource(R.string.health_labs_date_label)) },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = labName,
                        onValueChange = { labName = it },
                        label = { Text(stringResource(R.string.health_labs_lab_name)) },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf("SMARTLAB", "ОН Клінік", "Клініка Медея", "АРТМЕДІУЗ", "Сінево", "Діла").forEach { preset ->
                        AssistChip(onClick = { labName = preset }, label = { Text(preset, maxLines = 1) })
                    }
                    AssistChip(
                        onClick = { pickerMode = "attach" },
                        leadingIcon = { Icon(Icons.Default.AttachFile, contentDescription = null, modifier = Modifier.size(16.dp)) },
                        label = {
                            Text(
                                if (attachmentPath != null) stringResource(R.string.health_labs_attached_ok)
                                else stringResource(R.string.health_labs_attach_btn),
                                maxLines = 1
                            )
                        }
                    )
                    if (editingReport == null) {
                        AssistChip(
                            onClick = { pickerMode = "rescan" },
                            leadingIcon = { Icon(Icons.Default.DocumentScanner, contentDescription = null, modifier = Modifier.size(16.dp)) },
                            label = { Text(stringResource(R.string.health_labs_scan_btn), maxLines = 1) }
                        )
                    }
                }

                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = { Text(stringResource(R.string.health_labs_notes_label)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                    placeholder = { Text(stringResource(R.string.health_labs_search_hint)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                if (searchQuery.isBlank()) {
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        if (parsedMarkers.isNotEmpty() || selectedTabIdx == -1) {
                            FilterChip(
                                selected = selectedTabIdx == -1,
                                onClick = { selectedTabIdx = -1 },
                                label = { Text(stringResource(R.string.health_labs_filled_tab, parsedMarkers.size), maxLines = 1) }
                            )
                        }
                        LabPanelCategory.entries.forEachIndexed { idx, panel ->
                            FilterChip(
                                selected = selectedTabIdx == idx,
                                onClick = { selectedTabIdx = idx },
                                label = { Text(stringResource(panelLabelRes(panel)), maxLines = 1) }
                            )
                        }
                    }
                }

                visibleSpecs.forEach { spec ->
                    val valStr = markerInputs[spec.code].orEmpty()
                    val parsedNum = valStr.replace(',', '.').toDoubleOrNull()
                    val zoneColor = parsedNum?.let { num ->
                        when (LabReferenceCatalog.evaluateZone(num, spec.labRefMin, spec.labRefMax, spec.athleteOptMin, spec.athleteOptMax)) {
                            MarkerZone.OPTIMAL -> EmeraldRest
                            MarkerZone.BELOW_OPT, MarkerZone.ABOVE_OPT -> ElectricBlue
                            MarkerZone.BELOW_LAB, MarkerZone.ABOVE_LAB -> CoralEnergy
                        }
                    }
                    val name = if (isUk) spec.nameUk else spec.nameEn
                    val optHint = if (spec.athleteOptMin != null && spec.athleteOptMax != null) {
                        " • opt ${spec.athleteOptMin}–${spec.athleteOptMax}"
                    } else ""
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = name,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium,
                                color = zoneColor ?: MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "${spec.unit}$optHint",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        OutlinedTextField(
                            value = valStr,
                            onValueChange = { markerInputs[spec.code] = it },
                            placeholder = { Text("--") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            singleLine = true,
                            modifier = Modifier.width(104.dp)
                        )
                    }
                }

                Spacer(Modifier.height(18.dp))
            }
        }
    }

    if (showDiscardConfirm) {
        AlertDialog(
            onDismissRequest = { showDiscardConfirm = false },
            title = { Text(stringResource(R.string.health_editor_discard_title)) },
            confirmButton = {
                Button(
                    onClick = {
                        showDiscardConfirm = false
                        onDismiss()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = CoralEnergy)
                ) {
                    Text(stringResource(R.string.health_editor_discard_confirm))
                }
            },
            dismissButton = {
                TextButton(onClick = { showDiscardConfirm = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }

    pickerMode?.let { mode ->
        PhotoSourcePickerDialog(
            title = stringResource(
                if (mode == "rescan") R.string.photo_source_lab_title else R.string.photo_source_attach_title
            ),
            galleryLabel = stringResource(R.string.photo_source_gallery_pdf),
            galleryIcon = Icons.Default.AttachFile,
            onTakePhoto = {
                activeCameraMode = mode
                dialogCameraLauncher()
            },
            onPickGallery = {
                if (mode == "rescan") {
                    rescanPicker.launch(arrayOf("application/pdf", "image/*"))
                } else {
                    attachPicker.launch(arrayOf("application/pdf", "image/*"))
                }
            },
            onDismiss = { pickerMode = null }
        )
    }
}

@Composable
private fun LabMarkerTrendDialog(
    code: String,
    state: HealthUiState,
    isUk: Boolean,
    onDismiss: () -> Unit
) {
    val spec = LabReferenceCatalog.findByCode(code, state.isMale)
    val points = remember(state.labReports, code) {
        state.labReports.mapNotNull { rwm ->
            val m = rwm.markers.firstOrNull { it.markerCode == code } ?: return@mapNotNull null
            rwm.report.reportDate to m.value
        }.sortedBy { it.first }
    }
    val sampleMarker = state.labReports.flatMap { it.markers }.firstOrNull { it.markerCode == code }
    val title = spec?.let { if (isUk) it.nameUk else it.nameEn } ?: sampleMarker?.markerName ?: code
    val unit = spec?.unit ?: sampleMarker?.unit ?: ""

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = stringResource(R.string.health_labs_dual_legend),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                LabMarkerTrendChart(
                    points = points,
                    labMin = spec?.labRefMin ?: sampleMarker?.labRefMin,
                    labMax = spec?.labRefMax ?: sampleMarker?.labRefMax,
                    optMin = spec?.athleteOptMin ?: sampleMarker?.athleteOptMin,
                    optMax = spec?.athleteOptMax ?: sampleMarker?.athleteOptMax,
                    unit = unit
                )
                spec?.let {
                    Text(
                        text = if (isUk) it.noteUk else it.noteEn,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_close)) }
        }
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PainAndJournalTab(
    state: HealthUiState,
    isUk: Boolean,
    onLogPain: (BodyZone, Int, String?) -> Unit,
    onDeletePain: (Long) -> Unit,
    onSaveEvent: (HealthEventEntity) -> Unit,
    onCloseEvent: (Long) -> Unit,
    onDeleteEvent: (Long) -> Unit
) {
    var painZoneDialog by remember { mutableStateOf<BodyZone?>(null) }
    var showAddEventDialog by rememberSaveable { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // 1. Body Pain Map Card
        item {
            ObsidianCard(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = stringResource(R.string.health_pain_map_title),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    BodyMapCanvas(
                        muscleIntensity = state.painMuscleIntensity,
                        showBack = true,
                        mode = BodyMapMode.PAIN,
                        onZoneClick = { painZoneDialog = it },
                        modifier = Modifier.fillMaxWidth().height(185.dp)
                    )
                    Text(
                        text = stringResource(R.string.health_pain_tap_zone),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        BodyZone.entries.forEach { bz ->
                            val activeMax = state.activePain72h
                                .filter { it.bodyZone == bz }
                                .maxOfOrNull { it.painLevel1To10 }
                            FilterChip(
                                selected = activeMax != null,
                                onClick = { painZoneDialog = bz },
                                label = {
                                    val lbl = bodyZoneLabel(bz, isUk)
                                    Text(if (activeMax != null) "$lbl ($activeMax)" else lbl, maxLines = 1)
                                }
                            )
                        }
                    }

                    if (state.activePain72h.isEmpty()) {
                        Text(
                            text = stringResource(R.string.health_pain_empty),
                            style = MaterialTheme.typography.bodySmall,
                            color = EmeraldRest
                        )
                    } else {
                        state.activePain72h.forEach { p ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "${bodyZoneLabel(p.bodyZone, isUk)} • ${p.painLevel1To10}/10",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = if (p.painLevel1To10 >= 6) CoralEnergy else GoldPr,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Text(
                                        text = listOfNotNull(formatInstantShort(p.loggedAt), p.note).joinToString(" • "),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                IconButton(onClick = { onDeletePain(p.id) }) {
                                    Icon(Icons.Default.Delete, contentDescription = stringResource(R.string.action_delete))
                                }
                            }
                        }
                    }
                }
            }
        }

        // 2. Health Events Header + List (Illness, Injury, Medication Course)
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = stringResource(R.string.health_events_title),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                Button(onClick = { showAddEventDialog = true }, shape = RoundedCornerShape(16.dp)) {
                    Text(stringResource(R.string.health_events_add_btn), maxLines = 1)
                }
            }
        }

        if (state.healthEvents.isEmpty()) {
            item {
                ObsidianCard(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = stringResource(R.string.health_events_empty),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(16.dp)
                    )
                }
            }
        } else {
            items(state.healthEvents, key = { it.id }) { ev ->
                val isOpen = ev.endDate == null || !ev.endDate.isBefore(LocalDate.now())
                val typeLabel = when (ev.type) {
                    HealthEventType.ILLNESS -> stringResource(R.string.health_event_illness)
                    HealthEventType.INJURY -> stringResource(R.string.health_event_injury)
                    HealthEventType.MEDICATION_COURSE -> stringResource(R.string.health_event_meds)
                }
                ObsidianCard(
                    highlightedBorder = if (isOpen) GoldPr else null,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "$typeLabel: ${ev.title}",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "${formatDateShort(ev.startDate)}${ev.endDate?.let { " → ${formatDateShort(it)}" } ?: " (активно)"}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (isOpen) GoldPr else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            IconButton(onClick = { onDeleteEvent(ev.id) }) {
                                Icon(Icons.Default.Delete, contentDescription = stringResource(R.string.action_delete))
                            }
                        }
                        ev.medications?.takeIf { it.isNotBlank() }?.let { meds ->
                            Text(meds, style = MaterialTheme.typography.bodySmall, color = ElectricBlue)
                        }
                        if (isOpen) {
                            OutlinedButton(
                                onClick = { onCloseEvent(ev.id) },
                                shape = RoundedCornerShape(14.dp),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 2.dp)
                            ) {
                                Icon(Icons.Default.CheckCircle, contentDescription = null, modifier = Modifier.size(16.dp), tint = EmeraldRest)
                                Spacer(Modifier.width(6.dp))
                                Text(stringResource(R.string.health_event_close_btn), color = EmeraldRest)
                            }
                        }
                    }
                }
            }
        }

        // Collapsible >72h Pain History (90-day recurrent pain logs inspectable & deletable)
        val activeIds = state.activePain72h.map { it.id }.toSet()
        val olderPainLogs = state.painLogs.filter { it.deletedAt == null && it.id !in activeIds }
        if (olderPainLogs.isNotEmpty()) {
            item(key = "older_pain_history_card") {
                var historyExpanded by rememberSaveable { mutableStateOf(false) }
                ObsidianCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { historyExpanded = !historyExpanded },
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = stringResource(R.string.health_pain_history_title, olderPainLogs.size),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )
                            Icon(
                                imageVector = if (historyExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                                contentDescription = null
                            )
                        }
                        AnimatedVisibility(visible = historyExpanded) {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                olderPainLogs.take(30).forEach { log ->
                                    val logDate = log.loggedAt.atZone(ZoneId.systemDefault()).toLocalDate()
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = "${bodyZoneLabel(log.bodyZone, isUk)} • ${log.painLevel1To10}/10",
                                                style = MaterialTheme.typography.bodyMedium,
                                                fontWeight = FontWeight.SemiBold
                                            )
                                            Text(
                                                text = listOfNotNull(
                                                    formatDateShort(logDate),
                                                    log.note?.takeIf { it.isNotBlank() }
                                                ).joinToString(" • "),
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        IconButton(
                                            onClick = { onDeletePain(log.id) },
                                            modifier = Modifier.size(48.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.Delete,
                                                contentDescription = stringResource(R.string.action_delete),
                                                tint = CoralEnergy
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
    }

    painZoneDialog?.let { zone ->
        var level by remember(zone) { mutableIntStateOf(5) }
        var note by remember(zone) { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { painZoneDialog = null },
            title = { Text(bodyZoneLabel(zone, isUk)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(stringResource(R.string.health_pain_level_label), style = MaterialTheme.typography.labelMedium)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        (1..10).forEach { lvl ->
                            FilterChip(
                                selected = level == lvl,
                                onClick = { level = lvl },
                                label = { Text("$lvl") }
                            )
                        }
                    }
                    OutlinedTextField(
                        value = note,
                        onValueChange = { note = it },
                        label = { Text(stringResource(R.string.health_pain_note_label)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    onLogPain(zone, level, note)
                    painZoneDialog = null
                }) {
                    Text(stringResource(R.string.action_save))
                }
            },
            dismissButton = {
                TextButton(onClick = { painZoneDialog = null }) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }

    if (showAddEventDialog) {
        var evType by remember { mutableStateOf(HealthEventType.ILLNESS) }
        var title by remember { mutableStateOf("") }
        var meds by remember { mutableStateOf("") }
        var severity by remember { mutableIntStateOf(3) }

        AlertDialog(
            onDismissRequest = { showAddEventDialog = false },
            title = { Text(stringResource(R.string.health_events_add_btn)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(
                            HealthEventType.ILLNESS to R.string.health_event_illness,
                            HealthEventType.INJURY to R.string.health_event_injury,
                            HealthEventType.MEDICATION_COURSE to R.string.health_event_meds
                        ).forEach { (t, res) ->
                            FilterChip(
                                selected = evType == t,
                                onClick = { evType = t },
                                label = { Text(stringResource(res), maxLines = 1) }
                            )
                        }
                    }
                    OutlinedTextField(
                        value = title,
                        onValueChange = { title = it },
                        label = { Text(stringResource(R.string.health_event_title_hint)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = meds,
                        onValueChange = { meds = it },
                        label = { Text(stringResource(R.string.health_event_meds_hint)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        (1..5).forEach { s ->
                            FilterChip(selected = severity == s, onClick = { severity = s }, label = { Text("$s") })
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    enabled = title.isNotBlank(),
                    onClick = {
                        onSaveEvent(
                            HealthEventEntity(
                                type = evType,
                                title = title.trim(),
                                startDate = LocalDate.now(),
                                severity = severity,
                                medications = meds.trim().takeIf { it.isNotEmpty() }
                            )
                        )
                        showAddEventDialog = false
                    }
                ) { Text(stringResource(R.string.action_save)) }
            },
            dismissButton = {
                TextButton(onClick = { showAddEventDialog = false }) { Text(stringResource(R.string.action_cancel)) }
            }
        )
    }
}

@Composable
private fun BodyHubTab(
    state: HealthUiState,
    onSelectMetric: (BodyCompositionMetric) -> Unit,
    onSelectRange: (BodyMetricRange) -> Unit,
    onToggleOverlay: () -> Unit,
    onAddWeight: (Double, LocalDate) -> Unit,
    onToggleOutlier: (com.gymtracker.app.data.db.BodyWeightEntity) -> Unit,
    onDeleteWeight: (com.gymtracker.app.data.db.BodyWeightEntity) -> Unit,
    onSaveBodyStats: (
        kg: Double, fat: Double?, waist: Double?, chest: Double?, arms: Double?,
        forearms: Double?, shoulders: Double?, hips: Double?, thighs: Double?,
        calves: Double?, neck: Double?, heightCm: Int
    ) -> Unit
) {
    var subMode by rememberSaveable { mutableIntStateOf(0) }

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FilterChip(
                selected = subMode == 0,
                onClick = { subMode = 0 },
                label = { Text(stringResource(R.string.health_body_sub_analytics), maxLines = 1) }
            )
            FilterChip(
                selected = subMode == 1,
                onClick = { subMode = 1 },
                label = { Text(stringResource(R.string.health_body_sub_stats), maxLines = 1) }
            )
        }

        if (subMode == 0) {
            BodyAnalyticsTab(
                state = state,
                onSelectMetric = onSelectMetric,
                onSelectRange = onSelectRange,
                onToggleOverlay = onToggleOverlay,
                onAddWeight = onAddWeight,
                onToggleOutlier = onToggleOutlier,
                onDeleteWeight = onDeleteWeight
            )
        } else {
            BodyStatsFormTab(state = state, onSave = onSaveBodyStats)
        }
    }
}

@Composable
private fun BodyStatsFormTab(
    state: HealthUiState,
    onSave: (
        kg: Double,
        fat: Double?,
        waist: Double?,
        chest: Double?,
        arms: Double?,
        forearms: Double?,
        shoulders: Double?,
        hips: Double?,
        thighs: Double?,
        calves: Double?,
        neck: Double?,
        heightCm: Int
    ) -> Unit
) {
    val latest = state.latestStats
    var weight by remember(latest?.kg) { mutableStateOf(latest?.kg?.let { PrEngine.formatKg(it) } ?: "105") }
    var fat by remember(latest?.fatPercent) { mutableStateOf(latest?.fatPercent?.let { PrEngine.formatKg(it) }.orEmpty()) }
    var waist by remember(latest?.waistCm) { mutableStateOf(latest?.waistCm?.let { PrEngine.formatKg(it) }.orEmpty()) }
    var chest by remember(latest?.chestCm) { mutableStateOf(latest?.chestCm?.let { PrEngine.formatKg(it) }.orEmpty()) }
    var arms by remember(latest?.armsCm) { mutableStateOf(latest?.armsCm?.let { PrEngine.formatKg(it) }.orEmpty()) }
    var forearms by remember(latest?.forearmsCm) { mutableStateOf(latest?.forearmsCm?.let { PrEngine.formatKg(it) }.orEmpty()) }
    var shoulders by remember(latest?.shouldersCm) { mutableStateOf(latest?.shouldersCm?.let { PrEngine.formatKg(it) }.orEmpty()) }
    var hips by remember(latest?.hipsCm) { mutableStateOf(latest?.hipsCm?.let { PrEngine.formatKg(it) }.orEmpty()) }
    var thighs by remember(latest?.thighsCm) { mutableStateOf(latest?.thighsCm?.let { PrEngine.formatKg(it) }.orEmpty()) }
    var calves by remember(latest?.calvesCm) { mutableStateOf(latest?.calvesCm?.let { PrEngine.formatKg(it) }.orEmpty()) }
    var neck by remember(latest?.neckCm) { mutableStateOf(latest?.neckCm?.let { PrEngine.formatKg(it) }.orEmpty()) }
    var height by remember(state.heightCm) { mutableStateOf(state.heightCm.toString()) }

    fun d(s: String): Double? = s.replace(',', '.').toDoubleOrNull()?.takeIf { it > 0.0 }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        item {
            ObsidianCard(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    val cm = stringResource(R.string.unit_cm)
                    StatInputRow(Icons.Default.MonitorWeight, stringResource(R.string.stat_weight), weight, { weight = it }, stringResource(R.string.unit_kg))
                    StatInputRow(Icons.Default.Percent, stringResource(R.string.stat_body_fat), fat, { fat = it }, "%")
                    StatInputRow(Icons.Default.Straighten, stringResource(R.string.stat_waist), waist, { waist = it }, cm)
                    StatInputRow(Icons.Default.AccessibilityNew, stringResource(R.string.stat_chest), chest, { chest = it }, cm)
                    StatInputRow(Icons.Default.FitnessCenter, stringResource(R.string.stat_arms), arms, { arms = it }, cm)
                    StatInputRow(Icons.Default.Straighten, stringResource(R.string.stat_forearms), forearms, { forearms = it }, cm)
                    StatInputRow(Icons.Default.AccessibilityNew, stringResource(R.string.stat_shoulders), shoulders, { shoulders = it }, cm)
                    StatInputRow(Icons.Default.Straighten, stringResource(R.string.stat_hips), hips, { hips = it }, cm)
                    StatInputRow(Icons.Default.Straighten, stringResource(R.string.stat_upper_leg), thighs, { thighs = it }, cm)
                    StatInputRow(Icons.Default.Straighten, stringResource(R.string.stat_lower_leg), calves, { calves = it }, cm)
                    StatInputRow(Icons.Default.Straighten, stringResource(R.string.stat_neck), neck, { neck = it }, cm)
                    StatInputRow(Icons.Default.Height, stringResource(R.string.stat_height), height, { height = it }, cm)
                }
            }
        }
        item {
            Button(
                onClick = {
                    val w = d(weight) ?: latest?.kg ?: 105.0
                    val h = height.toIntOrNull() ?: state.heightCm
                    onSave(w, d(fat), d(waist), d(chest), d(arms), d(forearms), d(shoulders), d(hips), d(thighs), d(calves), d(neck), h)
                },
                shape = RoundedCornerShape(24.dp),
                colors = ButtonDefaults.buttonColors(containerColor = ElectricBlue),
                modifier = Modifier.fillMaxWidth().height(48.dp)
            ) {
                Text(stringResource(R.string.action_save), fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun StatInputRow(
    icon: ImageVector,
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    unit: String
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
        Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        OutlinedTextField(
            value = value,
            onValueChange = onValueChange,
            placeholder = { Text("--", textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth()) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            shape = RoundedCornerShape(10.dp),
            modifier = Modifier.width(96.dp)
        )
        Text(
            text = unit,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(28.dp)
        )
    }
}

@Composable
private fun BodyAnalyticsTab(
    state: HealthUiState,
    onSelectMetric: (BodyCompositionMetric) -> Unit,
    onSelectRange: (BodyMetricRange) -> Unit,
    onToggleOverlay: () -> Unit,
    onAddWeight: (Double, LocalDate) -> Unit,
    onToggleOutlier: (com.gymtracker.app.data.db.BodyWeightEntity) -> Unit,
    onDeleteWeight: (com.gymtracker.app.data.db.BodyWeightEntity) -> Unit
) {
    var showAddDialog by rememberSaveable { mutableStateOf(false) }
    var pendingDeleteBw by remember { mutableStateOf<com.gymtracker.app.data.db.BodyWeightEntity?>(null) }
    var selectedPoint by remember(state.selectedMetric, state.selectedRange) {
        mutableStateOf<MetricDataPoint?>(null)
    }
    val series = state.metricSeries
    val accent = metricAccentColor(state.selectedMetric)

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            ObsidianCard(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = stringResource(metricLabelRes(state.selectedMetric)),
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.weight(1f)
                        )
                        Button(onClick = { showAddDialog = true }, shape = RoundedCornerShape(20.dp)) {
                            Icon(Icons.Default.Add, contentDescription = null)
                            Spacer(Modifier.width(4.dp))
                            Text(stringResource(R.string.health_bw_add))
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        BodyCompositionMetric.entries.forEach { m ->
                            FilterChip(
                                selected = state.selectedMetric == m,
                                onClick = { onSelectMetric(m) },
                                label = { Text(stringResource(metricLabelRes(m)), maxLines = 1) }
                            )
                        }
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f))
                            .padding(3.dp),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        BodyMetricRange.entries.forEach { rng ->
                            val active = state.selectedRange == rng
                            TextButton(
                                onClick = { onSelectRange(rng) },
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                                shape = RoundedCornerShape(10.dp),
                                colors = if (active) {
                                    ButtonDefaults.textButtonColors(containerColor = ElectricBlue, contentColor = Color.White)
                                } else {
                                    ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.onSurfaceVariant)
                                },
                                modifier = Modifier.weight(1f)
                            ) {
                                Text(
                                    text = stringResource(rangeLabelRes(rng)),
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                    maxLines = 1
                                )
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column {
                            Text(stringResource(R.string.body_metric_current), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(
                                text = series.latest?.let { formatMetricWithUnit(it, state.selectedMetric) } ?: "—",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Column {
                            Text(stringResource(R.string.body_metric_delta), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            val deltaStr = series.delta?.let { d ->
                                val sign = if (d > 0.0) "+" else ""
                                "$sign${formatMetricValue(d, state.selectedMetric)}"
                            } ?: "—"
                            val deltaColor = when (series.isDeltaGood) {
                                true -> EmeraldRest
                                false -> CoralEnergy
                                null -> MaterialTheme.colorScheme.onSurface
                            }
                            Text(deltaStr, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = deltaColor)
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text("${stringResource(R.string.ex_chart_min)} / ${stringResource(R.string.ex_chart_max)}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(
                                text = if (series.min != null && series.max != null) {
                                    "${formatMetricValue(series.min, state.selectedMetric)} / ${formatMetricValue(series.max, state.selectedMetric)}"
                                } else "—",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }

                    if (state.selectedMetric != BodyCompositionMetric.WEIGHT_KG && series.points.size >= 2) {
                        FilterChip(
                            selected = state.showWeightOverlay,
                            onClick = onToggleOverlay,
                            label = { Text(stringResource(R.string.body_compare_weight), maxLines = 1) }
                        )
                    }

                    if (series.points.size >= 2) {
                        BodyCompositionMetricChart(
                            points = series.points,
                            accentColor = accent,
                            selectedPoint = selectedPoint,
                            onSelectPoint = { selectedPoint = it },
                            showWeightOverlay = state.showWeightOverlay && state.selectedMetric != BodyCompositionMetric.WEIGHT_KG,
                            formatAxisValue = { v -> formatMetricValue(v, state.selectedMetric) }
                        )
                        selectedPoint?.let { pt ->
                            val overlayNote = if (state.showWeightOverlay && pt.weightOverlayKg != null && state.selectedMetric != BodyCompositionMetric.WEIGHT_KG) {
                                " • ${PrEngine.formatKg(pt.weightOverlayKg)} ${stringResource(R.string.unit_kg)}"
                            } else ""
                            Text(
                                text = "${formatDateShort(pt.date)}: ${formatMetricWithUnit(pt.value, state.selectedMetric)}$overlayNote",
                                style = MaterialTheme.typography.bodySmall,
                                color = accent,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    } else {
                        Text(
                            text = stringResource(R.string.body_need_more_points),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(vertical = 8.dp)
                        )
                    }
                }
            }
        }

        state.latestScaleReading?.let { snapshot ->
            item {
                ScaleCompositionDashboardCard(
                    data = snapshot.toDisplay(),
                    heightCm = state.heightCm,
                    birthYear = state.birthYear,
                    isMale = state.isMale,
                    selectedMetric = state.selectedMetric,
                    onMetricClick = onSelectMetric
                )
            }
        }

        items(state.bodyWeights, key = { it.id }) { bw ->
            val scaleSnap = state.scaleReadingsByDate[bw.date]
            ObsidianCard(modifier = Modifier.fillMaxWidth()) {
                Row(modifier = Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text("${bw.kg} ${stringResource(R.string.unit_kg)}", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Text(formatDateShort(bw.date), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        if (scaleSnap?.fatPercent != null && scaleSnap.muscleMassKg != null && scaleSnap.waterPercent != null) {
                            Text(
                                text = stringResource(R.string.scale_log_comp_line, scaleSnap.fatPercent, scaleSnap.muscleMassKg, scaleSnap.waterPercent),
                                style = MaterialTheme.typography.bodySmall,
                                color = ElectricBlue
                            )
                        } else if (bw.fatPercent != null) {
                            Text(
                                text = stringResource(R.string.scale_log_fat_only, bw.fatPercent),
                                style = MaterialTheme.typography.bodySmall,
                                color = ElectricBlue
                            )
                        }
                    }
                    FilterChip(
                        selected = bw.flaggedOutlier,
                        onClick = { onToggleOutlier(bw) },
                        leadingIcon = if (bw.flaggedOutlier) {
                            { Icon(Icons.Default.Warning, contentDescription = null, tint = CoralEnergy) }
                        } else null,
                        label = { Text(stringResource(R.string.health_bw_outlier)) }
                    )
                    IconButton(
                        onClick = { pendingDeleteBw = bw },
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Delete,
                            contentDescription = stringResource(R.string.health_bw_delete_cd),
                            tint = CoralEnergy
                        )
                    }
                }
            }
        }
    }

    pendingDeleteBw?.let { target ->
        AlertDialog(
            onDismissRequest = { pendingDeleteBw = null },
            title = { Text(stringResource(R.string.health_bw_delete_title)) },
            text = {
                Text(
                    stringResource(
                        R.string.health_bw_delete_message,
                        formatDateShort(target.date),
                        target.kg.toString()
                    )
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onDeleteWeight(target)
                        pendingDeleteBw = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = CoralEnergy)
                ) {
                    Text(stringResource(R.string.action_delete))
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDeleteBw = null }) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }

    if (showAddDialog) {
        var text by remember { mutableStateOf("") }
        var selectedDate by remember { mutableStateOf(LocalDate.now()) }
        AlertDialog(
            onDismissRequest = { showAddDialog = false },
            title = { Text(stringResource(R.string.health_bw_add)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        AssistChip(
                            onClick = { selectedDate = selectedDate.minusDays(1) },
                            label = { Text("-1d") }
                        )
                        Text(
                            text = selectedDate.toString(),
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold
                        )
                        AssistChip(
                            onClick = {
                                if (selectedDate.isBefore(LocalDate.now())) {
                                    selectedDate = selectedDate.plusDays(1)
                                }
                            },
                            enabled = selectedDate.isBefore(LocalDate.now()),
                            label = { Text("+1d") }
                        )
                    }
                    OutlinedTextField(
                        value = text,
                        onValueChange = { text = it },
                        label = { Text(stringResource(R.string.unit_kg)) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    text.replace(',', '.').toDoubleOrNull()?.takeIf { it > 20.0 }?.let { kg ->
                        onAddWeight(kg, selectedDate)
                    }
                    showAddDialog = false
                }) { Text(stringResource(R.string.action_save)) }
            },
            dismissButton = {
                TextButton(onClick = { showAddDialog = false }) { Text(stringResource(R.string.action_cancel)) }
            }
        )
    }
}

private fun bodyZoneLabel(zone: BodyZone, isUk: Boolean): String = when (zone) {
    BodyZone.LEFT_SHOULDER -> if (isUk) "Ліве плече" else "L. Shoulder"
    BodyZone.RIGHT_SHOULDER -> if (isUk) "Праве плече" else "R. Shoulder"
    BodyZone.LOWER_BACK -> if (isUk) "Поперек" else "Lower Back"
    BodyZone.UPPER_BACK -> if (isUk) "Верх спини" else "Upper Back"
    BodyZone.LEFT_KNEE -> if (isUk) "Ліве коліно" else "L. Knee"
    BodyZone.RIGHT_KNEE -> if (isUk) "Праве коліно" else "R. Knee"
    BodyZone.LEFT_ELBOW -> if (isUk) "Лівий лікоть" else "L. Elbow"
    BodyZone.RIGHT_ELBOW -> if (isUk) "Правий лікоть" else "R. Elbow"
    BodyZone.LEFT_WRIST -> if (isUk) "Ліве зап'ястя" else "L. Wrist"
    BodyZone.RIGHT_WRIST -> if (isUk) "Праве зап'ястя" else "R. Wrist"
    BodyZone.NECK -> if (isUk) "Шия" else "Neck"
    BodyZone.LEFT_HIP -> if (isUk) "Лівий таз" else "L. Hip"
    BodyZone.RIGHT_HIP -> if (isUk) "Правий таз" else "R. Hip"
    BodyZone.CHEST -> if (isUk) "Груди" else "Chest"
    BodyZone.ABS -> if (isUk) "Прес" else "Abs"
}

@StringRes
private fun vitalsMetricLabelRes(vm: VitalsMetric): Int = when (vm) {
    VitalsMetric.SLEEP_HOURS -> R.string.health_vitals_sleep
    VitalsMetric.DAILY_HR -> R.string.health_vitals_daily_hr
    VitalsMetric.RESTING_HR -> R.string.health_vitals_rhr
    VitalsMetric.SPO2_PCT -> R.string.health_vitals_spo2
    VitalsMetric.RESPIRATORY_RATE -> R.string.health_vitals_resp_rate
    VitalsMetric.WRIST_TEMP_C -> R.string.health_vitals_temp
}

@StringRes
private fun panelLabelRes(p: LabPanelCategory): Int = when (p) {
    LabPanelCategory.HORMONES -> R.string.lab_panel_hormones
    LabPanelCategory.VITAMINS_MINERALS -> R.string.lab_panel_vitamins
    LabPanelCategory.LIVER_KIDNEY -> R.string.lab_panel_liver_kidney
    LabPanelCategory.LIPIDS_METABOLIC -> R.string.lab_panel_lipids
    LabPanelCategory.BLOOD_INFLAMMATION -> R.string.lab_panel_blood
}

private fun metricAccentColor(metric: BodyCompositionMetric): Color = when (metric) {
    BodyCompositionMetric.WEIGHT_KG, BodyCompositionMetric.BMI -> ElectricBlue
    BodyCompositionMetric.FAT_PERCENT, BodyCompositionMetric.VISCERAL_FAT, BodyCompositionMetric.METABOLIC_AGE -> GoldPr
    BodyCompositionMetric.MUSCLE_MASS_KG, BodyCompositionMetric.LEAN_BODY_MASS_KG, BodyCompositionMetric.PROTEIN_PERCENT -> EmeraldRest
    BodyCompositionMetric.WATER_PERCENT, BodyCompositionMetric.BONE_MASS_KG -> TealAccent
    BodyCompositionMetric.BMR_KCAL -> CoralEnergy
}

@StringRes
private fun metricLabelRes(metric: BodyCompositionMetric): Int = when (metric) {
    BodyCompositionMetric.WEIGHT_KG -> R.string.stat_weight
    BodyCompositionMetric.FAT_PERCENT -> R.string.scale_metric_fat
    BodyCompositionMetric.MUSCLE_MASS_KG -> R.string.scale_metric_muscle
    BodyCompositionMetric.LEAN_BODY_MASS_KG -> R.string.scale_metric_lbm
    BodyCompositionMetric.WATER_PERCENT -> R.string.scale_metric_water
    BodyCompositionMetric.PROTEIN_PERCENT -> R.string.scale_metric_protein
    BodyCompositionMetric.VISCERAL_FAT -> R.string.scale_metric_visceral
    BodyCompositionMetric.BONE_MASS_KG -> R.string.scale_metric_bone
    BodyCompositionMetric.BMI -> R.string.scale_metric_bmi
    BodyCompositionMetric.BMR_KCAL -> R.string.scale_metric_bmr
    BodyCompositionMetric.METABOLIC_AGE -> R.string.scale_metric_metabolic_age
}

@StringRes
private fun rangeLabelRes(range: BodyMetricRange): Int = when (range) {
    BodyMetricRange.D14 -> R.string.ex_range_14d
    BodyMetricRange.M1 -> R.string.ex_range_1m
    BodyMetricRange.M3 -> R.string.ex_range_3m
    BodyMetricRange.M6 -> R.string.ex_range_6m
    BodyMetricRange.Y1 -> R.string.ex_range_1y
    BodyMetricRange.ALL -> R.string.ex_range_all
}

private fun formatMetricValue(v: Double, metric: BodyCompositionMetric): String = when (metric) {
    BodyCompositionMetric.VISCERAL_FAT,
    BodyCompositionMetric.BMR_KCAL,
    BodyCompositionMetric.METABOLIC_AGE -> v.roundToInt().toString()
    BodyCompositionMetric.BONE_MASS_KG -> String.format(Locale.US, "%.2f", v)
    else -> if (abs(v - v.roundToInt()) < 0.05) "${v.roundToInt()}" else String.format(Locale.US, "%.1f", v)
}

@Composable
private fun formatMetricWithUnit(v: Double, metric: BodyCompositionMetric): String {
    val num = formatMetricValue(v, metric)
    return when (metric) {
        BodyCompositionMetric.WEIGHT_KG,
        BodyCompositionMetric.MUSCLE_MASS_KG,
        BodyCompositionMetric.LEAN_BODY_MASS_KG,
        BodyCompositionMetric.BONE_MASS_KG -> "$num ${stringResource(R.string.unit_kg)}"
        BodyCompositionMetric.FAT_PERCENT,
        BodyCompositionMetric.WATER_PERCENT,
        BodyCompositionMetric.PROTEIN_PERCENT -> "$num%"
        BodyCompositionMetric.BMR_KCAL -> "$num ${stringResource(R.string.scale_unit_kcal)}"
        BodyCompositionMetric.METABOLIC_AGE -> "$num ${stringResource(R.string.scale_unit_years)}"
        BodyCompositionMetric.VISCERAL_FAT, BodyCompositionMetric.BMI -> num
    }
}
