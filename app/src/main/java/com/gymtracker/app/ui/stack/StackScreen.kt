package com.gymtracker.app.ui.stack

import android.Manifest
import android.app.AlarmManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.MediaPlayer
import android.media.Ringtone
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccessTime
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Coffee
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.FitnessCenter
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.Medication
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.filled.WbSunny
import androidx.compose.material.icons.filled.WbTwilight
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import com.gymtracker.app.ui.common.GuardedModalBottomSheet
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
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
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gymtracker.app.R
import com.gymtracker.app.data.db.SupplementCategory
import com.gymtracker.app.data.db.SupplementItemEntity
import com.gymtracker.app.data.db.SupplementScheduleEntity
import com.gymtracker.app.data.db.SupplementTrigger
import com.gymtracker.app.data.db.SupplementUnit
import com.gymtracker.app.data.db.SupplementWithSchedules
import com.gymtracker.app.data.repo.SupplementRepository
import com.gymtracker.app.domain.AdvicePriority
import com.gymtracker.app.domain.CaffeineSleepStatus
import com.gymtracker.app.domain.CyclePhase
import com.gymtracker.app.domain.IngredientTag
import com.gymtracker.app.domain.InteractionKind
import com.gymtracker.app.domain.StackInteraction
import com.gymtracker.app.domain.StackRecommendationCard
import com.gymtracker.app.domain.StackRecommendationCategory
import com.gymtracker.app.domain.StackTimeSlot
import com.gymtracker.app.domain.SupplementInteractionEngine
import com.gymtracker.app.domain.SupplementRecommendation
import com.gymtracker.app.domain.SupplementReferenceEntry
import com.gymtracker.app.domain.holistic.StackOptimizationItem
import com.gymtracker.app.ui.common.PhotoSourcePickerDialog
import com.gymtracker.app.ui.common.formatDateShort
import com.gymtracker.app.ui.common.isUkrainianLocale
import com.gymtracker.app.ui.common.labelRes
import com.gymtracker.app.ui.common.rememberPrivateCameraLauncher
import kotlinx.coroutines.launch
import com.gymtracker.app.ui.components.CaffeineDecayChart
import com.gymtracker.app.ui.nutrition.NutritionTab
import com.gymtracker.app.ui.scale.ScaleBadgePill
import com.gymtracker.app.ui.theme.CardElevated
import com.gymtracker.app.ui.theme.CoralEnergy
import com.gymtracker.app.ui.theme.ElectricBlue
import com.gymtracker.app.ui.theme.EmeraldRest
import com.gymtracker.app.ui.theme.GoldPr
import com.gymtracker.app.ui.theme.ObsidianCard
import com.gymtracker.app.domain.ActiveReminderStatus
import com.gymtracker.app.domain.StackReminderPolicy
import com.gymtracker.app.domain.StackReminderSoundPreset
import com.gymtracker.app.work.NextReminderInfo
import com.gymtracker.app.work.StackReminderNotifier
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.UUID
import kotlin.math.roundToInt

private data class ScheduleDraft(
    val key: String = UUID.randomUUID().toString(),
    val existingId: Long = 0L,
    val remoteId: String? = null,
    val trigger: SupplementTrigger = SupplementTrigger.WITH_MEAL,
    val timeOfDay: LocalTime? = LocalTime.of(9, 0),
    val daysOfWeekMask: Int = 0b1111111,
    val onlyOnWorkoutDays: Boolean = false
)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun StackScreen(
    prefillOptimization: StackOptimizationItem? = null,
    onPrefillConsumed: () -> Unit = {},
    requestedTab: Int? = null,
    onRequestedTabConsumed: () -> Unit = {},
    openFoodQuickAdd: Boolean = false,
    onOpenFoodQuickAddConsumed: () -> Unit = {},
    onSelectedTabChanged: (Int) -> Unit = {},
    viewModel: StackViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val isUk = isUkrainianLocale()
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    var selectedTab by rememberSaveable { mutableIntStateOf(0) }
    var stackSubSection by rememberSaveable { mutableIntStateOf(0) }
    var selectedDayOffset by rememberSaveable { mutableIntStateOf(0) }
    var editingItemId by rememberSaveable { mutableStateOf<Long?>(null) }
    var prefillEntry by remember { mutableStateOf<SupplementReferenceEntry?>(null) }
    var showAddSheet by rememberSaveable { mutableStateOf(false) }
    var showCompatGuide by rememberSaveable { mutableStateOf(false) }
    var restockTarget by remember { mutableStateOf<StackShelfItemUi?>(null) }
    var showBedtimeDialog by rememberSaveable { mutableStateOf(false) }
    var timeTargetDose by remember { mutableStateOf<StackDoseItemUi?>(null) }
    var timeTargetLog by remember { mutableStateOf<StackLogEntryUi?>(null) }
    var caffeineDialogTarget by remember { mutableStateOf<StackLogEntryUi?>(null) }
    var showCustomCaffeineDialog by rememberSaveable { mutableStateOf(false) }
    var showWebSearchDialog by rememberSaveable { mutableStateOf(false) }
    var showHistorySheet by rememberSaveable { mutableStateOf(false) }
    var showStackMoreMenu by remember { mutableStateOf(false) }
    var showBottleSourceDialog by rememberSaveable { mutableStateOf(false) }

    val editingWithSchedules = remember(state.shelfItems, editingItemId) {
        val id = editingItemId ?: return@remember null
        state.shelfItems.firstOrNull { it.withSchedules.item.id == id }?.withSchedules
    }

    LaunchedEffect(selectedDayOffset) {
        viewModel.setSelectedDayOffset(selectedDayOffset)
    }

    LaunchedEffect(selectedTab) {
        onSelectedTabChanged(selectedTab)
    }

    LaunchedEffect(requestedTab) {
        if (requestedTab != null) {
            selectedTab = requestedTab.coerceIn(0, 1)
            if (selectedTab == 1) stackSubSection = 0
            onRequestedTabConsumed()
        }
    }

    LaunchedEffect(prefillOptimization) {
        if (prefillOptimization != null) {
            val catalogEntry = prefillOptimization.targetTag?.let { tag ->
                SupplementInteractionEngine.referenceCatalog().firstOrNull { it.tag == tag }
            }
            prefillEntry = if (catalogEntry != null) {
                catalogEntry.copy(
                    defaultDose = prefillOptimization.suggestedDose ?: catalogEntry.defaultDose,
                    unit = prefillOptimization.suggestedUnit ?: catalogEntry.unit
                )
            } else {
                SupplementReferenceEntry(
                    tag = prefillOptimization.targetTag ?: IngredientTag.OTHER,
                    nameUk = prefillOptimization.titleUk,
                    nameEn = prefillOptimization.titleEn,
                    category = SupplementCategory.OTHER,
                    defaultDose = prefillOptimization.suggestedDose ?: 1.0,
                    unit = prefillOptimization.suggestedUnit ?: SupplementUnit.CAPSULE,
                    caffeineMg = 0,
                    defaultTrigger = SupplementTrigger.WITH_MEAL,
                    defaultTime = "09:00",
                    recommendation = SupplementRecommendation(
                        timingUk = prefillOptimization.reasonUk,
                        timingEn = prefillOptimization.reasonEn,
                        tipUk = prefillOptimization.reasonUk,
                        tipEn = prefillOptimization.reasonEn,
                        withFood = true
                    )
                )
            }
            selectedTab = 1
            stackSubSection = 0
            editingItemId = null
            showAddSheet = true
            onPrefillConsumed()
        }
    }

    var hasNotifPerm by remember { mutableStateOf(checkNotifPerm(context)) }
    var canExactAlarm by remember { mutableStateOf(checkExactAlarmPerm(context)) }

    DisposableEffect(lifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                hasNotifPerm = checkNotifPerm(context)
                canExactAlarm = checkExactAlarmPerm(context)
                viewModel.refreshNow()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val notifPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasNotifPerm = granted
        if (granted) {
            viewModel.setRemindersEnabled(true)
        } else {
            viewModel.refreshNow()
        }
    }

    val undoLabel = stringResource(R.string.stack_undo)
    val loggedPattern = stringResource(R.string.stack_logged_snackbar)
    val batchLoggedPattern = stringResource(R.string.stack_logged_batch_snackbar)
    val testScheduledMsg = stringResource(R.string.stack_test_push_scheduled)

    LaunchedEffect(Unit) {
        viewModel.refreshNow()
        viewModel.events.collect { event ->
            when (event) {
                is StackSnackbarEvent.LoggedWithUndo -> {
                    val label = if (isUk) event.itemNameUk else event.itemNameEn
                    val msg = if (event.isBatch) {
                        String.format(Locale.US, batchLoggedPattern, event.logIds.size, label)
                    } else {
                        String.format(Locale.US, loggedPattern, label)
                    }
                    val res = snackbarHostState.showSnackbar(
                        message = msg,
                        actionLabel = undoLabel,
                        duration = SnackbarDuration.Short
                    )
                    if (res == SnackbarResult.ActionPerformed) {
                        viewModel.undoLogs(event.logIds)
                    }
                }
                StackSnackbarEvent.Restocked -> Unit
                StackSnackbarEvent.TestReminderScheduled -> {
                    snackbarHostState.showSnackbar(
                        message = testScheduledMsg,
                        duration = SnackbarDuration.Short
                    )
                }
            }
        }
    }

    val openNotifPermission: () -> Unit = {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            notifPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
    val openExactAlarmSettings: () -> Unit = {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val intent = Intent(
                Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
                Uri.parse("package:${context.packageName}")
            )
            runCatching { context.startActivity(intent) }.onFailure {
                context.startActivity(
                    Intent(
                        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.parse("package:${context.packageName}")
                    )
                )
            }
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            TabRow(
                selectedTabIndex = selectedTab.coerceIn(0, 1),
                containerColor = MaterialTheme.colorScheme.background
            ) {
                Tab(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    text = { Text(stringResource(R.string.stack_tab_food), maxLines = 1) }
                )
                Tab(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    text = { Text(stringResource(R.string.stack_tab_stack), maxLines = 1) }
                )
            }

            // Compact single-row Stack sub-header: Today | My Stack + [+ Add] + [More menu]
            if (selectedTab == 1) {
                val bottlePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
                    if (uri != null) viewModel.scanSupplementBottleUri(uri, isUk)
                }
                val bottleCameraLauncher = rememberPrivateCameraLauncher(
                    onPhotoCaptured = { uri, file -> viewModel.scanSupplementBottleUri(uri, isUk, tempCaptureFile = file) },
                    onError = { msg -> scope.launch { snackbarHostState.showSnackbar(msg, duration = SnackbarDuration.Short) } }
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = stackSubSection == 0,
                        onClick = { stackSubSection = 0 },
                        label = { Text(stringResource(R.string.stack_tab_today), maxLines = 1) }
                    )
                    FilterChip(
                        selected = stackSubSection == 1,
                        onClick = { stackSubSection = 1 },
                        label = { Text(stringResource(R.string.stack_tab_inventory), maxLines = 1) }
                    )
                    Spacer(Modifier.weight(1f))
                    AssistChip(
                        onClick = {
                            editingItemId = null
                            prefillEntry = null
                            showAddSheet = true
                        },
                        leadingIcon = { Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp), tint = ElectricBlue) },
                        label = { Text(stringResource(R.string.stack_action_add_short), maxLines = 1) }
                    )
                    Box {
                        IconButton(onClick = { showStackMoreMenu = true }) {
                            if (state.isScanningBottle) {
                                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                            } else {
                                Icon(
                                    Icons.Default.MoreVert,
                                    contentDescription = stringResource(R.string.stack_action_more),
                                    tint = if (state.activeConflictCount > 0) CoralEnergy else MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                        DropdownMenu(
                            expanded = showStackMoreMenu,
                            onDismissRequest = { showStackMoreMenu = false }
                        ) {
                            if (showBottleSourceDialog) {
                    PhotoSourcePickerDialog(
                        title = stringResource(R.string.photo_source_bottle_title),
                        onTakePhoto = { bottleCameraLauncher() },
                        onPickGallery = { bottlePicker.launch(arrayOf("image/*")) },
                        onDismiss = { showBottleSourceDialog = false }
                    )
                }

                if (state.hasGeminiKey) {
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            stringResource(
                                                if (state.isScanningBottle) R.string.stack_action_scanning
                                                else R.string.stack_action_scan_bottle
                                            )
                                        )
                                    },
                                    leadingIcon = { Icon(Icons.Default.AutoAwesome, contentDescription = null, tint = GoldPr) },
                                    enabled = !state.isScanningBottle,
                                    onClick = {
                                        showStackMoreMenu = false
                                        showBottleSourceDialog = true
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.stack_action_web_search)) },
                                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, tint = ElectricBlue) },
                                    onClick = {
                                        showStackMoreMenu = false
                                        showWebSearchDialog = true
                                    }
                                )
                            }
                            DropdownMenuItem(
                                text = {
                                    val badge = if (state.activeConflictCount > 0) " (${state.activeConflictCount})" else ""
                                    Text("${stringResource(R.string.stack_action_guide_short)}$badge")
                                },
                                leadingIcon = {
                                    Icon(
                                        Icons.Default.MenuBook,
                                        contentDescription = null,
                                        tint = if (state.activeConflictCount > 0) CoralEnergy else ElectricBlue
                                    )
                                },
                                onClick = {
                                    showStackMoreMenu = false
                                    showCompatGuide = true
                                }
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.stack_tab_history)) },
                                leadingIcon = { Icon(Icons.Default.History, contentDescription = null, tint = ElectricBlue) },
                                onClick = {
                                    showStackMoreMenu = false
                                    showHistorySheet = true
                                }
                            )
                        }
                    }
                }

                if (showBottleSourceDialog) {
                    PhotoSourcePickerDialog(
                        title = stringResource(R.string.photo_source_bottle_title),
                        onTakePhoto = { bottleCameraLauncher() },
                        onPickGallery = { bottlePicker.launch(arrayOf("image/*")) },
                        onDismiss = { showBottleSourceDialog = false }
                    )
                }

                if (state.hasGeminiKey) {

                state.bottleScanError?.let { err ->
                    Text(
                        text = err,
                        style = MaterialTheme.typography.labelSmall,
                        color = CoralEnergy,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp)
                    )
                }

                state.scannedBottleDraft?.let { draft ->
                    var nameEn by remember(draft) { mutableStateOf(draft.nameEn) }
                    var nameUk by remember(draft) { mutableStateOf(draft.nameUk) }
                    var doseStr by remember(draft) { mutableStateOf(draft.defaultDose.toString()) }
                    var servingsStr by remember(draft) { mutableStateOf(draft.servingsRemaining?.toInt()?.toString().orEmpty()) }
                    AlertDialog(
                        onDismissRequest = { viewModel.dismissScannedBottle() },
                        title = { Text(if (isUk) "Розпізнана баночка (${draft.modelUsed})" else "Scanned Bottle (${draft.modelUsed})") },
                        text = {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedTextField(
                                    value = if (isUk) nameUk else nameEn,
                                    onValueChange = { if (isUk) nameUk = it else nameEn = it },
                                    label = { Text(if (isUk) "Назва" else "Name") },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth()
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    OutlinedTextField(
                                        value = doseStr,
                                        onValueChange = { doseStr = it },
                                        label = { Text("${if (isUk) "Доза" else "Dose"} (${com.gymtracker.app.domain.EnumDisplayLabels.supplementUnit(draft.unit, isUk)})") },
                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                        singleLine = true,
                                        modifier = Modifier.weight(1f)
                                    )
                                    OutlinedTextField(
                                        value = servingsStr,
                                        onValueChange = { servingsStr = it },
                                        label = { Text(if (isUk) "Порцій" else "Servings") },
                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                        singleLine = true,
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                                draft.notes?.let { n ->
                                    Text(n, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        },
                        confirmButton = {
                            Button(onClick = {
                                val item = SupplementItemEntity(
                                    nameEn = nameEn.trim().ifBlank { draft.nameEn },
                                    nameUk = nameUk.trim().ifBlank { draft.nameUk },
                                    category = draft.category,
                                    defaultDose = doseStr.replace(',', '.').toDoubleOrNull()?.takeIf { it > 0.0 } ?: draft.defaultDose,
                                    unit = draft.unit,
                                    caffeineMgPerServing = draft.caffeineMg,
                                    servingsRemaining = servingsStr.toDoubleOrNull()?.takeIf { it > 0.0 },
                                    notes = draft.notes
                                )
                                val defaultSched = listOf(
                                    SupplementScheduleEntity(
                                        supplementId = 0L,
                                        triggerType = SupplementTrigger.WITH_MEAL,
                                        timeOfDay = LocalTime.of(9, 0)
                                    )
                                )
                                viewModel.saveSupplement(item, defaultSched)
                                viewModel.dismissScannedBottle()
                            }) {
                                Text(if (isUk) "Додати в стек" else "Add to Stack")
                            }
                        },
                        dismissButton = {
                            TextButton(onClick = { viewModel.dismissScannedBottle() }) {
                                Text(stringResource(R.string.action_cancel))
                            }
                        }
                    )
                }

                if (showWebSearchDialog) {
                    var query by remember { mutableStateOf("") }
                    AlertDialog(
                        onDismissRequest = {
                            showWebSearchDialog = false
                            viewModel.dismissWebSearchResult()
                        },
                        title = { Text(if (isUk) "Перевірка БАДів і взаємодій (Search)" else "Supplement Web Search") },
                        text = {
                            Column(
                                modifier = Modifier.verticalScroll(rememberScrollState()),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedTextField(
                                    value = query,
                                    onValueChange = { query = it },
                                    label = { Text(if (isUk) "Назва БАДу або питання" else "Supplement or interaction question") },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth()
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Button(
                                        onClick = { viewModel.searchSupplementWeb(query.ifBlank { if (isUk) "Перевір взаємодії всього мого поточного стеку" else "Check interactions across my current stack" }, isUk) },
                                        enabled = !state.isSearchingWeb
                                    ) {
                                        if (state.isSearchingWeb) {
                                            CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
                                            Spacer(Modifier.width(6.dp))
                                        }
                                        Text(if (isUk) "Шукати" else "Search")
                                    }
                                }
                                state.webSearchError?.let { err ->
                                    Text(err, style = MaterialTheme.typography.bodySmall, color = CoralEnergy)
                                }
                                state.webSearchResult?.let { res ->
                                    Text(
                                        text = res.modelUsed,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = ElectricBlue
                                    )
                                    Text(res.markdown.replace("**", ""), style = MaterialTheme.typography.bodySmall)
                                    if (res.sources.isNotEmpty()) {
                                        HorizontalDivider()
                                        Text(
                                            text = if (isUk) "Джерела:" else "Sources:",
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.Bold
                                        )
                                        res.sources.take(4).forEach { src ->
                                            Text(
                                                text = "• ${src.title}",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = ElectricBlue,
                                                modifier = Modifier.clickable {
                                                    runCatching {
                                                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(src.url)))
                                                    }
                                                }
                                            )
                                        }
                                    }
                                }
                            }
                        },
                        confirmButton = {
                            TextButton(onClick = {
                                showWebSearchDialog = false
                                viewModel.dismissWebSearchResult()
                            }) {
                                Text(stringResource(R.string.action_close))
                            }
                        }
                    )
                }
                }
            }

            when (selectedTab) {
                0 -> NutritionTab(
                    snackbarHostState = snackbarHostState,
                    openQuickAdd = openFoodQuickAdd,
                    onOpenQuickAddConsumed = onOpenFoodQuickAddConsumed
                )
                else -> if (stackSubSection == 0) {
                    StackTodayTab(
                        state = state,
                        isUk = isUk,
                        selectedDayOffset = selectedDayOffset,
                        onSelectDayOffset = { offset ->
                            selectedDayOffset = offset.coerceIn(StackViewModel.MIN_DAY_OFFSET, 0)
                        },
                        hasNotifPerm = hasNotifPerm,
                        canExactAlarm = canExactAlarm,
                        onRequestNotifPerm = openNotifPermission,
                        onOpenExactAlarmSettings = openExactAlarmSettings,
                        onOpenCompatGuide = { showCompatGuide = true },
                        onSeedStarterStack = { viewModel.seedDefaultStack() },
                        onOpenAddManual = {
                            editingItemId = null
                            prefillEntry = null
                            showAddSheet = true
                        },
                        onToggleDose = { viewModel.toggleDose(it) },
                        onOpenDoseTimePicker = { timeTargetDose = it },
                        onTakeAllSlot = { grp, en, uk -> viewModel.takeAllInSlot(grp, en, uk) },
                        onEditItem = { sw ->
                            editingItemId = sw.item.id
                            prefillEntry = null
                            showAddSheet = true
                        },
                        onGoToFoodTab = { selectedTab = 0 },
                        onEditCaffeineLog = { caffeineDialogTarget = it },
                        onRestockClick = { restockTarget = it },
                        onOpenBedtimePicker = { showBedtimeDialog = true },
                        onApplyCreatineSplit = { viewModel.applyCreatineSplitRecommendation() },
                        onTakeActiveSession = { viewModel.takeActiveReminderSession(it) },
                        onSnoozeActiveSession = { viewModel.snoozeActiveReminderSession(it) },
                        onDismissActiveSession = { viewModel.dismissActiveReminderSession(it) }
                    )
                } else {
                    StackInventoryTab(
                        state = state,
                        isUk = isUk,
                        onToggleReminders = { enabled ->
                            if (enabled && !hasNotifPerm && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                notifPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                return@StackInventoryTab
                            }
                            viewModel.setRemindersEnabled(enabled)
                        },
                        onToggleNagReminders = { viewModel.setNagRemindersEnabled(it) },
                        onSelectNagInterval = { viewModel.setNagIntervalMinutes(it) },
                        onSelectNagMaxMinutes = { viewModel.setNagMaxMinutes(it) },
                        onSelectSnoozeMinutes = { viewModel.setSnoozeMinutes(it) },
                        onSelectSoundPreset = { viewModel.setReminderSoundPreset(it) },
                        onToggleUseAlarmVolume = { viewModel.setReminderUseAlarmVolume(it) },
                        onToggleInsistentRing = { viewModel.setReminderInsistentRing(it) },
                        onTestPush = {
                            if (!hasNotifPerm && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                notifPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                            } else {
                                viewModel.scheduleTestReminder()
                            }
                        },
                        onEditItem = { shelf ->
                            editingItemId = shelf.withSchedules.item.id
                            prefillEntry = null
                            showAddSheet = true
                        },
                        onRestockItem = { restockTarget = it }
                    )
                }
            }
        }
    }

    if (showHistorySheet) {
        ModalBottomSheet(
            onDismissRequest = { showHistorySheet = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = stringResource(R.string.stack_tab_history),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                )
                Box(modifier = Modifier.height(520.dp)) {
                    StackHistoryTab(
                        state = state,
                        isUk = isUk,
                        onEditLogTime = { entry ->
                            val isCaf = entry.item?.notes == SupplementRepository.QUICK_CAFFEINE_TAG ||
                                (entry.log.caffeineMg ?: 0) > 0
                            if (isCaf) caffeineDialogTarget = entry else timeTargetLog = entry
                        },
                        onDeleteLog = { viewModel.undoLogs(listOf(it)) }
                    )
                }
            }
        }
    }

    if (showCompatGuide) {
        CompatibilityReferenceSheet(
            isUk = isUk,
            stackInteractions = state.interactions,
            onDismiss = { showCompatGuide = false },
            onAddPreset = { entry ->
                showCompatGuide = false
                editingItemId = null
                prefillEntry = entry
                showAddSheet = true
            }
        )
    }

    if (showAddSheet) {
        AddEditSupplementSheet(
            initial = editingWithSchedules,
            prefill = prefillEntry,
            existingStack = state.shelfItems.map { it.withSchedules },
            bedtimeMinutesOfDay = state.bedtimeMinutesOfDay,
            isUk = isUk,
            onDismiss = {
                showAddSheet = false
                editingItemId = null
                prefillEntry = null
            },
            onSave = { item, schedules ->
                viewModel.saveSupplement(item, schedules)
                showAddSheet = false
                editingItemId = null
                prefillEntry = null
            },
            onDelete = editingWithSchedules?.let { target ->
                {
                    viewModel.deleteSupplement(target.item.id)
                    showAddSheet = false
                    editingItemId = null
                    prefillEntry = null
                }
            }
        )
    }

    restockTarget?.let { target ->
        var amountStr by remember(target.withSchedules.item.id) { mutableStateOf("30") }
        AlertDialog(
            onDismissRequest = { restockTarget = null },
            title = {
                val nm = if (isUk) target.withSchedules.item.nameUk else target.withSchedules.item.nameEn
                Text(stringResource(R.string.stack_restock_dialog_title, nm))
            },
            text = {
                OutlinedTextField(
                    value = amountStr,
                    onValueChange = { amountStr = it },
                    label = { Text(stringResource(R.string.stack_restock_amount_label)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        val add = amountStr.replace(',', '.').toDoubleOrNull() ?: 30.0
                        if (add > 0.0) viewModel.restockSupplement(target.withSchedules.item.id, add)
                        restockTarget = null
                    }
                ) {
                    Text(stringResource(R.string.action_save))
                }
            },
            dismissButton = {
                TextButton(onClick = { restockTarget = null }) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }

    if (showBedtimeDialog) {
        val currentMin = state.bedtimeMinutesOfDay
        var hourStr by remember(currentMin) {
            val h = currentMin / 60
            mutableStateOf(if (h == 0 && currentMin % 60 == 0) "24" else "%02d".format(h))
        }
        var minStr by remember(currentMin) { mutableStateOf("%02d".format(currentMin % 60)) }

        AlertDialog(
            onDismissRequest = { showBedtimeDialog = false },
            title = { Text(stringResource(R.string.stack_bedtime_label)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = hourStr,
                            onValueChange = { hourStr = it.filter(Char::isDigit).take(2) },
                            label = { Text("HH (0-24)") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = minStr,
                            onValueChange = { minStr = it.filter(Char::isDigit).take(2) },
                            label = { Text("MM") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        AssistChip(onClick = { hourStr = "23"; minStr = "00" }, label = { Text("23:00") })
                        AssistChip(onClick = { hourStr = "23"; minStr = "30" }, label = { Text("23:30") })
                        AssistChip(onClick = { hourStr = "24"; minStr = "00" }, label = { Text("24:00") })
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val hRaw = hourStr.toIntOrNull() ?: 24
                        val h = if (hRaw >= 24) 0 else hRaw.coerceIn(0, 23)
                        val m = (minStr.toIntOrNull() ?: 0).coerceIn(0, 59)
                        viewModel.setBedtimeMinutes(h * 60 + m)
                        showBedtimeDialog = false
                    }
                ) {
                    Text(stringResource(R.string.action_save))
                }
            },
            dismissButton = {
                TextButton(onClick = { showBedtimeDialog = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }

    timeTargetDose?.let { dose ->
        val zone = ZoneId.systemDefault()
        val existingLogId = dose.takenTodayLogId
        val baseDate = dose.takenAt?.atZone(zone)?.toLocalDate() ?: state.selectedDate
        val initTime = dose.takenAt?.atZone(zone)?.toLocalTime()
            ?: dose.schedule?.timeOfDay
            ?: LocalTime.now(zone)
        val schedTime = dose.schedule?.timeOfDay
        val name = if (isUk) dose.item.nameUk else dose.item.nameEn
        IntakeTimePickerDialog(
            title = "$name • ${stringResource(R.string.stack_time_dialog_title)}",
            baseDate = baseDate,
            initialTime = initTime,
            scheduledTime = schedTime,
            onDismiss = { timeTargetDose = null },
            onConfirm = { newInstant ->
                if (existingLogId != null) {
                    viewModel.updateLogTime(existingLogId, newInstant)
                } else {
                    viewModel.logDoseAtTime(dose, newInstant)
                }
                timeTargetDose = null
            }
        )
    }

    timeTargetLog?.let { entry ->
        val zone = ZoneId.systemDefault()
        val zdt = entry.log.takenAt.atZone(zone)
        val name = entry.item?.let { if (isUk) it.nameUk else it.nameEn }
            ?: stringResource(R.string.stack_time_dialog_title)
        IntakeTimePickerDialog(
            title = "$name • ${stringResource(R.string.stack_time_dialog_title)}",
            baseDate = zdt.toLocalDate(),
            initialTime = zdt.toLocalTime(),
            scheduledTime = null,
            onDismiss = { timeTargetLog = null },
            onConfirm = { newInstant ->
                viewModel.updateLogTime(entry.log.id, newInstant)
                timeTargetLog = null
            }
        )
    }

    if (showCustomCaffeineDialog) {
        val zone = ZoneId.systemDefault()
        CaffeineLogTimeDialog(
            title = stringResource(R.string.stack_caffeine_dialog_title),
            baseDate = LocalDate.now(zone),
            initialTime = LocalTime.now(zone),
            initialMg = 100,
            onDismiss = { showCustomCaffeineDialog = false },
            onConfirm = { mg, instant ->
                viewModel.logQuickCaffeine(mg, "Coffee / Caffeine", "Кава / Кофеїн", instant)
                showCustomCaffeineDialog = false
            }
        )
    }

    caffeineDialogTarget?.let { entry ->
        val zone = ZoneId.systemDefault()
        val zdt = entry.log.takenAt.atZone(zone)
        val initMg = entry.log.caffeineMg ?: entry.item?.caffeineMgPerServing ?: 100
        CaffeineLogTimeDialog(
            title = stringResource(R.string.stack_caffeine_edit_title),
            baseDate = zdt.toLocalDate(),
            initialTime = zdt.toLocalTime(),
            initialMg = initMg,
            onDismiss = { caffeineDialogTarget = null },
            onDelete = {
                viewModel.undoLogs(listOf(entry.log.id))
                caffeineDialogTarget = null
            },
            onConfirm = { mg, newInstant ->
                viewModel.updateLogTime(entry.log.id, newInstant, caffeineMgOverride = mg)
                caffeineDialogTarget = null
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun IntakeTimePickerDialog(
    title: String,
    baseDate: LocalDate,
    initialTime: LocalTime,
    scheduledTime: LocalTime?,
    onDismiss: () -> Unit,
    onConfirm: (Instant) -> Unit
) {
    val zone = ZoneId.systemDefault()
    var selectedTime by remember { mutableStateOf(initialTime) }
    var relativeOffsetMin by remember { mutableStateOf<Long?>(null) }
    var pickerRev by remember { mutableIntStateOf(0) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title, maxLines = 2, overflow = TextOverflow.Ellipsis) },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    AssistChip(
                        onClick = {
                            relativeOffsetMin = 0L
                            selectedTime = LocalTime.now(zone)
                            pickerRev++
                        },
                        label = { Text(stringResource(R.string.stack_time_now), maxLines = 1) }
                    )
                    listOf(
                        30L to stringResource(R.string.stack_time_offset_30m),
                        60L to stringResource(R.string.stack_time_offset_1h),
                        120L to stringResource(R.string.stack_time_offset_2h)
                    ).forEach { (mins, label) ->
                        AssistChip(
                            onClick = {
                                relativeOffsetMin = mins
                                selectedTime = Instant.now().minusSeconds(mins * 60L).atZone(zone).toLocalTime()
                                pickerRev++
                            },
                            label = { Text(label, maxLines = 1) }
                        )
                    }
                    scheduledTime?.let { st ->
                        val stStr = st.format(DateTimeFormatter.ofPattern("HH:mm"))
                        AssistChip(
                            onClick = {
                                relativeOffsetMin = null
                                selectedTime = st
                                pickerRev++
                            },
                            label = { Text(stringResource(R.string.stack_time_on_schedule, stStr), maxLines = 1) }
                        )
                    }
                }

                key(pickerRev) {
                    val tpState = rememberTimePickerState(
                        initialHour = selectedTime.hour,
                        initialMinute = selectedTime.minute,
                        is24Hour = true
                    )
                    LaunchedEffect(tpState.hour, tpState.minute) {
                        val picked = LocalTime.of(tpState.hour, tpState.minute)
                        if (picked != selectedTime) {
                            relativeOffsetMin = null
                            selectedTime = picked
                        }
                    }
                    TimePicker(state = tpState)
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val chosenInstant = com.gymtracker.app.domain.StackDayClock.resolvePickerInstant(
                        selectedLogicalDate = baseDate,
                        selectedTime = selectedTime,
                        relativeOffsetMinutes = relativeOffsetMin,
                        now = Instant.now(),
                        zoneId = zone
                    )
                    onConfirm(chosenInstant)
                }
            ) {
                Text(stringResource(R.string.action_save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel))
            }
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun CaffeineLogTimeDialog(
    title: String,
    baseDate: LocalDate,
    initialTime: LocalTime,
    initialMg: Int,
    onDismiss: () -> Unit,
    onDelete: (() -> Unit)? = null,
    onConfirm: (Int, Instant) -> Unit
) {
    val zone = ZoneId.systemDefault()
    var mgText by remember { mutableStateOf(initialMg.coerceAtLeast(1).toString()) }
    var selectedTime by remember { mutableStateOf(initialTime) }
    var relativeOffsetMin by remember { mutableStateOf<Long?>(null) }
    var pickerRev by remember { mutableIntStateOf(0) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title, maxLines = 2, overflow = TextOverflow.Ellipsis) },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf(75, 100, 160).forEach { presetMg ->
                        FilterChip(
                            selected = mgText.toIntOrNull() == presetMg,
                            onClick = { mgText = presetMg.toString() },
                            label = { Text("$presetMg mg", maxLines = 1) }
                        )
                    }
                }
                OutlinedTextField(
                    value = mgText,
                    onValueChange = { mgText = it.filter(Char::isDigit).take(4) },
                    label = { Text(stringResource(R.string.stack_field_caffeine)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    AssistChip(
                        onClick = {
                            relativeOffsetMin = 0L
                            selectedTime = LocalTime.now(zone)
                            pickerRev++
                        },
                        label = { Text(stringResource(R.string.stack_time_now), maxLines = 1) }
                    )
                    listOf(
                        30L to stringResource(R.string.stack_time_offset_30m),
                        60L to stringResource(R.string.stack_time_offset_1h),
                        120L to stringResource(R.string.stack_time_offset_2h),
                        180L to stringResource(R.string.stack_time_offset_3h)
                    ).forEach { (mins, label) ->
                        AssistChip(
                            onClick = {
                                relativeOffsetMin = mins
                                selectedTime = Instant.now().minusSeconds(mins * 60L).atZone(zone).toLocalTime()
                                pickerRev++
                            },
                            label = { Text(label, maxLines = 1) }
                        )
                    }
                }

                key(pickerRev) {
                    val tpState = rememberTimePickerState(
                        initialHour = selectedTime.hour,
                        initialMinute = selectedTime.minute,
                        is24Hour = true
                    )
                    LaunchedEffect(tpState.hour, tpState.minute) {
                        val picked = LocalTime.of(tpState.hour, tpState.minute)
                        if (picked != selectedTime) {
                            relativeOffsetMin = null
                            selectedTime = picked
                        }
                    }
                    TimePicker(state = tpState)
                }
            }
        },
        confirmButton = {
            val parsedMg = mgText.toIntOrNull()?.coerceIn(1, 1500) ?: 100
            Button(
                onClick = {
                    val chosenInstant = com.gymtracker.app.domain.StackDayClock.resolvePickerInstant(
                        selectedLogicalDate = baseDate,
                        selectedTime = selectedTime,
                        relativeOffsetMinutes = relativeOffsetMin,
                        now = Instant.now(),
                        zoneId = zone
                    )
                    onConfirm(parsedMg, chosenInstant)
                }
            ) {
                Text(stringResource(R.string.action_save))
            }
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                if (onDelete != null) {
                    TextButton(onClick = onDelete) {
                        Text(stringResource(R.string.action_delete), color = CoralEnergy)
                    }
                }
                TextButton(onClick = onDismiss) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        }
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StackTodayTab(
    state: StackUiState,
    isUk: Boolean,
    selectedDayOffset: Int,
    onSelectDayOffset: (Int) -> Unit,
    hasNotifPerm: Boolean,
    canExactAlarm: Boolean,
    onRequestNotifPerm: () -> Unit,
    onOpenExactAlarmSettings: () -> Unit,
    onOpenCompatGuide: () -> Unit,
    onSeedStarterStack: () -> Unit,
    onOpenAddManual: () -> Unit,
    onToggleDose: (StackDoseItemUi) -> Unit,
    onOpenDoseTimePicker: (StackDoseItemUi) -> Unit,
    onTakeAllSlot: (StackSlotGroupUi, String, String) -> Unit,
    onEditItem: (SupplementWithSchedules) -> Unit,
    onGoToFoodTab: () -> Unit,
    onEditCaffeineLog: (StackLogEntryUi) -> Unit,
    onRestockClick: (StackShelfItemUi) -> Unit,
    onOpenBedtimePicker: () -> Unit,
    onApplyCreatineSplit: () -> Unit,
    onTakeActiveSession: (ActiveStackReminderUi) -> Unit,
    onSnoozeActiveSession: (Int) -> Unit,
    onDismissActiveSession: (Int) -> Unit
) {
    val expandedOverrides = remember { mutableStateMapOf<StackTimeSlot, Boolean>() }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 92.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (state.isStackEmpty) {
            item {
                ObsidianCard(highlightedBorder = ElectricBlue, modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(Icons.Default.Medication, contentDescription = null, tint = ElectricBlue)
                            Text(
                                text = stringResource(R.string.stack_empty_title),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Text(
                            text = stringResource(R.string.stack_empty_desc),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Button(
                            onClick = onSeedStarterStack,
                            shape = RoundedCornerShape(18.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(stringResource(R.string.stack_seed_cta))
                        }
                        OutlinedButton(
                            onClick = onOpenAddManual,
                            shape = RoundedCornerShape(18.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(stringResource(R.string.stack_add_manual))
                        }
                    }
                }
            }
        } else {
            // 0. Compact Date Switcher (< Yesterday | Today >) clamped to [-7..0]
            item(key = "stack_date_switcher") {
                val isToday = selectedDayOffset == 0
                val canStepBack = selectedDayOffset > StackViewModel.MIN_DAY_OFFSET
                val canStepForward = selectedDayOffset < 0
                val locale = if (isUk) Locale("uk", "UA") else Locale.ENGLISH
                val shortDateStr = remember(state.selectedDate, isUk) {
                    state.selectedDate.format(DateTimeFormatter.ofPattern("d MMM", locale))
                }
                val primaryDayLabel = when (selectedDayOffset) {
                    0 -> stringResource(R.string.stack_history_today)
                    -1 -> stringResource(R.string.stack_history_yesterday)
                    else -> state.selectedDate.format(DateTimeFormatter.ofPattern("EEE, d MMM", locale))
                }
                val centerLabel = if (selectedDayOffset >= -1) {
                    "$primaryDayLabel • $shortDateStr"
                } else {
                    primaryDayLabel
                }

                ObsidianCard(
                    highlightedBorder = if (!isToday) ElectricBlue else null,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 6.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        IconButton(
                            onClick = { onSelectDayOffset(selectedDayOffset - 1) },
                            enabled = canStepBack,
                            modifier = Modifier.size(36.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.ChevronLeft,
                                contentDescription = if (isUk) "Попередній день" else "Previous day",
                                tint = if (canStepBack) {
                                    MaterialTheme.colorScheme.onSurface
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f)
                                }
                            )
                        }

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .clickable(enabled = !isToday) { onSelectDayOffset(0) }
                                .padding(horizontal = 8.dp, vertical = 4.dp)
                        ) {
                            Text(
                                text = centerLabel,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                                color = if (isToday) MaterialTheme.colorScheme.onSurface else ElectricBlue,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (!isToday) {
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = ElectricBlue.copy(alpha = 0.16f)
                                ) {
                                    Text(
                                        text = stringResource(R.string.stack_history_today),
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = ElectricBlue,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                    )
                                }
                            }
                        }

                        IconButton(
                            onClick = { onSelectDayOffset(selectedDayOffset + 1) },
                            enabled = canStepForward,
                            modifier = Modifier.size(36.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.ChevronRight,
                                contentDescription = if (isUk) "Наступний день" else "Next day",
                                tint = if (canStepForward) {
                                    MaterialTheme.colorScheme.onSurface
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f)
                                }
                            )
                        }
                    }
                }
            }

            // 1. Slim Daily Checklist Header Card (Apple Health / SuppCo ring + streak + compat shortcut)
            item {
                val total = state.totalDueTodayCount.coerceAtLeast(1)
                val prog = (state.takenTodayCount.toFloat() / total.toFloat()).coerceIn(0f, 1f)
                val allDone = state.totalDueTodayCount > 0 && state.takenTodayCount >= state.totalDueTodayCount

                ObsidianCard(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center, modifier = Modifier.size(54.dp)) {
                            CircularProgressIndicator(
                                progress = { prog },
                                color = if (allDone) EmeraldRest else ElectricBlue,
                                trackColor = CardElevated,
                                strokeWidth = 5.dp,
                                strokeCap = StrokeCap.Round,
                                modifier = Modifier.fillMaxSize()
                            )
                            Text(
                                text = "${state.takenTodayCount}/${state.totalDueTodayCount}",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.ExtraBold,
                                color = if (allDone) EmeraldRest else MaterialTheme.colorScheme.onSurface
                            )
                        }
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = stringResource(R.string.stack_progress_title),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                            ScaleBadgePill(
                                text = stringResource(
                                    R.string.stack_streak_adherence,
                                    state.streakDays,
                                    state.adherence14dPercent
                                ),
                                color = if (allDone) EmeraldRest else ElectricBlue
                            )
                        }
                    }
                }
            }
        }

        // 2. Permission Alert Banner (ONLY when reminders enabled and permission missing)
        if (state.remindersEnabled && (!hasNotifPerm || !canExactAlarm)) {
            item {
                val isNotifMissing = !hasNotifPerm
                ObsidianCard(highlightedBorder = GoldPr, modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(Icons.Default.NotificationsActive, contentDescription = null, tint = GoldPr)
                        Text(
                            text = if (isNotifMissing) stringResource(R.string.stack_perm_notif_banner)
                            else stringResource(R.string.stack_perm_exact_banner),
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedButton(
                            onClick = if (isNotifMissing) onRequestNotifPerm else onOpenExactAlarmSettings,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Text(stringResource(R.string.stack_perm_grant_btn), maxLines = 1)
                        }
                    }
                }
            }
        }

        // 2.5 Active Nagging / Snoozed Reminder Banner (today only)
        if (selectedDayOffset == 0 && state.activeReminderSessions.isNotEmpty()) {
            items(state.activeReminderSessions, key = { "active_rem_${it.minuteOfDay}" }) { session ->
                val isNagging = session.status == ActiveReminderStatus.NAGGING
                val slotTime = LocalTime.of(
                    (session.minuteOfDay / 60).coerceIn(0, 23),
                    (session.minuteOfDay % 60).coerceIn(0, 59)
                ).format(DateTimeFormatter.ofPattern("HH:mm"))
                val nextPingStr = Instant.ofEpochMilli(session.nextTriggerEpochMs)
                    .atZone(ZoneId.systemDefault())
                    .toLocalTime()
                    .format(DateTimeFormatter.ofPattern("HH:mm"))
                val namesStr = (if (isUk) session.itemNamesUk else session.itemNamesEn).joinToString(", ")

                ObsidianCard(
                    highlightedBorder = if (isNagging) CoralEnergy else ElectricBlue,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                Icons.Default.NotificationsActive,
                                contentDescription = null,
                                tint = if (isNagging) CoralEnergy else ElectricBlue,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = if (isNagging) {
                                    stringResource(R.string.stack_active_banner_nagging, slotTime)
                                } else {
                                    stringResource(R.string.stack_active_banner_snoozed, slotTime)
                                },
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                text = if (isNagging) {
                                    stringResource(R.string.stack_active_banner_next_ping, nextPingStr, session.nagCount + 1)
                                } else {
                                    stringResource(R.string.stack_active_banner_snoozed_until, nextPingStr)
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (namesStr.isNotBlank()) {
                            Text(
                                text = namesStr,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Button(
                                onClick = { onTakeActiveSession(session) },
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Text(stringResource(R.string.stack_notif_action_take), maxLines = 1)
                            }
                            OutlinedButton(
                                onClick = { onSnoozeActiveSession(session.minuteOfDay) },
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                shape = RoundedCornerShape(14.dp)
                            ) {
                                Text(
                                    stringResource(R.string.stack_notif_action_snooze_min, state.snoozeMinutes),
                                    maxLines = 1
                                )
                            }
                            OutlinedButton(
                                onClick = { onDismissActiveSession(session.minuteOfDay) },
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                shape = RoundedCornerShape(14.dp)
                            ) {
                                Text(stringResource(R.string.stack_active_banner_stop), maxLines = 1)
                            }
                        }
                    }
                }
            }
        }

        // 3. Slim Active Conflict Strip (ONLY if CONFLICT exists)
        if (state.activeConflictCount > 0) {
            item {
                ObsidianCard(
                    highlightedBorder = CoralEnergy,
                    onClick = onOpenCompatGuide,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Default.Warning, contentDescription = null, tint = CoralEnergy, modifier = Modifier.size(18.dp))
                        Text(
                            text = stringResource(R.string.stack_conflict_banner_count, state.activeConflictCount),
                            style = MaterialTheme.typography.labelLarge,
                            color = CoralEnergy,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }

        // 4. Chronological Grouped Time-Slot Cards (Medisafe / Apple Health pattern)
        items(state.slotGroups, key = { "slot_${it.slot.name}" }) { group ->
            val slotShortEn = slotShortLabelEn(group.slot)
            val slotShortUk = slotShortLabelUk(group.slot)
            val isExpanded = expandedOverrides[group.slot] ?: !group.isComplete

            StackSlotGroupCard(
                group = group,
                isUk = isUk,
                isExpanded = isExpanded,
                onToggleExpand = { expandedOverrides[group.slot] = !isExpanded },
                onTakeAll = { onTakeAllSlot(group, slotShortEn, slotShortUk) },
                onToggleDose = onToggleDose,
                onOpenDoseTimePicker = onOpenDoseTimePicker,
                onEditItem = onEditItem
            )
        }

        // 5. Low-Stock Banner (only if low stock)
        if (state.lowStockItems.isNotEmpty()) {
            item {
                ObsidianCard(highlightedBorder = GoldPr, modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Default.Warning, contentDescription = null, tint = GoldPr, modifier = Modifier.size(18.dp))
                            Text(
                                text = stringResource(R.string.stack_low_stock_title),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = GoldPr
                            )
                        }
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            state.lowStockItems.forEach { itemUi ->
                                val nm = if (isUk) itemUi.withSchedules.item.nameUk else itemUi.withSchedules.item.nameEn
                                val rem = itemUi.withSchedules.item.servingsRemaining?.roundToInt() ?: 0
                                AssistChip(
                                    onClick = { onRestockClick(itemUi) },
                                    label = { Text("$nm ($rem) +", maxLines = 1) }
                                )
                            }
                        }
                    }
                }
            }
        }

        if (state.optionalWorkoutDayDoses.isNotEmpty()) {
            item(key = "stack_optional_workout_days_card") {
                var optionalExpanded by rememberSaveable { mutableStateOf(false) }
                ObsidianCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { optionalExpanded = !optionalExpanded },
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = stringResource(R.string.stack_workout_days_optional_title),
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = stringResource(
                                        R.string.stack_workout_days_optional_sub,
                                        state.optionalWorkoutDayDoses.size
                                    ),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Icon(
                                imageVector = if (optionalExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        AnimatedVisibility(visible = optionalExpanded) {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                state.optionalWorkoutDayDoses.forEach { dose ->
                                    key(dose.item.id, dose.schedule?.id) {
                                        val nm = if (isUk) dose.item.nameUk else dose.item.nameEn
                                        val taken = dose.takenTodayLogId != null
                                        val doseLabel = "${formatDose(dose.item.defaultDose)} ${unitLabel(dose.item.unit, isUk)}"
                                        val schedLabel = dose.schedule?.let { sched ->
                                            val trig = stringResource(triggerLabelRes(sched.triggerType))
                                            val time = sched.timeOfDay?.format(DateTimeFormatter.ofPattern("HH:mm"))
                                            if (time != null) "$time • $trig" else trig
                                        }
                                        val takenHhmm = if (taken && dose.takenAt != null) {
                                            dose.takenAt.atZone(ZoneId.systemDefault()).toLocalTime()
                                                .format(DateTimeFormatter.ofPattern("HH:mm"))
                                        } else null

                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(RoundedCornerShape(12.dp))
                                                .background(CardElevated)
                                                .clickable { onToggleDose(dose) }
                                                .padding(horizontal = 12.dp, vertical = 10.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Column(
                                                modifier = Modifier.weight(1f),
                                                verticalArrangement = Arrangement.spacedBy(2.dp)
                                            ) {
                                                Text(
                                                    text = nm,
                                                    style = MaterialTheme.typography.bodyMedium,
                                                    fontWeight = FontWeight.SemiBold,
                                                    textDecoration = if (taken) TextDecoration.LineThrough else TextDecoration.None,
                                                    color = if (taken) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface
                                                )
                                                Text(
                                                    text = if (schedLabel != null) "$doseLabel • $schedLabel" else doseLabel,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                                if (takenHhmm != null) {
                                                    Surface(
                                                        shape = RoundedCornerShape(8.dp),
                                                        color = EmeraldRest.copy(alpha = 0.14f),
                                                        onClick = { onOpenDoseTimePicker(dose) }
                                                    ) {
                                                        Row(
                                                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                                                            verticalAlignment = Alignment.CenterVertically,
                                                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                                                        ) {
                                                            Text(
                                                                text = stringResource(R.string.stack_taken_at, takenHhmm),
                                                                style = MaterialTheme.typography.labelSmall,
                                                                color = EmeraldRest,
                                                                fontWeight = FontWeight.SemiBold
                                                            )
                                                            Icon(
                                                                Icons.Default.AccessTime,
                                                                contentDescription = stringResource(R.string.stack_edit_time_cd),
                                                                tint = EmeraldRest,
                                                                modifier = Modifier.size(12.dp)
                                                            )
                                                        }
                                                    }
                                                }
                                            }
                                            Checkbox(
                                                checked = taken,
                                                onCheckedChange = { onToggleDose(dose) }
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

        // 6. Compact Caffeine & Sleep Guard Card (below checklist!)
        state.caffeineAnalysis?.let { caf ->
            item {
                val statusColor = when (caf.status) {
                    CaffeineSleepStatus.SAFE -> EmeraldRest
                    CaffeineSleepStatus.MODERATE -> GoldPr
                    CaffeineSleepStatus.HIGH -> CoralEnergy
                }
                val statusLabel = when (caf.status) {
                    CaffeineSleepStatus.SAFE -> stringResource(R.string.stack_caffeine_safe)
                    CaffeineSleepStatus.MODERATE -> stringResource(R.string.stack_caffeine_moderate)
                    CaffeineSleepStatus.HIGH -> stringResource(R.string.stack_caffeine_high)
                }
                val bedLabel = if (caf.bedtimeLocal == LocalTime.MIDNIGHT) "24:00"
                else caf.bedtimeLocal.format(DateTimeFormatter.ofPattern("HH:mm"))

                ObsidianCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Default.Coffee, contentDescription = null, tint = GoldPr, modifier = Modifier.size(18.dp))
                                Text(
                                    text = stringResource(R.string.stack_caffeine_title),
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = CardElevated,
                                onClick = onOpenBedtimePicker
                            ) {
                                Text(
                                    text = stringResource(R.string.stack_caffeine_bed_target, bedLabel),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = ElectricBlue,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                )
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column {
                                Text(
                                    text = stringResource(R.string.stack_caffeine_now, caf.activeMgNow.roundToInt()),
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "${stringResource(R.string.stack_caffeine_bed_proj, bedLabel, caf.projectedMgAtBedtime.roundToInt())} • ${stringResource(R.string.stack_caffeine_total_today, caf.totalTodayMg)}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                caf.safeSleepInstant?.let { safeAt ->
                                    if (caf.projectedMgAtBedtime > caf.sleepThresholdMg) {
                                        val timeStr = safeAt.atZone(ZoneId.systemDefault()).toLocalTime()
                                            .format(DateTimeFormatter.ofPattern("HH:mm"))
                                        Text(
                                            text = stringResource(R.string.stack_caffeine_safe_from, timeStr),
                                            style = MaterialTheme.typography.labelMedium,
                                            color = GoldPr
                                        )
                                    }
                                }
                            }
                            ScaleBadgePill(text = statusLabel, color = statusColor)
                        }

                        val hasCaffeine = caf.activeMgNow > 0.5 || caf.totalTodayMg > 0
                        var zeroCafChartExpanded by rememberSaveable { mutableStateOf(false) }
                        if (hasCaffeine) {
                            CaffeineDecayChart(
                                analysis = caf,
                                now = Instant.now()
                            )
                        } else {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable { zeroCafChartExpanded = !zeroCafChartExpanded }
                                    .padding(vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = stringResource(
                                        if (zeroCafChartExpanded) R.string.stack_caffeine_hide_chart
                                        else R.string.stack_caffeine_show_chart
                                    ),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = ElectricBlue
                                )
                                Icon(
                                    imageVector = if (zeroCafChartExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                                    contentDescription = null,
                                    tint = ElectricBlue,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            AnimatedVisibility(visible = zeroCafChartExpanded) {
                                CaffeineDecayChart(
                                    analysis = caf,
                                    now = Instant.now()
                                )
                            }
                        }

                        if (state.todayFoodCaffeineLogs.isNotEmpty() || state.todayCaffeineLogs.isNotEmpty()) {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                state.todayFoodCaffeineLogs.forEach { fl ->
                                    val hhmm = fl.loggedAt.atZone(ZoneId.systemDefault()).toLocalTime()
                                        .format(DateTimeFormatter.ofPattern("HH:mm"))
                                    Surface(
                                        shape = RoundedCornerShape(10.dp),
                                        color = CardElevated,
                                        onClick = onGoToFoodTab
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            Icon(Icons.Default.Coffee, contentDescription = null, tint = GoldPr, modifier = Modifier.size(13.dp))
                                            Text(
                                                text = "${fl.localizedName(isUk)} • ${fl.caffeineMg} ${stringResource(R.string.unit_mg)} • $hhmm",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                        }
                                    }
                                }
                                state.todayCaffeineLogs.forEach { entry ->
                                    val mgVal = entry.log.caffeineMg ?: entry.item?.caffeineMgPerServing ?: 0
                                    val hhmm = entry.log.takenAt.atZone(ZoneId.systemDefault()).toLocalTime()
                                        .format(DateTimeFormatter.ofPattern("HH:mm"))
                                    val itemLabel = entry.item?.let { if (isUk) it.nameUk else it.nameEn } ?: ""
                                    Surface(
                                        shape = RoundedCornerShape(10.dp),
                                        color = CardElevated,
                                        onClick = { onEditCaffeineLog(entry) }
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            Icon(Icons.Default.AccessTime, contentDescription = null, tint = GoldPr, modifier = Modifier.size(13.dp))
                                            Text(
                                                text = if (itemLabel.isNotBlank()) "$itemLabel • $mgVal ${stringResource(R.string.unit_mg)} • $hhmm" else "$mgVal ${stringResource(R.string.unit_mg)} • $hhmm",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        OutlinedButton(
                            onClick = onGoToFoodTab,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Default.Coffee, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(R.string.stack_caffeine_log_in_food))
                        }
                    }
                }
            }
        }

        if (state.stackRecommendations.isNotEmpty()) {
            item(key = "stack_insights_card") {
                StackInsightsCollapsibleCard(
                    recommendations = state.stackRecommendations,
                    isUk = isUk,
                    onApplyCreatineSplit = onApplyCreatineSplit
                )
            }
        }
    }
}

@Composable
private fun StackSlotGroupCard(
    group: StackSlotGroupUi,
    isUk: Boolean,
    isExpanded: Boolean,
    onToggleExpand: () -> Unit,
    onTakeAll: () -> Unit,
    onToggleDose: (StackDoseItemUi) -> Unit,
    onOpenDoseTimePicker: (StackDoseItemUi) -> Unit,
    onEditItem: (SupplementWithSchedules) -> Unit
) {
    val slotTitle = stringResource(slotShortLabelRes(group.slot))
    val slotIcon = slotIcon(group.slot)
    val haptics = LocalHapticFeedback.current

    ObsidianCard(
        highlightedBorder = if (group.isComplete) EmeraldRest.copy(alpha = 0.45f) else null,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            // Group Header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onToggleExpand)
                    .padding(horizontal = 14.dp, vertical = 11.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = if (group.isComplete) Icons.Default.Check else slotIcon,
                    contentDescription = null,
                    tint = if (group.isComplete) EmeraldRest else ElectricBlue,
                    modifier = Modifier.size(20.dp)
                )
                Text(
                    text = if (group.isComplete) {
                        stringResource(R.string.stack_slot_done_header, slotTitle, group.takenCount, group.totalCount)
                    } else {
                        slotTitle
                    },
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = if (group.isComplete) EmeraldRest else MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f)
                )

                if (!group.isComplete && group.pendingCount >= 2) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = ElectricBlue.copy(alpha = 0.16f),
                        onClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            onTakeAll()
                        }
                    ) {
                        Text(
                            text = stringResource(R.string.stack_take_all),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = ElectricBlue,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                } else if (!group.isComplete) {
                    Text(
                        text = "${group.takenCount}/${group.totalCount}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Icon(
                    imageVector = if (isExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
            }

            AnimatedVisibility(visible = isExpanded) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    group.doses.forEach { doseUi ->
                        key(doseUi.item.id, doseUi.schedule?.id) {
                            HorizontalDivider(
                                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f),
                                modifier = Modifier.padding(horizontal = 14.dp)
                            )
                            StackDoseRow(
                                doseUi = doseUi,
                                isUk = isUk,
                                onToggle = {
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onToggleDose(doseUi)
                                },
                                onPickTime = { onOpenDoseTimePicker(doseUi) },
                                onEdit = { onEditItem(doseUi.withSchedules) }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StackDoseRow(
    doseUi: StackDoseItemUi,
    isUk: Boolean,
    onToggle: () -> Unit,
    onPickTime: () -> Unit,
    onEdit: () -> Unit
) {
    val item = doseUi.item
    val taken = doseUi.takenTodayLogId != null
    val name = if (isUk) item.nameUk else item.nameEn
    val doseStr = "${formatDose(item.defaultDose)} ${unitLabel(item.unit, isUk)}"

    val takenHhmm = if (taken && doseUi.takenAt != null) {
        doseUi.takenAt.atZone(ZoneId.systemDefault()).toLocalTime()
            .format(DateTimeFormatter.ofPattern("HH:mm"))
    } else null

    val scheduleSubtitle = if (doseUi.schedule != null) {
        val trig = stringResource(triggerLabelRes(doseUi.schedule.triggerType))
        val time = doseUi.schedule.timeOfDay?.format(DateTimeFormatter.ofPattern("HH:mm"))
        if (time != null) "$time • $trig" else trig
    } else {
        stringResource(R.string.stack_no_schedule_hint)
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onToggle)
            .padding(start = 14.dp, end = 4.dp, top = 11.dp, bottom = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(
            modifier = Modifier
                .size(30.dp)
                .clip(CircleShape)
                .background(if (taken) EmeraldRest else CardElevated)
                .then(
                    if (!taken) Modifier.border(1.5.dp, ElectricBlue.copy(alpha = 0.7f), CircleShape)
                    else Modifier
                ),
            contentAlignment = Alignment.Center
        ) {
            if (taken) {
                Icon(
                    Icons.Default.Check,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.size(18.dp)
                )
            } else if (item.category == SupplementCategory.PRE_WORKOUT) {
                Icon(
                    Icons.Default.Bolt,
                    contentDescription = null,
                    tint = ElectricBlue,
                    modifier = Modifier.size(16.dp)
                )
            }
        }

        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = name,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    textDecoration = if (taken) TextDecoration.LineThrough else TextDecoration.None,
                    color = if (taken) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                Surface(shape = RoundedCornerShape(8.dp), color = CardElevated) {
                    Text(
                        text = doseStr,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (taken) MaterialTheme.colorScheme.onSurfaceVariant else ElectricBlue,
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                    )
                }
            }

            if (takenHhmm != null) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = EmeraldRest.copy(alpha = 0.14f),
                    onClick = onPickTime
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.stack_taken_at, takenHhmm),
                            style = MaterialTheme.typography.labelSmall,
                            color = EmeraldRest,
                            fontWeight = FontWeight.SemiBold
                        )
                        Icon(
                            Icons.Default.AccessTime,
                            contentDescription = stringResource(R.string.stack_edit_time_cd),
                            tint = EmeraldRest,
                            modifier = Modifier.size(12.dp)
                        )
                    }
                }
            } else {
                Text(
                    text = scheduleSubtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            if (!taken && doseUi.liveWarning?.kind == InteractionKind.CONFLICT) {
                ScaleBadgePill(
                    text = if (isUk) doseUi.liveWarning.titleUk else doseUi.liveWarning.titleEn,
                    color = CoralEnergy
                )
            }
        }

        if (!taken) {
            IconButton(onClick = onPickTime) {
                Icon(
                    Icons.Default.AccessTime,
                    contentDescription = stringResource(R.string.stack_log_custom_time_cd),
                    tint = ElectricBlue,
                    modifier = Modifier.size(18.dp)
                )
            }
        }

        IconButton(onClick = onEdit) {
            Icon(
                Icons.Default.Edit,
                contentDescription = stringResource(R.string.stack_edit_title),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StackInventoryTab(
    state: StackUiState,
    isUk: Boolean,
    onToggleReminders: (Boolean) -> Unit,
    onToggleNagReminders: (Boolean) -> Unit,
    onSelectNagInterval: (Int) -> Unit,
    onSelectNagMaxMinutes: (Int) -> Unit,
    onSelectSnoozeMinutes: (Int) -> Unit,
    onSelectSoundPreset: (StackReminderSoundPreset) -> Unit,
    onToggleUseAlarmVolume: (Boolean) -> Unit,
    onToggleInsistentRing: (Boolean) -> Unit,
    onTestPush: () -> Unit,
    onEditItem: (StackShelfItemUi) -> Unit,
    onRestockItem: (StackShelfItemUi) -> Unit
) {
    val context = LocalContext.current
    val previewScope = rememberCoroutineScope()
    var playingPreview by remember { mutableStateOf(false) }
    var mediaPlayer by remember { mutableStateOf<MediaPlayer?>(null) }
    var activeRingtone by remember { mutableStateOf<Ringtone?>(null) }
    var ringtoneStopJob by remember { mutableStateOf<Job?>(null) }

    fun stopSoundPreview() {
        ringtoneStopJob?.cancel()
        ringtoneStopJob = null
        runCatching { activeRingtone?.stop() }
        activeRingtone = null
        runCatching { mediaPlayer?.stop() }
        runCatching { mediaPlayer?.release() }
        mediaPlayer = null
        playingPreview = false
    }

    fun toggleSoundPreview() {
        if (playingPreview) {
            stopSoundPreview()
            return
        }
        val attrs = StackReminderNotifier.audioAttributesFor(state.reminderUseAlarmVolume)
        val rawRes = StackReminderNotifier.rawResIdFor(state.reminderSoundPreset)
        if (rawRes != null) {
            runCatching {
                val mp = MediaPlayer().apply {
                    setAudioAttributes(attrs)
                    context.resources.openRawResourceFd(rawRes).use { afd ->
                        setDataSource(afd.fileDescriptor, afd.startOffset, afd.length)
                    }
                    setOnCompletionListener { stopSoundPreview() }
                    setOnErrorListener { _, _, _ ->
                        stopSoundPreview()
                        true
                    }
                    prepare()
                    start()
                }
                mediaPlayer = mp
                playingPreview = true
            }.onFailure { stopSoundPreview() }
        } else {
            val uri = StackReminderNotifier.soundUriFor(context, state.reminderSoundPreset) ?: return
            runCatching {
                val rt = RingtoneManager.getRingtone(context, uri)?.apply {
                    audioAttributes = attrs
                    play()
                } ?: return
                activeRingtone = rt
                playingPreview = true
                ringtoneStopJob = previewScope.launch {
                    delay(5_000L)
                    stopSoundPreview()
                }
            }.onFailure { stopSoundPreview() }
        }
    }

    DisposableEffect(Unit) {
        onDispose { stopSoundPreview() }
    }

    LaunchedEffect(state.reminderSoundPreset, state.reminderUseAlarmVolume) {
        stopSoundPreview()
    }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 92.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Reminders, Next Reminder & Test Push Card (Permission banner in StackTodayTab, Bedtime in Caffeine Guard, Guide in header bar)
        item {
            ObsidianCard(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.weight(1f).padding(end = 8.dp)
                        ) {
                            Icon(Icons.Default.NotificationsActive, contentDescription = null, tint = ElectricBlue)
                            Column {
                                Text(
                                    text = stringResource(R.string.stack_reminders_title),
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = stringResource(R.string.stack_reminders_desc),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Switch(checked = state.remindersEnabled, onCheckedChange = onToggleReminders)
                    }

                    val nextText = formatNextReminder(state.nextReminder, isUk)
                    Text(
                        text = nextText,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (state.nextReminder != null) ElectricBlue else MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    if (state.remindersEnabled) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                                Text(
                                    text = stringResource(R.string.stack_nag_title),
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = stringResource(R.string.stack_nag_desc),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Switch(
                                checked = state.nagRemindersEnabled,
                                onCheckedChange = onToggleNagReminders
                            )
                        }

                        AnimatedVisibility(visible = state.nagRemindersEnabled) {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text(
                                        text = stringResource(R.string.stack_nag_interval_label),
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        StackReminderPolicy.ALLOWED_NAG_INTERVALS.forEach { min ->
                                            FilterChip(
                                                selected = state.nagIntervalMinutes == min,
                                                onClick = { onSelectNagInterval(min) },
                                                label = { Text(stringResource(R.string.stack_min_short, min)) }
                                            )
                                        }
                                    }
                                }

                                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text(
                                        text = stringResource(R.string.stack_nag_max_label),
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        StackReminderPolicy.ALLOWED_NAG_MAX_MINUTES.forEach { maxMin ->
                                            val label = if (maxMin >= 60 && maxMin % 60 == 0) {
                                                stringResource(R.string.stack_hour_short, maxMin / 60)
                                            } else {
                                                stringResource(R.string.stack_min_short, maxMin)
                                            }
                                            FilterChip(
                                                selected = state.nagMaxMinutes == maxMin,
                                                onClick = { onSelectNagMaxMinutes(maxMin) },
                                                label = { Text(label) }
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                text = stringResource(R.string.stack_snooze_duration_label),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                StackReminderPolicy.ALLOWED_SNOOZE_MINUTES.forEach { snoozeMin ->
                                    FilterChip(
                                        selected = state.snoozeMinutes == snoozeMin,
                                        onClick = { onSelectSnoozeMinutes(snoozeMin) },
                                        label = { Text(stringResource(R.string.stack_min_short, snoozeMin)) }
                                    )
                                }
                            }
                        }

                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))

                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = stringResource(R.string.stack_sound_title),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                AssistChip(
                                    onClick = { toggleSoundPreview() },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = if (playingPreview) Icons.Default.Stop else Icons.Default.PlayArrow,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    },
                                    label = {
                                        Text(
                                            text = stringResource(
                                                if (playingPreview) R.string.stack_sound_preview_stop
                                                else R.string.stack_sound_preview_play
                                            ),
                                            maxLines = 1
                                        )
                                    }
                                )
                            }

                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                StackReminderSoundPreset.entries.forEach { preset ->
                                    FilterChip(
                                        selected = state.reminderSoundPreset == preset,
                                        onClick = { onSelectSoundPreset(preset) },
                                        label = { Text(stringResource(preset.labelRes()), maxLines = 1) }
                                    )
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                                    Text(
                                        text = stringResource(R.string.stack_sound_alarm_volume_title),
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Text(
                                        text = stringResource(R.string.stack_sound_alarm_volume_desc),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Switch(
                                    checked = state.reminderUseAlarmVolume,
                                    onCheckedChange = onToggleUseAlarmVolume
                                )
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                                    Text(
                                        text = stringResource(R.string.stack_sound_insistent_title),
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Text(
                                        text = stringResource(R.string.stack_sound_insistent_desc),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Switch(
                                    checked = state.reminderInsistentRing,
                                    onCheckedChange = onToggleInsistentRing
                                )
                            }

                            TextButton(
                                onClick = {
                                    val channelId = StackReminderNotifier.ensureChannel(
                                        context = context,
                                        preset = state.reminderSoundPreset,
                                        useAlarmVolume = state.reminderUseAlarmVolume
                                    )
                                    val channelIntent = Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS).apply {
                                        putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                                        putExtra(Settings.EXTRA_CHANNEL_ID, channelId)
                                    }
                                    runCatching { context.startActivity(channelIntent) }
                                        .onFailure {
                                            val appIntent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                                                putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                                            }
                                            runCatching { context.startActivity(appIntent) }
                                        }
                                },
                                contentPadding = PaddingValues(horizontal = 4.dp, vertical = 2.dp)
                            ) {
                                Text(
                                    text = stringResource(R.string.stack_sound_system_channel_btn),
                                    style = MaterialTheme.typography.labelMedium,
                                    maxLines = 1
                                )
                            }
                        }
                    }

                    OutlinedButton(
                        onClick = onTestPush,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.NotificationsActive, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.stack_test_push_btn), maxLines = 1)
                    }
                }
            }
        }

        items(state.shelfItems, key = { it.withSchedules.item.id }) { ui ->
            val item = ui.withSchedules.item
            val activeSchedules = ui.withSchedules.schedules.filter { it.enabled && it.deletedAt == null }
            val name = if (isUk) item.nameUk else item.nameEn
            val tip = if (isUk) ui.recommendation.tipUk else ui.recommendation.tipEn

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
                                text = "$name • ${formatDose(item.defaultDose)} ${unitLabel(item.unit, isUk)}",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )
                            val cafLabel = if (isUk) "мг кофеїну" else "mg caffeine"
                            Text(
                                text = stringResource(categoryLabelRes(item.category)) +
                                    ((item.caffeineMgPerServing ?: 0).takeIf { it > 0 }?.let { " • $it $cafLabel" } ?: "") +
                                    (if (ui.dueTodayCount > 0) " • ${ui.takenTodayCount}/${ui.dueTodayCount}" else ""),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        IconButton(onClick = { onEditItem(ui) }) {
                            Icon(Icons.Default.Edit, contentDescription = stringResource(R.string.stack_edit_title))
                        }
                    }

                    // All schedules rendered as compact chips (supports 2+ doses/day!)
                    if (activeSchedules.isEmpty()) {
                        OutlinedButton(
                            onClick = { onEditItem(ui) },
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp),
                            border = BorderStroke(1.dp, GoldPr),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Text(stringResource(R.string.stack_add_schedule_btn), color = GoldPr)
                        }
                    } else {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            activeSchedules.forEach { sched ->
                                val trigStr = stringResource(triggerLabelRes(sched.triggerType))
                                val timeStr = sched.timeOfDay?.format(DateTimeFormatter.ofPattern("HH:mm"))
                                val label = if (timeStr != null) "$timeStr • $trigStr" else trigStr
                                Surface(shape = RoundedCornerShape(10.dp), color = CardElevated) {
                                    Text(
                                        text = label,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = ElectricBlue,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                    )
                                }
                            }
                        }
                    }

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        item.servingsRemaining?.let { rem ->
                            ScaleBadgePill(
                                text = stringResource(
                                    R.string.stack_servings_left,
                                    formatDose(rem),
                                    ui.daysRemaining ?: 0
                                ),
                                color = if (ui.isLowStock) GoldPr else EmeraldRest
                            )
                        }
                        when (val cyc = ui.cyclePhase) {
                            is CyclePhase.On -> ScaleBadgePill(
                                text = stringResource(R.string.stack_cycle_on, cyc.dayIndex, cyc.totalDays),
                                color = ElectricBlue
                            )
                            is CyclePhase.Off -> ScaleBadgePill(
                                text = stringResource(R.string.stack_cycle_off, cyc.dayIndex, cyc.totalDays),
                                color = GoldPr
                            )
                            is CyclePhase.Completed -> ScaleBadgePill(
                                text = stringResource(R.string.stack_course_completed),
                                color = EmeraldRest
                            )
                            CyclePhase.None -> Unit
                        }
                    }

                    Text(
                        text = tip,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    val synText = if (isUk) ui.recommendation.synergiesUk else ui.recommendation.synergiesEn
                    val avoidText = if (isUk) ui.recommendation.avoidUk else ui.recommendation.avoidEn
                    if (synText.isNotBlank() && synText != "—") {
                        Text(
                            text = "${stringResource(R.string.stack_synergy_label)}: $synText",
                            style = MaterialTheme.typography.labelSmall,
                            color = EmeraldRest
                        )
                    }
                    if (avoidText.isNotBlank()) {
                        Text(
                            text = "${stringResource(R.string.stack_avoid_label)}: $avoidText",
                            style = MaterialTheme.typography.labelSmall,
                            color = GoldPr
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End
                    ) {
                        OutlinedButton(
                            onClick = { onRestockItem(ui) },
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                            shape = RoundedCornerShape(16.dp)
                        ) {
                            Text("+ ${stringResource(R.string.stack_restock_btn)}")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StackHistoryTab(
    state: StackUiState,
    isUk: Boolean,
    onEditLogTime: (StackLogEntryUi) -> Unit,
    onDeleteLog: (Long) -> Unit
) {
    val zone = ZoneId.systemDefault()
    val today = LocalDate.now(zone)
    val yesterday = today.minusDays(1)
    val grouped = remember(state.recentLogs) {
        state.recentLogs.groupBy { it.log.takenAt.atZone(zone).toLocalDate() }
            .entries
            .sortedByDescending { it.key }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 92.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        if (grouped.isEmpty()) {
            item {
                ObsidianCard(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = stringResource(R.string.stack_history_empty),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(16.dp)
                    )
                }
            }
        } else {
            grouped.forEach { (date, entries) ->
                item(key = "hdr_$date") {
                    val headerText = when (date) {
                        today -> stringResource(R.string.stack_history_today)
                        yesterday -> stringResource(R.string.stack_history_yesterday)
                        else -> formatDateShort(date)
                    }
                    Text(
                        text = headerText,
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 4.dp)
                    )
                }
                items(entries, key = { it.log.id }) { entry ->
                    val mgUnit = stringResource(R.string.unit_mg)
                    val itemName = entry.item?.let { if (isUk) it.nameUk else it.nameEn }
                        ?: "${entry.log.caffeineMg ?: 0} $mgUnit"
                    val unitStr = entry.item?.let { unitLabel(it.unit, isUk) } ?: ""
                    val timeStr = entry.log.takenAt.atZone(zone).toLocalTime()
                        .format(DateTimeFormatter.ofPattern("HH:mm"))
                    val cafStr = entry.log.caffeineMg?.takeIf { it > 0 }?.let { " • $it $mgUnit" } ?: ""

                    ObsidianCard(
                        onClick = { onEditLogTime(entry) },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(start = 14.dp, end = 4.dp, top = 10.dp, bottom = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(
                                        text = "$timeStr • $itemName",
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f, fill = false)
                                    )
                                    if (entry.log.linkedWorkoutId != null) {
                                        Surface(shape = RoundedCornerShape(8.dp), color = ElectricBlue.copy(alpha = 0.16f)) {
                                            Text(
                                                text = stringResource(R.string.stack_history_workout_badge),
                                                style = MaterialTheme.typography.labelSmall,
                                                color = ElectricBlue,
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                            )
                                        }
                                    }
                                }
                                Text(
                                    text = "${formatDose(entry.log.dose)} $unitStr$cafStr".trim(),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            IconButton(onClick = { onEditLogTime(entry) }) {
                                Icon(
                                    Icons.Default.AccessTime,
                                    contentDescription = stringResource(R.string.stack_edit_time_cd),
                                    tint = ElectricBlue,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            IconButton(onClick = { onDeleteLog(entry.log.id) }) {
                                Icon(
                                    Icons.Default.Delete,
                                    contentDescription = stringResource(R.string.action_delete),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CompatibilityReferenceSheet(
    isUk: Boolean,
    stackInteractions: List<StackInteraction>,
    onDismiss: () -> Unit,
    onAddPreset: (SupplementReferenceEntry) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val catalog = remember { SupplementInteractionEngine.referenceCatalog() }
    var query by remember { mutableStateOf("") }
    var selectedCat by remember { mutableStateOf<SupplementCategory?>(null) }

    val filtered = remember(query, selectedCat, isUk) {
        val q = query.trim().lowercase()
        catalog.filter { entry ->
            (selectedCat == null || entry.category == selectedCat) &&
                (q.isEmpty() ||
                    entry.nameUk.lowercase().contains(q) ||
                    entry.nameEn.lowercase().contains(q) ||
                    entry.recommendation.synergiesUk.lowercase().contains(q) ||
                    entry.recommendation.avoidUk.lowercase().contains(q) ||
                    entry.recommendation.synergiesEn.lowercase().contains(q) ||
                    entry.recommendation.avoidEn.lowercase().contains(q))
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = stringResource(R.string.stack_compat_guide_title),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )

            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text(stringResource(R.string.stack_compat_guide_search)) },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                FilterChip(
                    selected = selectedCat == null,
                    onClick = { selectedCat = null },
                    label = { Text(stringResource(R.string.watch_filter_all), maxLines = 1) }
                )
                listOf(
                    SupplementCategory.CREATINE,
                    SupplementCategory.PROTEIN,
                    SupplementCategory.PRE_WORKOUT,
                    SupplementCategory.VITAMIN,
                    SupplementCategory.MINERAL,
                    SupplementCategory.OMEGA_3,
                    SupplementCategory.OTHER
                ).forEach { cat ->
                    FilterChip(
                        selected = selectedCat == cat,
                        onClick = { selectedCat = if (selectedCat == cat) null else cat },
                        label = { Text(stringResource(categoryLabelRes(cat)), maxLines = 1) }
                    )
                }
            }

            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(460.dp),
                contentPadding = PaddingValues(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (stackInteractions.isNotEmpty() && query.isBlank() && selectedCat == null) {
                    item {
                        ObsidianCard(modifier = Modifier.fillMaxWidth()) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = stringResource(R.string.stack_compat_your_stack),
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = ElectricBlue
                                )
                                stackInteractions.forEach { inter ->
                                    val col = when (inter.kind) {
                                        InteractionKind.SYNERGY -> EmeraldRest
                                        InteractionKind.CAUTION -> GoldPr
                                        InteractionKind.CONFLICT -> CoralEnergy
                                    }
                                    Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                                        Text(
                                            text = if (isUk) inter.titleUk else inter.titleEn,
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            color = col
                                        )
                                        Text(
                                            text = if (isUk) inter.detailUk else inter.detailEn,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                items(filtered, key = { it.tag.name }) { entry ->
                    val name = if (isUk) entry.nameUk else entry.nameEn
                    val rec = entry.recommendation
                    ObsidianCard(containerColor = CardElevated, modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                                    Text(
                                        text = "$name • ${formatDose(entry.defaultDose)} ${unitLabel(entry.unit, isUk)}",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        text = if (isUk) rec.timingUk else rec.timingEn,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = ElectricBlue
                                    )
                                }
                                OutlinedButton(
                                    onClick = { onAddPreset(entry) },
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp),
                                    shape = RoundedCornerShape(14.dp)
                                ) {
                                    Text(stringResource(R.string.stack_add_to_stack_short), maxLines = 1)
                                }
                            }
                            Text(
                                text = if (isUk) rec.tipUk else rec.tipEn,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = "${stringResource(R.string.stack_synergy_label)}: ${if (isUk) rec.synergiesUk else rec.synergiesEn}",
                                style = MaterialTheme.typography.labelSmall,
                                color = EmeraldRest
                            )
                            Text(
                                text = "${stringResource(R.string.stack_avoid_label)}: ${if (isUk) rec.avoidUk else rec.avoidEn}",
                                style = MaterialTheme.typography.labelSmall,
                                color = CoralEnergy
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun AddEditSupplementSheet(
    initial: SupplementWithSchedules?,
    prefill: SupplementReferenceEntry?,
    existingStack: List<SupplementWithSchedules>,
    bedtimeMinutesOfDay: Int,
    isUk: Boolean,
    onDismiss: () -> Unit,
    onSave: (SupplementItemEntity, List<SupplementScheduleEntity>) -> Unit,
    onDelete: (() -> Unit)?
) {
    val initItem = initial?.item
    val initScheds = initial?.schedules?.filter { it.deletedAt == null }.orEmpty()
    val allPresets = remember { SupplementInteractionEngine.referenceCatalog() }
    val initialNameText = remember(initItem?.id, prefill?.nameEn, isUk) {
        initItem?.let { if (isUk) it.nameUk else it.nameEn }
            ?: prefill?.let { if (isUk) it.nameUk else it.nameEn }
            ?: ""
    }
    val initialCategory = initItem?.category ?: prefill?.category ?: SupplementCategory.OTHER
    val initialDoseText = remember(initItem?.id, prefill?.nameEn) {
        initItem?.defaultDose?.let { formatDose(it) }
            ?: prefill?.defaultDose?.let { formatDose(it) }
            ?: "1"
    }
    val initialUnit = initItem?.unit ?: prefill?.unit ?: SupplementUnit.CAPSULE
    val initialCaffeineText = (initItem?.caffeineMgPerServing ?: prefill?.caffeineMg ?: 0).toString()
    val initialServingsText = initItem?.servingsRemaining?.let { formatDose(it) } ?: "60"
    val initialLowThreshText = initItem?.lowStockThreshold?.let { formatDose(it) } ?: "10"

    var nameText by rememberSaveable(initItem?.id, prefill?.nameEn) { mutableStateOf(initialNameText) }
    var category by rememberSaveable(initItem?.id, prefill?.nameEn) { mutableStateOf(initialCategory) }
    var doseText by rememberSaveable(initItem?.id, prefill?.nameEn) { mutableStateOf(initialDoseText) }
    var unit by rememberSaveable(initItem?.id, prefill?.nameEn) { mutableStateOf(initialUnit) }
    var caffeineText by rememberSaveable(initItem?.id, prefill?.nameEn) { mutableStateOf(initialCaffeineText) }
    var servingsText by rememberSaveable(initItem?.id, prefill?.nameEn) { mutableStateOf(initialServingsText) }
    var lowThreshText by rememberSaveable(initItem?.id, prefill?.nameEn) { mutableStateOf(initialLowThreshText) }
    val initialNotesText = initItem?.notes.orEmpty()
    var notesText by rememberSaveable(initItem?.id, prefill?.nameEn) { mutableStateOf(initialNotesText) }

    var scheduleDrafts by remember {
        mutableStateOf(
            if (initScheds.isNotEmpty()) {
                initScheds.map { s ->
                    ScheduleDraft(
                        existingId = s.id,
                        remoteId = s.remoteId,
                        trigger = s.triggerType,
                        timeOfDay = s.timeOfDay,
                        daysOfWeekMask = s.daysOfWeekMask,
                        onlyOnWorkoutDays = s.onlyOnWorkoutDays
                    )
                }
            } else if (initItem != null) {
                emptyList()
            } else {
                val trig = prefill?.defaultTrigger ?: SupplementTrigger.WITH_MEAL
                val defaultT = prefill?.defaultTime?.takeIf { it.isNotBlank() }?.let { raw ->
                    runCatching { LocalTime.parse(raw, DateTimeFormatter.ofPattern("H:mm")) }.getOrNull()
                } ?: defaultTimeForTrigger(trig)
                listOf(ScheduleDraft(trigger = trig, timeOfDay = defaultT))
            }
        )
    }

    var cycleExpanded by remember {
        mutableStateOf((initItem?.cycleDaysOn ?: 0) > 0 && (initItem?.cycleDaysOff ?: 0) > 0)
    }
    var cycleOnText by remember { mutableStateOf(initItem?.cycleDaysOn?.toString() ?: "") }
    var cycleOffText by remember { mutableStateOf(initItem?.cycleDaysOff?.toString() ?: "") }
    var timePickerDraftKey by remember { mutableStateOf<String?>(null) }
    var showDeleteConfirm by rememberSaveable { mutableStateOf(false) }

    val previewItem = SupplementItemEntity(
        id = initItem?.id ?: 0L,
        nameEn = nameText.ifBlank { "Custom" },
        nameUk = nameText.ifBlank { "Добавка" },
        category = category,
        defaultDose = doseText.replace(',', '.').toDoubleOrNull() ?: 1.0,
        unit = unit,
        caffeineMgPerServing = caffeineText.toIntOrNull() ?: 0
    )
    val previewSchedules = scheduleDrafts.mapIndexed { idx, d ->
        SupplementScheduleEntity(
            id = if (d.existingId > 0L) d.existingId else -(idx + 1L),
            supplementId = previewItem.id,
            triggerType = d.trigger,
            timeOfDay = if (needsTimeOfDay(d.trigger)) d.timeOfDay else null,
            daysOfWeekMask = d.daysOfWeekMask,
            enabled = true
        )
    }
    val previewRec = SupplementInteractionEngine.recommendationFor(previewItem)
    val liveStackChecks = remember(
        nameText, category, doseText, unit, caffeineText, scheduleDrafts, existingStack, bedtimeMinutesOfDay
    ) {
        if (nameText.isBlank()) emptyList()
        else SupplementInteractionEngine.previewForCandidate(
            candidate = previewItem,
            schedules = previewSchedules,
            existingStack = existingStack,
            bedtimeMinutesOfDay = bedtimeMinutesOfDay
        )
    }

    val isDirty = nameText != initialNameText ||
        category != initialCategory ||
        doseText != initialDoseText ||
        unit != initialUnit ||
        caffeineText != initialCaffeineText ||
        servingsText != initialServingsText ||
        lowThreshText != initialLowThreshText ||
        (initItem == null && nameText.isNotBlank())

    GuardedModalBottomSheet(
        isDirty = isDirty,
        onDismiss = onDismiss
    ) { _ ->
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = if (initItem == null) stringResource(R.string.stack_add_title) else stringResource(R.string.stack_edit_title),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )

            if (initItem == null) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    allPresets.forEach { p ->
                        AssistChip(
                            onClick = {
                                nameText = if (isUk) p.nameUk else p.nameEn
                                category = p.category
                                doseText = formatDose(p.defaultDose)
                                unit = p.unit
                                caffeineText = p.caffeineMg.toString()
                                servingsText = "60"
                                lowThreshText = "10"
                                val parsedT = p.defaultTime.takeIf { it.isNotBlank() }?.let { raw ->
                                    runCatching { LocalTime.parse(raw, DateTimeFormatter.ofPattern("H:mm")) }.getOrNull()
                                } ?: defaultTimeForTrigger(p.defaultTrigger)
                                scheduleDrafts = listOf(ScheduleDraft(trigger = p.defaultTrigger, timeOfDay = parsedT))
                            },
                            label = { Text(if (isUk) p.nameUk else p.nameEn, maxLines = 1) }
                        )
                    }
                }
            }

            OutlinedTextField(
                value = nameText,
                onValueChange = { nameText = it },
                label = { Text(stringResource(R.string.stack_field_name)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            Text(stringResource(R.string.stack_field_category), style = MaterialTheme.typography.labelMedium)
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                SupplementCategory.entries.forEach { c ->
                    FilterChip(
                        selected = category == c,
                        onClick = { category = c },
                        label = { Text(stringResource(categoryLabelRes(c)), maxLines = 1) }
                    )
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = doseText,
                    onValueChange = { doseText = it },
                    label = { Text(stringResource(R.string.stack_field_dose)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = caffeineText,
                    onValueChange = { caffeineText = it.filter(Char::isDigit) },
                    label = { Text(stringResource(R.string.stack_field_caffeine)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
            }

            Text(stringResource(R.string.stack_field_unit), style = MaterialTheme.typography.labelMedium)
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                SupplementUnit.entries.forEach { u ->
                    FilterChip(
                        selected = unit == u,
                        onClick = { unit = u },
                        label = { Text(unitLabel(u, isUk), maxLines = 1) }
                    )
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = servingsText,
                    onValueChange = { servingsText = it },
                    label = { Text(stringResource(R.string.stack_field_servings)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = lowThreshText,
                    onValueChange = { lowThreshText = it },
                    label = { Text(stringResource(R.string.stack_field_low_thresh)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
            }

            // Multi-Schedule Builder (supports 2+ doses/day e.g. Omega morning + evening, Creatine morning + post-workout!)
            Text(
                text = stringResource(R.string.stack_schedules_section),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold
            )

            scheduleDrafts.forEachIndexed { idx, draft ->
                ObsidianCard(containerColor = CardElevated, modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = stringResource(R.string.stack_dose_n, idx + 1),
                                style = MaterialTheme.typography.labelLarge,
                                color = ElectricBlue,
                                fontWeight = FontWeight.Bold
                            )
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                if (needsTimeOfDay(draft.trigger)) {
                                    val tLabel = (draft.timeOfDay ?: defaultTimeForTrigger(draft.trigger) ?: LocalTime.of(9, 0))
                                        .format(DateTimeFormatter.ofPattern("HH:mm"))
                                    Surface(
                                        shape = RoundedCornerShape(10.dp),
                                        color = ElectricBlue.copy(alpha = 0.16f),
                                        onClick = { timePickerDraftKey = draft.key }
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            Icon(Icons.Default.AccessTime, contentDescription = null, tint = ElectricBlue, modifier = Modifier.size(16.dp))
                                            Text(tLabel, style = MaterialTheme.typography.labelLarge, color = ElectricBlue, fontWeight = FontWeight.Bold)
                                        }
                                    }
                                }
                                IconButton(
                                    onClick = {
                                        scheduleDrafts = scheduleDrafts.filterNot { it.key == draft.key }
                                    },
                                    modifier = Modifier.size(28.dp)
                                ) {
                                    Icon(Icons.Default.Close, contentDescription = stringResource(R.string.action_delete), tint = CoralEnergy, modifier = Modifier.size(18.dp))
                                }
                            }
                        }

                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            SupplementTrigger.entries.forEach { t ->
                                FilterChip(
                                    selected = draft.trigger == t,
                                    onClick = {
                                        val nextTime = if (needsTimeOfDay(t)) {
                                            draft.timeOfDay ?: defaultTimeForTrigger(t)
                                        } else null
                                        scheduleDrafts = scheduleDrafts.map {
                                            if (it.key == draft.key) it.copy(trigger = t, timeOfDay = nextTime) else it
                                        }
                                    },
                                    label = { Text(stringResource(triggerLabelRes(t)), maxLines = 1) }
                                )
                            }
                        }

                        // Workout-day-only toggle
                        FilterChip(
                            selected = draft.onlyOnWorkoutDays || draft.trigger == SupplementTrigger.BEFORE_WORKOUT || draft.trigger == SupplementTrigger.AFTER_WORKOUT,
                            onClick = {
                                val nextVal = !draft.onlyOnWorkoutDays
                                scheduleDrafts = scheduleDrafts.map {
                                    if (it.key == draft.key) it.copy(onlyOnWorkoutDays = nextVal) else it
                                }
                            },
                            label = { Text(stringResource(R.string.stack_only_workout_days_chip), maxLines = 1) }
                        )

                        // Compact 7-day selector
                        val dayLetters = if (isUk) listOf("П", "В", "С", "Ч", "П", "С", "Н") else listOf("M", "T", "W", "T", "F", "S", "S")
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            dayLetters.forEachIndexed { dayIdx, letter ->
                                val bit = 1 shl dayIdx
                                val selected = (draft.daysOfWeekMask and bit) != 0
                                Box(
                                    modifier = Modifier
                                        .size(30.dp)
                                        .clip(CircleShape)
                                        .background(if (selected) ElectricBlue else MaterialTheme.colorScheme.surface)
                                        .clickable {
                                            val toggled = draft.daysOfWeekMask xor bit
                                            val nextMask = if (toggled == 0) bit else toggled
                                            scheduleDrafts = scheduleDrafts.map {
                                                if (it.key == draft.key) it.copy(daysOfWeekMask = nextMask) else it
                                            }
                                        },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = letter,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if (scheduleDrafts.size < 5) {
                OutlinedButton(
                    onClick = {
                        scheduleDrafts = scheduleDrafts + suggestNextScheduleDraft(category, scheduleDrafts)
                    },
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.stack_add_another_dose))
                }
            }

            OutlinedTextField(
                value = notesText,
                onValueChange = { notesText = it },
                label = { Text(stringResource(R.string.stack_field_notes)) },
                maxLines = 3,
                modifier = Modifier.fillMaxWidth()
            )

            // Collapsible Cycle ON / OFF section
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { cycleExpanded = !cycleExpanded }
                    .padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = stringResource(R.string.stack_cycle_optional_title),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Icon(
                    imageVector = if (cycleExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            AnimatedVisibility(visible = cycleExpanded) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = cycleOnText,
                        onValueChange = { cycleOnText = it.filter(Char::isDigit) },
                        label = { Text(stringResource(R.string.stack_field_cycle_on)) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = cycleOffText,
                        onValueChange = { cycleOffText = it.filter(Char::isDigit) },
                        label = { Text(stringResource(R.string.stack_field_cycle_off)) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            ObsidianCard(containerColor = CardElevated, modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Text(
                        text = stringResource(R.string.stack_intake_guide_label),
                        style = MaterialTheme.typography.labelMedium,
                        color = ElectricBlue,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = if (isUk) "${previewRec.timingUk}. ${previewRec.tipUk}" else "${previewRec.timingEn}. ${previewRec.tipEn}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    val synText = if (isUk) previewRec.synergiesUk else previewRec.synergiesEn
                    val avoidText = if (isUk) previewRec.avoidUk else previewRec.avoidEn
                    if (synText.isNotBlank() && synText != "—") {
                        Text(
                            text = "${stringResource(R.string.stack_synergy_label)}: $synText",
                            style = MaterialTheme.typography.labelSmall,
                            color = EmeraldRest
                        )
                    }
                    if (avoidText.isNotBlank()) {
                        Text(
                            text = "${stringResource(R.string.stack_avoid_label)}: $avoidText",
                            style = MaterialTheme.typography.labelSmall,
                            color = CoralEnergy
                        )
                    }
                    if (liveStackChecks.isNotEmpty()) {
                        HorizontalDivider(modifier = Modifier.padding(vertical = 2.dp))
                        Text(
                            text = stringResource(R.string.stack_live_compat_header),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold
                        )
                        liveStackChecks.forEach { inter ->
                            val col = when (inter.kind) {
                                InteractionKind.SYNERGY -> EmeraldRest
                                InteractionKind.CAUTION -> GoldPr
                                InteractionKind.CONFLICT -> CoralEnergy
                            }
                            Text(
                                text = if (isUk) "• ${inter.titleUk}" else "• ${inter.titleEn}",
                                style = MaterialTheme.typography.labelSmall,
                                color = col
                            )
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (onDelete != null) {
                    OutlinedButton(onClick = { showDeleteConfirm = true }, shape = RoundedCornerShape(18.dp)) {
                        Text(stringResource(R.string.action_delete), color = CoralEnergy)
                    }
                }
                Button(
                    onClick = {
                        val trimmed = nameText.trim()
                        if (trimmed.isEmpty()) return@Button
                        val cycOn = cycleOnText.toIntOrNull()?.takeIf { it > 0 }
                        val cycOff = cycleOffText.toIntOrNull()?.takeIf { it > 0 }
                        val itemEntity = (initItem ?: SupplementItemEntity(
                            nameEn = trimmed,
                            nameUk = trimmed,
                            category = category,
                            defaultDose = 1.0,
                            unit = unit
                        )).copy(
                            nameEn = if (!isUk || initItem == null) trimmed else initItem.nameEn,
                            nameUk = if (isUk || initItem == null) trimmed else initItem.nameUk,
                            category = category,
                            defaultDose = (doseText.replace(',', '.').toDoubleOrNull() ?: 1.0).coerceAtLeast(0.1),
                            unit = unit,
                            caffeineMgPerServing = caffeineText.toIntOrNull()?.coerceAtLeast(0) ?: 0,
                            servingsRemaining = servingsText.replace(',', '.').toDoubleOrNull()?.coerceAtLeast(0.0),
                            lowStockThreshold = lowThreshText.replace(',', '.').toDoubleOrNull()?.coerceAtLeast(0.0),
                            cycleDaysOn = cycOn,
                            cycleDaysOff = cycOff,
                            cycleStartDate = if (cycOn != null && cycOff != null) {
                                initItem?.cycleStartDate ?: LocalDate.now()
                            } else null,
                            notes = notesText.trim().ifBlank { null }
                        )
                        val schedEntities = scheduleDrafts.map { d ->
                            val base = SupplementScheduleEntity(
                                id = d.existingId,
                                supplementId = itemEntity.id,
                                triggerType = d.trigger,
                                timeOfDay = if (needsTimeOfDay(d.trigger)) {
                                    d.timeOfDay ?: defaultTimeForTrigger(d.trigger)
                                } else null,
                                daysOfWeekMask = d.daysOfWeekMask,
                                enabled = true,
                                onlyOnWorkoutDays = d.onlyOnWorkoutDays
                            )
                            if (d.remoteId != null) base.copy(remoteId = d.remoteId) else base
                        }
                        onSave(itemEntity, schedEntities)
                    },
                    enabled = nameText.isNotBlank(),
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Text(stringResource(R.string.action_save))
                }
            }
            Spacer(Modifier.height(18.dp))
        }
    }

    if (showDeleteConfirm && onDelete != null) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = { Text(stringResource(R.string.confirm_delete_supplement_title)) },
            text = { Text(stringResource(R.string.confirm_delete_supplement_body)) },
            confirmButton = {
                TextButton(onClick = {
                    showDeleteConfirm = false
                    onDelete()
                }) {
                    Text(stringResource(R.string.action_delete), color = CoralEnergy)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }

    timePickerDraftKey?.let { key ->
        val draft = scheduleDrafts.firstOrNull { it.key == key }
        if (draft != null) {
            val initT = draft.timeOfDay ?: defaultTimeForTrigger(draft.trigger) ?: LocalTime.of(9, 0)
            val tpState = rememberTimePickerState(
                initialHour = initT.hour,
                initialMinute = initT.minute,
                is24Hour = true
            )
            AlertDialog(
                onDismissRequest = { timePickerDraftKey = null },
                title = { Text(stringResource(R.string.stack_field_time)) },
                text = { TimePicker(state = tpState) },
                confirmButton = {
                    Button(
                        onClick = {
                            val chosen = LocalTime.of(tpState.hour, tpState.minute)
                            scheduleDrafts = scheduleDrafts.map {
                                if (it.key == key) it.copy(timeOfDay = chosen) else it
                            }
                            timePickerDraftKey = null
                        }
                    ) {
                        Text(stringResource(R.string.action_save))
                    }
                },
                dismissButton = {
                    TextButton(onClick = { timePickerDraftKey = null }) {
                        Text(stringResource(R.string.action_cancel))
                    }
                }
            )
        }
    }
}

private fun checkNotifPerm(context: Context): Boolean =
    Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
        PackageManager.PERMISSION_GRANTED

private fun checkExactAlarmPerm(context: Context): Boolean {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return true
    val am = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return false
    return am.canScheduleExactAlarms()
}

private fun needsTimeOfDay(trigger: SupplementTrigger): Boolean =
    trigger == SupplementTrigger.FIXED_TIME ||
        trigger == SupplementTrigger.WITH_MEAL ||
        trigger == SupplementTrigger.BEDTIME

private fun defaultTimeForTrigger(trigger: SupplementTrigger): LocalTime? = when (trigger) {
    SupplementTrigger.WITH_MEAL -> LocalTime.of(9, 0)
    SupplementTrigger.FIXED_TIME -> LocalTime.of(14, 0)
    SupplementTrigger.BEDTIME -> LocalTime.of(23, 15)
    SupplementTrigger.BEFORE_WORKOUT, SupplementTrigger.AFTER_WORKOUT -> null
}

private fun suggestNextScheduleDraft(
    category: SupplementCategory,
    existing: List<ScheduleDraft>
): ScheduleDraft {
    if ((category == SupplementCategory.CREATINE || category == SupplementCategory.PROTEIN) &&
        existing.none { it.trigger == SupplementTrigger.AFTER_WORKOUT }
    ) {
        return ScheduleDraft(trigger = SupplementTrigger.AFTER_WORKOUT, timeOfDay = null)
    }
    val hasEvening = existing.any {
        val h = it.timeOfDay?.hour ?: return@any false
        h >= 18
    }
    val hasMorning = existing.any {
        val h = it.timeOfDay?.hour ?: return@any false
        h < 12
    }
    return when {
        !hasEvening -> ScheduleDraft(trigger = SupplementTrigger.WITH_MEAL, timeOfDay = LocalTime.of(20, 0))
        !hasMorning -> ScheduleDraft(trigger = SupplementTrigger.WITH_MEAL, timeOfDay = LocalTime.of(9, 0))
        else -> ScheduleDraft(trigger = SupplementTrigger.FIXED_TIME, timeOfDay = LocalTime.of(14, 0))
    }
}

@Composable
private fun formatNextReminder(info: NextReminderInfo?, isUk: Boolean): String {
    if (info == null) return stringResource(R.string.stack_next_reminder_none)
    val today = LocalDate.now(info.triggerAt.zone)
    val targetDate = info.triggerAt.toLocalDate()
    val timeStr = info.triggerAt.toLocalTime().format(DateTimeFormatter.ofPattern("HH:mm"))
    val itemsStr = (if (isUk) info.itemNamesUk else info.itemNamesEn).take(3).joinToString(", ")
    return when (targetDate) {
        today -> stringResource(R.string.stack_next_reminder_today, timeStr, itemsStr)
        today.plusDays(1) -> stringResource(R.string.stack_next_reminder_tomorrow, timeStr, itemsStr)
        else -> {
            val dayStr = "${formatDateShort(targetDate)} $timeStr"
            stringResource(R.string.stack_next_reminder_day, dayStr, itemsStr)
        }
    }
}

private fun slotIcon(slot: StackTimeSlot): ImageVector = when (slot) {
    StackTimeSlot.MORNING -> Icons.Default.WbSunny
    StackTimeSlot.AFTERNOON -> Icons.Default.Schedule
    StackTimeSlot.WORKOUT -> Icons.Default.FitnessCenter
    StackTimeSlot.EVENING -> Icons.Default.WbTwilight
    StackTimeSlot.BEDTIME -> Icons.Default.Bedtime
    StackTimeSlot.ANYTIME -> Icons.Default.Medication
}

@StringRes
private fun slotShortLabelRes(slot: StackTimeSlot): Int = when (slot) {
    StackTimeSlot.MORNING -> R.string.stack_slot_morning_short
    StackTimeSlot.AFTERNOON -> R.string.stack_slot_afternoon_short
    StackTimeSlot.WORKOUT -> R.string.stack_slot_workout_short
    StackTimeSlot.EVENING -> R.string.stack_slot_evening_short
    StackTimeSlot.BEDTIME -> R.string.stack_slot_bedtime_short
    StackTimeSlot.ANYTIME -> R.string.stack_slot_anytime_short
}

private fun slotShortLabelEn(slot: StackTimeSlot): String = when (slot) {
    StackTimeSlot.MORNING -> "Morning"
    StackTimeSlot.AFTERNOON -> "Afternoon"
    StackTimeSlot.WORKOUT -> "Workout"
    StackTimeSlot.EVENING -> "Evening"
    StackTimeSlot.BEDTIME -> "Bedtime"
    StackTimeSlot.ANYTIME -> "Anytime"
}

private fun slotShortLabelUk(slot: StackTimeSlot): String = when (slot) {
    StackTimeSlot.MORNING -> "Ранок"
    StackTimeSlot.AFTERNOON -> "День"
    StackTimeSlot.WORKOUT -> "Тренування"
    StackTimeSlot.EVENING -> "Вечір"
    StackTimeSlot.BEDTIME -> "Перед сном"
    StackTimeSlot.ANYTIME -> "Будь-коли"
}

private fun formatDose(v: Double): String =
    if (v % 1.0 == 0.0) v.roundToInt().toString() else String.format(Locale.US, "%.1f", v)

private fun unitLabel(unit: SupplementUnit, isUk: Boolean): String = when (unit) {
    SupplementUnit.G -> if (isUk) "г" else "g"
    SupplementUnit.MG -> if (isUk) "мг" else "mg"
    SupplementUnit.MCG -> if (isUk) "мкг" else "mcg"
    SupplementUnit.IU -> if (isUk) "МО" else "IU"
    SupplementUnit.ML -> if (isUk) "мл" else "ml"
    SupplementUnit.CAPSULE -> if (isUk) "капс." else "caps"
    SupplementUnit.SCOOP -> if (isUk) "скуп" else "scoop"
}

@StringRes
private fun categoryLabelRes(cat: SupplementCategory): Int = when (cat) {
    SupplementCategory.PROTEIN -> R.string.supp_cat_protein
    SupplementCategory.CREATINE -> R.string.supp_cat_creatine
    SupplementCategory.PRE_WORKOUT -> R.string.supp_cat_preworkout
    SupplementCategory.OMEGA_3 -> R.string.supp_cat_omega3
    SupplementCategory.VITAMIN -> R.string.supp_cat_vitamin
    SupplementCategory.MINERAL -> R.string.supp_cat_mineral
    SupplementCategory.MEDICATION -> R.string.supp_cat_medication
    SupplementCategory.OTHER -> R.string.supp_cat_other
}

@StringRes
private fun triggerLabelRes(t: SupplementTrigger): Int = when (t) {
    SupplementTrigger.FIXED_TIME -> R.string.supp_trig_fixed
    SupplementTrigger.WITH_MEAL -> R.string.supp_trig_meal
    SupplementTrigger.BEFORE_WORKOUT -> R.string.supp_trig_before_gym
    SupplementTrigger.AFTER_WORKOUT -> R.string.supp_trig_after_gym
    SupplementTrigger.BEDTIME -> R.string.supp_trig_bedtime
}

@Composable
private fun StackInsightsCollapsibleCard(
    recommendations: List<StackRecommendationCard>,
    isUk: Boolean,
    onApplyCreatineSplit: () -> Unit
) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    val highCount = recommendations.count { it.priority == AdvicePriority.HIGH }
    val accent = when {
        highCount > 0 -> CoralEnergy
        recommendations.any { it.priority == AdvicePriority.MEDIUM } -> GoldPr
        else -> ElectricBlue
    }

    ObsidianCard(highlightedBorder = if (highCount > 0) CoralEnergy else null, modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { expanded = !expanded },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(Icons.Default.AutoAwesome, contentDescription = null, tint = accent, modifier = Modifier.size(20.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.stack_insights_card_title),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                    if (!expanded) {
                        val preview = recommendations.first()
                        Text(
                            text = if (isUk) preview.titleUk else preview.titleEn,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = accent.copy(alpha = 0.16f)
                ) {
                    Text(
                        text = "${recommendations.size}",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = accent,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                    )
                }
                Icon(
                    imageVector = if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            AnimatedVisibility(visible = expanded) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    recommendations.forEach { rec ->
                        val catColor = when (rec.category) {
                            StackRecommendationCategory.ADD_CONSIDER -> ElectricBlue
                            StackRecommendationCategory.ADJUST_TIMING_DOSE -> GoldPr
                            StackRecommendationCategory.FIX_ADHERENCE_FOOD_FIRST -> EmeraldRest
                        }
                        val titleColor = when (rec.priority) {
                            AdvicePriority.HIGH -> CoralEnergy
                            AdvicePriority.MEDIUM -> GoldPr
                            AdvicePriority.INFO -> ElectricBlue
                        }
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = CardElevated,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = catColor.copy(alpha = 0.16f)
                                ) {
                                    Text(
                                        text = stringResource(rec.category.labelRes()),
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = catColor,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                    )
                                }
                                Text(
                                    text = if (isUk) rec.titleUk else rec.titleEn,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = titleColor
                                )
                                Text(
                                    text = if (isUk) rec.summaryUk else rec.summaryEn,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = stringResource(
                                        R.string.stack_smart_advice_why,
                                        if (isUk) rec.evidenceUk else rec.evidenceEn
                                    ),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                if (rec.canApplyCreatineSplit) {
                                    OutlinedButton(
                                        onClick = onApplyCreatineSplit,
                                        shape = RoundedCornerShape(12.dp)
                                    ) {
                                        Text(stringResource(R.string.stack_apply_creatine_btn))
                                    }
                                }
                            }
                        }
                    }
                    Text(
                        text = stringResource(R.string.stack_smart_disclaimer),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}
