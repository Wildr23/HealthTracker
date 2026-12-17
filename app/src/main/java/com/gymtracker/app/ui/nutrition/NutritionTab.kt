package com.gymtracker.app.ui.nutrition

import androidx.compose.ui.platform.LocalConfiguration
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Medication
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.Restaurant
import androidx.compose.material.icons.filled.Scale
import androidx.compose.material.icons.filled.Warning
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
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gymtracker.app.R
import com.gymtracker.app.data.ai.FoodParseStage
import com.gymtracker.app.data.db.FoodLogEntity
import com.gymtracker.app.data.db.MealType
import com.gymtracker.app.domain.AdaptiveEnergyStatus
import com.gymtracker.app.domain.DailyEnergyBalanceCalculator
import com.gymtracker.app.domain.MealRecommendationPlan
import com.gymtracker.app.domain.MealSuggestion
import com.gymtracker.app.domain.MealSuggestionTag
import com.gymtracker.app.ui.common.PhotoSourcePickerDialog
import com.gymtracker.app.ui.common.isUkrainianLocale
import com.gymtracker.app.ui.common.labelRes
import com.gymtracker.app.ui.common.rememberPrivateCameraLauncher
import com.gymtracker.app.ui.theme.BlueWatch
import com.gymtracker.app.ui.theme.CoralEnergy
import com.gymtracker.app.ui.theme.ElectricBlue
import com.gymtracker.app.ui.theme.EmeraldRest
import com.gymtracker.app.ui.theme.GoldPr
import com.gymtracker.app.ui.theme.ObsidianCard
import com.gymtracker.app.ui.theme.TealAccent
import kotlinx.coroutines.launch
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun NutritionTab(
    snackbarHostState: SnackbarHostState,
    openQuickAdd: Boolean = false,
    onOpenQuickAddConsumed: () -> Unit = {},
    viewModel: NutritionViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val isUk = isUkrainianLocale()
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()

    var showCatalogSheet by rememberSaveable { mutableStateOf(false) }
    var showManualAddDialog by rememberSaveable { mutableStateOf(false) }
    var showPhotoSourceDialog by rememberSaveable { mutableStateOf(false) }
    var editingLog by remember { mutableStateOf<FoodLogEntity?>(null) }
    var showGoalsDialog by rememberSaveable { mutableStateOf(false) }
    var mealIdeasExpanded by rememberSaveable { mutableStateOf(false) }
    var tdeeExpanded by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(openQuickAdd) {
        if (openQuickAdd) {
            showCatalogSheet = true
            onOpenQuickAddConsumed()
        }
    }

    val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) viewModel.scanFoodPhoto(uri)
    }
    val cameraLauncher = rememberPrivateCameraLauncher(
        onPhotoCaptured = { uri, file -> viewModel.scanFoodPhoto(uri, tempCaptureFile = file) },
        onError = { msg -> scope.launch { snackbarHostState.showSnackbar(msg, duration = SnackbarDuration.Short) } }
    )

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.refreshNow()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val loggedPattern = stringResource(R.string.nutrition_snackbar_logged)
    val deletedMsg = stringResource(R.string.nutrition_snackbar_deleted)
    val undoLabel = stringResource(R.string.action_undo)
    val appliedPattern = stringResource(R.string.nutrition_snackbar_tdee_applied)
    val goalsSavedMsg = stringResource(R.string.nutrition_snackbar_goals_saved)

    LaunchedEffect(Unit) {
        viewModel.events.collect { event ->
            when (event) {
                is NutritionSnackbarEvent.DeletedLog -> {
                    val res = snackbarHostState.showSnackbar(
                        message = deletedMsg,
                        actionLabel = undoLabel,
                        duration = SnackbarDuration.Short
                    )
                    if (res == androidx.compose.material3.SnackbarResult.ActionPerformed) {
                        viewModel.restoreFoodLog(event.logId)
                    }
                }
                else -> {
                    val msg = when (event) {
                        is NutritionSnackbarEvent.LoggedItems -> String.format(Locale.US, loggedPattern, event.count)
                        is NutritionSnackbarEvent.AppliedRecommendedKcal -> String.format(Locale.US, appliedPattern, event.kcal)
                        NutritionSnackbarEvent.GoalsSaved -> goalsSavedMsg
                        is NutritionSnackbarEvent.DeletedLog -> deletedMsg
                    }
                    snackbarHostState.showSnackbar(message = msg, duration = SnackbarDuration.Short)
                }
            }
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 92.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // 1. Compact Date Switcher (< Yesterday | Today >) synced to StackDayClock (04:00 AM cutoff)
        item(key = "nutrition_date_switcher") {
            NutritionDateSwitcher(
                state = state,
                isUk = isUk,
                onPrevDay = { viewModel.goToPreviousDay() },
                onNextDay = { viewModel.goToNextDay() },
                onGoToday = { viewModel.goToToday() }
            )
        }

        // 2. Daily Macro Summary Card (Kcal, P/F/C/Fiber, Meal Distribution, From Stack read-only badge)
        item(key = "nutrition_summary_card") {
            DailyMacroSummaryCard(
                state = state,
                onEditGoals = { showGoalsDialog = true }
            )
        }

        // 2b. Compact Collapsible Smart Meal Recommendations Card — hidden when kcal & protein are already on target
        val isOnTarget = state.summary.totalKcal >= state.targetKcal * 0.95 &&
            state.summary.totalProteinG >= state.targetProteinG * 0.95
        state.mealRecommendationPlan?.takeIf { !isOnTarget }?.let { plan ->
            item(key = "nutrition_meal_recommendations") {
                SmartMealRecommendationsCard(
                    plan = plan,
                    aiIdeas = state.aiMealIdeas,
                    isLoadingAi = state.isLoadingAiMealIdeas,
                    aiError = state.aiMealIdeasError,
                    hasGeminiKey = state.hasGeminiKey,
                    isUk = isUk,
                    expanded = mealIdeasExpanded,
                    onToggleExpand = { mealIdeasExpanded = !mealIdeasExpanded },
                    onMoreIdeasAi = { viewModel.generateAiMealIdeas(isUk) },
                    onLogDirect = { viewModel.logMealSuggestionDirectly(it, isUk) },
                    onOpenPreview = { viewModel.openMealSuggestionInPreview(it, isUk) }
                )
            }
        }

        // 3. Quick Input Card ("What did you eat?")
        item(key = "nutrition_quick_input") {
            QuickFoodInputCard(
                state = state,
                onInputChanged = { viewModel.setQuickInputText(it) },
                onMealSelected = { viewModel.setSelectedMealType(it) },
                onCalculateAi = { viewModel.calculateFromText() },
                onCancelParsing = { viewModel.cancelFoodParsing() },
                onRestoreLastDraft = { viewModel.restoreLastAiDraft() },
                onPickPhoto = { showPhotoSourceDialog = true },
                onOpenCatalog = { showCatalogSheet = true },
                onOpenManual = { showManualAddDialog = true }
            )
        }

        // 4. Logged Meals Grouped by MealType
        item(key = "nutrition_logged_header") {
            Text(
                text = stringResource(R.string.nutrition_logged_meals_title),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(top = 4.dp)
            )
        }

        if (state.logsByMeal.isEmpty()) {
            item(key = "nutrition_logged_empty") {
                ObsidianCard(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = stringResource(R.string.nutrition_logged_meals_empty),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(16.dp)
                    )
                }
            }
        } else {
            state.logsByMeal.forEach { (mealType, logs) ->
                item(key = "nutrition_meal_${mealType.name}") {
                    MealGroupCard(
                        mealType = mealType,
                        logs = logs,
                        onEdit = { editingLog = it },
                        onDelete = { viewModel.deleteFoodLog(it.id) }
                    )
                }
            }
        }

        // 5. Collapsible Goals & Scale Harmonization (TDEE) Card
        item(key = "nutrition_tdee_card") {
            AdaptiveTdeeCard(
                state = state,
                expanded = tdeeExpanded,
                onToggleExpand = { tdeeExpanded = !tdeeExpanded },
                onEditGoals = { showGoalsDialog = true },
                onApplyRecommended = { viewModel.applyRecommendedKcal() }
            )
        }
    }

    if (state.showPreviewSheet && state.previewDrafts.isNotEmpty()) {
        NutritionPreviewSheet(
            drafts = state.previewDrafts,
            usedOfflineFallback = state.previewUsedOfflineFallback,
            modelUsed = state.previewModelUsed,
            onUpdateDraft = { key, updated -> viewModel.updatePreviewDraft(key, updated) },
            onRemoveDraft = { key -> viewModel.removePreviewDraft(key) },
            onAddRow = { viewModel.addEmptyPreviewDraft() },
            onConfirmSave = { upsert -> viewModel.confirmAndSavePreview(upsert) },
            onDismiss = { viewModel.dismissPreview() }
        )
    }

    if (showCatalogSheet) {
        MyFoodsCatalogSheet(
            savedFoods = state.savedFoods,
            selectedMealType = state.selectedMealType,
            onSelectMealType = { viewModel.setSelectedMealType(it) },
            onLogSavedFood = { id, grams, meal -> viewModel.logFromSavedFood(id, grams, meal) },
            onUpdateSavedFood = { updated -> viewModel.updateSavedFood(updated) },
            onDeleteSavedFood = { id -> viewModel.deleteSavedFood(id) },
            onOpenManualAdd = { showManualAddDialog = true },
            onDismiss = { showCatalogSheet = false }
        )
    }

    if (showManualAddDialog || editingLog != null) {
        FoodLogEditorDialog(
            initial = editingLog,
            defaultMealType = state.selectedMealType,
            defaultDate = state.selectedDate,
            onDismiss = {
                showManualAddDialog = false
                editingLog = null
            },
            onSaveNew = { name, grams, kcal, p, f, c, fib, caf, meal, upsert, date, loggedAt ->
                viewModel.addManualFood(
                    name = name,
                    grams = grams,
                    kcal = kcal,
                    proteinG = p,
                    fatG = f,
                    carbsG = c,
                    fiberG = fib,
                    mealType = meal,
                    upsertToCatalog = upsert,
                    caffeineMg = caf,
                    loggedAtOverride = loggedAt,
                    logicalDateOverride = date
                )
                showManualAddDialog = false
            },
            onSaveEdit = { updated ->
                viewModel.updateFoodLog(updated)
                editingLog = null
            }
        )
    }

    if (showGoalsDialog) {
        NutritionGoalsDialog(
            initialMode = state.nutritionGoalMode,
            initialKcal = state.targetKcal,
            initialProteinG = state.targetProteinG,
            initialFatG = state.targetFatG,
            initialCarbsG = state.targetCarbsG,
            initialFiberG = state.targetFiberG,
            initialTargetWeightKg = state.targetWeightKg,
            initialWeeklyDeltaKg = state.targetWeeklyWeightDeltaKg,
            onDismiss = { showGoalsDialog = false },
            onSave = { mode, kcal, p, f, c, fib, targetW, delta ->
                viewModel.saveNutritionGoals(mode, kcal, p, f, c, fib, targetW, delta)
                showGoalsDialog = false
            }
        )
    }

    if (showPhotoSourceDialog) {
        PhotoSourcePickerDialog(
            title = stringResource(R.string.photo_source_food_title),
            onTakePhoto = { cameraLauncher() },
            onPickGallery = { photoPicker.launch(arrayOf("image/*")) },
            onDismiss = { showPhotoSourceDialog = false }
        )
    }
}

@Composable
private fun NutritionDateSwitcher(
    state: NutritionUiState,
    isUk: Boolean,
    onPrevDay: () -> Unit,
    onNextDay: () -> Unit,
    onGoToday: () -> Unit
) {
    val isToday = state.selectedDayOffset == 0
    val canStepBack = state.selectedDayOffset > NutritionViewModel.MIN_DAY_OFFSET
    val canStepForward = state.selectedDayOffset < 0
    val locale = if (isUk) Locale("uk", "UA") else Locale.ENGLISH
    val shortDateStr = remember(state.selectedDate, isUk) {
        state.selectedDate.format(DateTimeFormatter.ofPattern("d MMM", locale))
    }
    val primaryDayLabel = when (state.selectedDayOffset) {
        0 -> stringResource(R.string.nutrition_today)
        -1 -> stringResource(R.string.nutrition_yesterday)
        else -> state.selectedDate.format(DateTimeFormatter.ofPattern("EEE, d MMM", locale))
    }
    val centerLabel = if (state.selectedDayOffset >= -1) {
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
                onClick = onPrevDay,
                enabled = canStepBack,
                modifier = Modifier.size(36.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.ChevronLeft,
                    contentDescription = stringResource(R.string.nutrition_prev_day),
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
                    .clickable(enabled = !isToday) { onGoToday() }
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
                if (state.summary.foodCaffeineMg > 0) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = GoldPr.copy(alpha = 0.18f)
                    ) {
                        Text(
                            text = "☕ ${state.summary.foodCaffeineMg} mg",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = GoldPr,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }
                if (!isToday) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = ElectricBlue.copy(alpha = 0.16f)
                    ) {
                        Text(
                            text = stringResource(R.string.nutrition_today),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = ElectricBlue,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }
            }

            IconButton(
                onClick = onNextDay,
                enabled = canStepForward,
                modifier = Modifier.size(36.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.ChevronRight,
                    contentDescription = stringResource(R.string.nutrition_next_day),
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DailyMacroSummaryCard(
    state: NutritionUiState,
    onEditGoals: () -> Unit
) {
    val summary = state.summary
    val totalKcalInt = summary.totalKcal.roundToInt()
    val targetKcal = state.targetKcal.coerceAtLeast(1)
    val kcalDiff = targetKcal - totalKcalInt
    val kcalProgress = (summary.totalKcal / targetKcal.toDouble()).toFloat().coerceIn(0f, 1f)
    val isOverKcal = totalKcalInt > targetKcal
    val kcalUnit = stringResource(R.string.nutrition_kcal_unit)
    val gUnit = stringResource(R.string.nutrition_g_unit)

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
                Column {
                    Text(
                        text = stringResource(R.string.nutrition_summary_title),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = "$totalKcalInt / $targetKcal $kcalUnit",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = (if (isOverKcal) CoralEnergy else EmeraldRest).copy(alpha = 0.16f)
                    ) {
                        Text(
                            text = if (isOverKcal) {
                                stringResource(R.string.nutrition_kcal_over, abs(kcalDiff))
                            } else {
                                stringResource(R.string.nutrition_kcal_remaining, kcalDiff)
                            },
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = if (isOverKcal) CoralEnergy else EmeraldRest,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                    IconButton(onClick = onEditGoals) {
                        Icon(
                            imageVector = Icons.Default.Edit,
                            contentDescription = stringResource(R.string.nutrition_edit_goals_cd),
                            tint = ElectricBlue,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }

            LinearProgressIndicator(
                progress = { kcalProgress },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(8.dp)
                    .clip(RoundedCornerShape(4.dp)),
                color = if (isOverKcal) CoralEnergy else ElectricBlue,
                trackColor = MaterialTheme.colorScheme.surfaceVariant,
                strokeCap = StrokeCap.Round
            )

            // 4 macro progress bars: Protein, Fat, Carbs, Fiber
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                MacroProgressColumn(
                    label = stringResource(R.string.nutrition_macro_protein),
                    current = summary.totalProteinG,
                    target = state.targetProteinG,
                    unit = gUnit,
                    color = EmeraldRest,
                    modifier = Modifier.weight(1f)
                )
                MacroProgressColumn(
                    label = stringResource(R.string.nutrition_macro_fat),
                    current = summary.totalFatG,
                    target = state.targetFatG,
                    unit = gUnit,
                    color = GoldPr,
                    modifier = Modifier.weight(1f)
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                MacroProgressColumn(
                    label = stringResource(R.string.nutrition_macro_carbs),
                    current = summary.totalCarbsG,
                    target = state.targetCarbsG,
                    unit = gUnit,
                    color = ElectricBlue,
                    modifier = Modifier.weight(1f)
                )
                MacroProgressColumn(
                    label = stringResource(R.string.nutrition_macro_fiber),
                    current = summary.totalFiberG,
                    target = state.targetFiberG,
                    unit = gUnit,
                    color = TealAccent,
                    modifier = Modifier.weight(1f)
                )
            }

            // Read-only "From Stack" badge when protein supplements were logged on this logical day
            val stackContrib = summary.stackProteinContribution
            if (stackContrib.proteinG > 0.0 || stackContrib.estimatedKcal > 0.0) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = TealAccent.copy(alpha = 0.12f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Medication,
                            contentDescription = null,
                            tint = TealAccent,
                            modifier = Modifier.size(16.dp)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(
                                    R.string.nutrition_from_stack_badge,
                                    formatMacro(stackContrib.proteinG),
                                    stackContrib.estimatedKcal.roundToInt()
                                ),
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = TealAccent
                            )
                            Text(
                                text = stringResource(R.string.nutrition_from_stack_readonly_hint),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            // Meal distribution segmented bar
            val foodKcalTotal = summary.foodKcal
            if (foodKcalTotal > 0.0) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.5f))
                Text(
                    text = stringResource(R.string.nutrition_meal_distribution),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                val mealColors = mapOf(
                    MealType.BREAKFAST to GoldPr,
                    MealType.LUNCH to ElectricBlue,
                    MealType.DINNER to EmeraldRest,
                    MealType.SNACK to BlueWatch
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(8.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant),
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    MealType.entries.forEach { meal ->
                        val mealKcal = state.mealKcalDistribution[meal] ?: 0.0
                        if (mealKcal > 0.0) {
                            val weight = (mealKcal / foodKcalTotal).toFloat().coerceAtLeast(0.03f)
                            Box(
                                modifier = Modifier
                                    .weight(weight)
                                    .height(8.dp)
                                    .background(mealColors[meal] ?: ElectricBlue)
                            )
                        }
                    }
                }
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    MealType.entries.forEach { meal ->
                        val mealKcal = state.mealKcalDistribution[meal] ?: 0.0
                        if (mealKcal > 0.0) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(8.dp)
                                        .clip(CircleShape)
                                        .background(mealColors[meal] ?: ElectricBlue)
                                )
                                Text(
                                    text = "${stringResource(meal.labelRes())} ${mealKcal.roundToInt()}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }

            state.energyBalance?.let { bal ->
                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.5f))
                val signedBalance = DailyEnergyBalanceCalculator.formatSignedBalance(bal.netBalanceKcal)
                val footerText = if (bal.smartGymDeltaKcal > 0) {
                    stringResource(
                        R.string.nutrition_energy_balance_footer_gym,
                        bal.estimatedTotalBurnKcal,
                        signedBalance
                    )
                } else {
                    stringResource(
                        R.string.nutrition_energy_balance_footer,
                        bal.estimatedTotalBurnKcal,
                        signedBalance
                    )
                }
                Text(
                    text = footerText,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun MacroProgressColumn(
    label: String,
    current: Double,
    target: Int,
    unit: String,
    color: Color,
    modifier: Modifier = Modifier
) {
    val safeTarget = target.coerceAtLeast(1)
    val progress = (current / safeTarget.toDouble()).toFloat().coerceIn(0f, 1f)
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1
            )
            Text(
                text = "${formatMacro(current)}/$target$unit",
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1
            )
        }
        LinearProgressIndicator(
            progress = { progress },
            modifier = Modifier
                .fillMaxWidth()
                .height(6.dp)
                .clip(RoundedCornerShape(3.dp)),
            color = color,
            trackColor = MaterialTheme.colorScheme.surfaceVariant,
            strokeCap = StrokeCap.Round
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun QuickFoodInputCard(
    state: NutritionUiState,
    onInputChanged: (String) -> Unit,
    onMealSelected: (MealType) -> Unit,
    onCalculateAi: () -> Unit,
    onCancelParsing: () -> Unit,
    onRestoreLastDraft: () -> Unit,
    onPickPhoto: () -> Unit,
    onOpenCatalog: () -> Unit,
    onOpenManual: () -> Unit
) {
    val isBusy = state.isParsingText || state.isScanningPhoto

    ObsidianCard(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = stringResource(R.string.nutrition_quick_input_title),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )

            OutlinedTextField(
                value = state.quickInputText,
                onValueChange = onInputChanged,
                placeholder = { Text(stringResource(R.string.nutrition_quick_input_placeholder)) },
                minLines = 2,
                maxLines = 4,
                modifier = Modifier.fillMaxWidth()
            )

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                MealType.entries.forEach { meal ->
                    FilterChip(
                        selected = state.selectedMealType == meal,
                        onClick = { onMealSelected(meal) },
                        label = {
                            Text(
                                text = stringResource(meal.labelRes()),
                                style = MaterialTheme.typography.labelSmall,
                                maxLines = 1
                            )
                        }
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = onCalculateAi,
                    enabled = !isBusy && state.quickInputText.isNotBlank(),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.weight(1.2f)
                ) {
                    if (state.isParsingText) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary
                        )
                    } else {
                        Icon(Icons.Default.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                    }
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = stringResource(
                            when {
                                state.isParsingText && state.parseStage == FoodParseStage.CHECKING_CATALOG ->
                                    R.string.nutrition_stage_checking_catalog
                                state.isParsingText ->
                                    R.string.nutrition_stage_calculating_ai
                                else -> R.string.nutrition_btn_calculate_ai
                            }
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                OutlinedButton(
                    onClick = onPickPhoto,
                    enabled = !isBusy,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    if (state.isScanningPhoto) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                    } else {
                        Icon(
                            Icons.Default.CameraAlt,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                            tint = GoldPr
                        )
                    }
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = stringResource(
                            if (state.isScanningPhoto) R.string.nutrition_btn_scanning_photo
                            else R.string.nutrition_btn_photo_label
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            if (isBusy) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(
                            when {
                                state.isScanningPhoto -> R.string.nutrition_btn_scanning_photo
                                state.parseStage == FoodParseStage.CHECKING_CATALOG -> R.string.nutrition_stage_checking_catalog
                                else -> R.string.nutrition_stage_calculating_ai
                            }
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedButton(
                        onClick = onCancelParsing,
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text(stringResource(R.string.action_cancel), maxLines = 1)
                    }
                }
            }

            if (state.canRestoreLastDraft && !isBusy) {
                AssistChip(
                    onClick = onRestoreLastDraft,
                    label = {
                        Text(
                            text = stringResource(R.string.nutrition_restore_last_draft, state.lastDismissedDraftCount),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = onOpenCatalog,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.weight(1.2f)
                ) {
                    Icon(Icons.Default.MenuBook, contentDescription = null, modifier = Modifier.size(16.dp), tint = ElectricBlue)
                    Spacer(Modifier.width(6.dp))
                    val countBadge = if (state.savedFoods.isNotEmpty()) " (${state.savedFoods.size})" else ""
                    Text(
                        text = "${stringResource(R.string.nutrition_btn_my_foods)}$countBadge",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                OutlinedButton(
                    onClick = onOpenManual,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.weight(0.8f)
                ) {
                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp), tint = EmeraldRest)
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = stringResource(R.string.nutrition_btn_manual_add),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            if (!state.hasGeminiKey) {
                Text(
                    text = stringResource(R.string.nutrition_no_api_key_hint),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            state.parseErrorKind?.let { kind ->
                val aiErr = state.parseErrorAi
                val baseMsg = if (kind == NutritionErrorKind.AI_NETWORK_ERROR && aiErr != null) {
                    val localized = stringResource(aiErr.kind.labelRes())
                    if (aiErr.codeHint != null) "$localized (${aiErr.codeHint})" else localized
                } else {
                    when (kind) {
                        NutritionErrorKind.PARSE_EMPTY -> stringResource(R.string.nutrition_parse_empty_error)
                        NutritionErrorKind.IMAGE_READ_FAILED -> stringResource(R.string.nutrition_parse_image_read_error)
                        NutritionErrorKind.AI_NETWORK_ERROR -> stringResource(R.string.nutrition_parse_ai_error)
                    }
                }
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = baseMsg,
                        style = MaterialTheme.typography.labelSmall,
                        color = CoralEnergy
                    )
                    if (kind != NutritionErrorKind.AI_NETWORK_ERROR || aiErr == null) {
                        state.parseErrorDetail?.takeIf { it.isNotBlank() }?.let { detail ->
                            Text(
                                text = detail,
                                style = MaterialTheme.typography.labelSmall,
                                color = CoralEnergy.copy(alpha = 0.8f),
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MealGroupCard(
    mealType: MealType,
    logs: List<FoodLogEntity>,
    onEdit: (FoodLogEntity) -> Unit,
    onDelete: (FoodLogEntity) -> Unit
) {
    val groupKcal = logs.sumOf { it.kcal }.roundToInt()
    val groupProtein = logs.sumOf { it.proteinG }
    val kcalUnit = stringResource(R.string.nutrition_kcal_unit)
    val gUnit = stringResource(R.string.nutrition_g_unit)

    ObsidianCard(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(mealType.labelRes()),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "$groupKcal $kcalUnit • ${formatMacro(groupProtein)}$gUnit",
                    style = MaterialTheme.typography.labelMedium,
                    color = ElectricBlue,
                    fontWeight = FontWeight.SemiBold
                )
            }

            logs.forEachIndexed { idx, log ->
                if (idx > 0) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
                }
                val isUkLocal = LocalConfiguration.current.locales[0]?.language == "uk"
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 6.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = log.localizedName(isUkLocal),
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                            if (log.caffeineMg > 0) {
                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = GoldPr.copy(alpha = 0.16f)
                                ) {
                                    Text(
                                        text = "☕ ${log.caffeineMg} mg",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = GoldPr,
                                        modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                                    )
                                }
                            }
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant
                            ) {
                                Text(
                                    text = stringResource(log.source.labelRes()),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                                )
                            }
                        }
                        Text(
                            text = "${formatMacro(log.grams)}$gUnit • ${log.kcal.roundToInt()} $kcalUnit • " +
                                "${stringResource(R.string.nutrition_macro_protein).take(1)} ${formatMacro(log.proteinG)} " +
                                "${stringResource(R.string.nutrition_macro_fat).take(1)} ${formatMacro(log.fatG)} " +
                                "${stringResource(R.string.nutrition_macro_carbs).take(1)} ${formatMacro(log.carbsG)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = { onEdit(log) },
                            modifier = Modifier.size(34.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Edit,
                                contentDescription = stringResource(R.string.nutrition_edit_log_cd),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        IconButton(
                            onClick = { onDelete(log) },
                            modifier = Modifier.size(34.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Delete,
                                contentDescription = stringResource(R.string.nutrition_delete_log_cd),
                                tint = CoralEnergy,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AdaptiveTdeeCard(
    state: NutritionUiState,
    expanded: Boolean,
    onToggleExpand: () -> Unit,
    onEditGoals: () -> Unit,
    onApplyRecommended: () -> Unit
) {
    val rec = state.adaptiveEnergy
    val kcalUnit = stringResource(R.string.nutrition_kcal_unit)
    val kgWkUnit = stringResource(R.string.nutrition_kg_week_unit)

    val statusColor = when (rec?.status) {
        AdaptiveEnergyStatus.ON_TRACK -> EmeraldRest
        AdaptiveEnergyStatus.RAPID_LOSS_LBM_RISK -> CoralEnergy
        AdaptiveEnergyStatus.PLATEAU,
        AdaptiveEnergyStatus.LOSING_TOO_SLOW,
        AdaptiveEnergyStatus.GAINING_TOO_FAST,
        AdaptiveEnergyStatus.GAINING_TOO_SLOW -> GoldPr
        AdaptiveEnergyStatus.INSUFFICIENT_DATA, null -> MaterialTheme.colorScheme.onSurfaceVariant
    }

    ObsidianCard(
        highlightedBorder = if (rec?.lbmRiskFlag == true) CoralEnergy else null,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onToggleExpand() },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Default.Scale,
                        contentDescription = null,
                        tint = ElectricBlue,
                        modifier = Modifier.size(20.dp)
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.nutrition_tdee_card_title),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = stringResource(state.nutritionGoalMode.labelRes()),
                                style = MaterialTheme.typography.labelSmall,
                                color = ElectricBlue,
                                fontWeight = FontWeight.SemiBold
                            )
                            if (rec != null) {
                                Text(
                                    text = "• ${stringResource(rec.status.labelRes())}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = statusColor,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }
                }
                Icon(
                    imageVector = if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            AnimatedVisibility(visible = expanded) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.5f))

                    if (state.isLoadingAdaptiveEnergy) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.padding(vertical = 6.dp)
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                            Text(
                                text = stringResource(R.string.nutrition_tdee_loading),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    } else if (rec == null || rec.status == AdaptiveEnergyStatus.INSUFFICIENT_DATA) {
                        Text(
                            text = stringResource(R.string.nutrition_tdee_insufficient_hint),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (rec != null) {
                            Text(
                                text = stringResource(
                                    R.string.nutrition_tdee_data_coverage,
                                    rec.validCalorieDays,
                                    rec.priorWeightSamples,
                                    rec.recentWeightSamples
                                ),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    } else {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            TdeeStatBox(
                                label = stringResource(R.string.nutrition_tdee_est_label),
                                value = "${rec.estimatedTdeeKcal ?: "—"} $kcalUnit",
                                accent = ElectricBlue,
                                modifier = Modifier.weight(1f)
                            )
                            TdeeStatBox(
                                label = stringResource(R.string.nutrition_tdee_target_label),
                                value = "${rec.currentTargetKcal} $kcalUnit",
                                accent = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.weight(1f)
                            )
                            TdeeStatBox(
                                label = stringResource(R.string.nutrition_tdee_recommended_label),
                                value = "${rec.recommendedKcal} $kcalUnit",
                                accent = statusColor,
                                modifier = Modifier.weight(1f)
                            )
                        }

                        rec.avgDailyKcal?.let { avgKcal ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = stringResource(R.string.nutrition_tdee_avg_intake_label),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = "${avgKcal.roundToInt()} $kcalUnit",
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }

                        rec.actualWeeklyWeightDeltaKg?.let { actualDelta ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = if (rec.usedPreliminaryTrend) {
                                        stringResource(R.string.nutrition_tdee_weight_trend_ols_label, rec.weightLookbackDays)
                                    } else {
                                        stringResource(R.string.nutrition_tdee_weight_trend_label)
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = "${formatSignedDecimal(actualDelta)} / ${formatSignedDecimal(rec.targetWeeklyWeightDeltaKg)} $kgWkUnit",
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = stringResource(
                                    R.string.nutrition_tdee_data_coverage,
                                    rec.validCalorieDays,
                                    rec.priorWeightSamples,
                                    rec.recentWeightSamples
                                ),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = ElectricBlue.copy(alpha = 0.14f)
                            ) {
                                Text(
                                    text = stringResource(
                                        if (rec.usedPreliminaryTrend) R.string.nutrition_confidence_preliminary
                                        else rec.confidence.labelRes()
                                    ),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = ElectricBlue,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }

                        if (rec.lbmRiskFlag) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Warning,
                                    contentDescription = null,
                                    tint = CoralEnergy,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = stringResource(R.string.nutrition_tdee_lbm_warning),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = CoralEnergy
                                )
                            }
                        } else if (rec.plateauFlag) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Warning,
                                    contentDescription = null,
                                    tint = GoldPr,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = stringResource(R.string.nutrition_tdee_plateau_warning),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = GoldPr
                                )
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = onEditGoals,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(stringResource(R.string.nutrition_tdee_edit_goals), maxLines = 1)
                        }
                        if (rec != null &&
                            rec.status != AdaptiveEnergyStatus.INSUFFICIENT_DATA &&
                            rec.recommendedKcal != rec.currentTargetKcal
                        ) {
                            Button(
                                onClick = onApplyRecommended,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Text(
                                    text = stringResource(R.string.nutrition_tdee_apply_btn, rec.recommendedKcal),
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TdeeStatBox(
    label: String,
    value: String,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = value,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                color = accent,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SmartMealRecommendationsCard(
    plan: MealRecommendationPlan,
    aiIdeas: List<MealSuggestion>,
    isLoadingAi: Boolean,
    aiError: NutritionAiError?,
    hasGeminiKey: Boolean,
    isUk: Boolean,
    expanded: Boolean,
    onToggleExpand: () -> Unit,
    onMoreIdeasAi: () -> Unit,
    onLogDirect: (MealSuggestion) -> Unit,
    onOpenPreview: (MealSuggestion) -> Unit
) {
    val gUnit = stringResource(R.string.nutrition_g_unit)
    val kcalUnit = stringResource(R.string.nutrition_kcal_unit)

    ObsidianCard(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onToggleExpand() },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Default.Restaurant,
                        contentDescription = null,
                        tint = EmeraldRest,
                        modifier = Modifier.size(20.dp)
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = stringResource(R.string.nutrition_rec_card_title),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = ElectricBlue.copy(alpha = 0.16f)
                            ) {
                                Text(
                                    text = stringResource(plan.nextMealSlot.labelRes()),
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = ElectricBlue,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }
                        Text(
                            text = stringResource(plan.headlineKind.labelRes()),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Icon(
                    imageVector = if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            AnimatedVisibility(visible = expanded) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.5f))

                    plan.suggestions.forEach { suggestion ->
                        MealSuggestionRow(
                            suggestion = suggestion,
                            isUk = isUk,
                            gUnit = gUnit,
                            kcalUnit = kcalUnit,
                            onLogDirect = { onLogDirect(suggestion) },
                            onOpenPreview = { onOpenPreview(suggestion) }
                        )
                    }

                    if (aiIdeas.isNotEmpty()) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
                        Text(
                            text = stringResource(R.string.nutrition_rec_ai_section_title),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = GoldPr
                        )
                        aiIdeas.forEach { idea ->
                            MealSuggestionRow(
                                suggestion = idea,
                                isUk = isUk,
                                gUnit = gUnit,
                                kcalUnit = kcalUnit,
                                onLogDirect = { onLogDirect(idea) },
                                onOpenPreview = { onOpenPreview(idea) }
                            )
                        }
                    }

                    if (aiError != null) {
                        val base = stringResource(aiError.kind.labelRes())
                        val text = if (aiError.codeHint != null) "$base (${aiError.codeHint})" else base
                        Text(
                            text = text,
                            style = MaterialTheme.typography.labelSmall,
                            color = CoralEnergy,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    if (hasGeminiKey) {
                        OutlinedButton(
                            onClick = onMoreIdeasAi,
                            enabled = !isLoadingAi,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            if (isLoadingAi) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Default.AutoAwesome,
                                    contentDescription = null,
                                    tint = GoldPr,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = stringResource(
                                    if (isLoadingAi) R.string.nutrition_rec_ai_loading
                                    else R.string.nutrition_rec_more_ideas_ai
                                ),
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MealSuggestionRow(
    suggestion: MealSuggestion,
    isUk: Boolean,
    gUnit: String,
    kcalUnit: String,
    onLogDirect: () -> Unit,
    onOpenPreview: () -> Unit
) {
    val name = if (isUk) suggestion.nameUk else suggestion.nameEn
    val reason = if (isUk) suggestion.reasonUk else suggestion.reasonEn
    val pShort = stringResource(R.string.nutrition_macro_protein).take(1)
    val fShort = stringResource(R.string.nutrition_macro_fat).take(1)
    val cShort = stringResource(R.string.nutrition_macro_carbs).take(1)

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
        onClick = onOpenPreview,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Text(
                    text = "$name • ${suggestion.grams.roundToInt()}$gUnit",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${suggestion.kcal.roundToInt()} $kcalUnit • $pShort ${formatMacro(suggestion.proteinG)} • $fShort ${formatMacro(suggestion.fatG)} • $cShort ${formatMacro(suggestion.carbsG)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = ElectricBlue,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = reason,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                if (suggestion.tags.isNotEmpty()) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        suggestion.tags.take(3).forEach { tag ->
                            val tagColor = when (tag) {
                                MealSuggestionTag.HIGH_PROTEIN -> EmeraldRest
                                MealSuggestionTag.TRAINING_CARBS -> ElectricBlue
                                MealSuggestionTag.SLOW_PROTEIN -> TealAccent
                                MealSuggestionTag.LIGHT_SNACK -> BlueWatch
                                MealSuggestionTag.FIBER_BOOST -> EmeraldRest
                                MealSuggestionTag.FROM_CATALOG -> GoldPr
                                MealSuggestionTag.AI_IDEA -> GoldPr
                            }
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = tagColor.copy(alpha = 0.14f)
                            ) {
                                Text(
                                    text = stringResource(tag.labelRes()),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = tagColor,
                                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                                )
                            }
                        }
                    }
                }
            }

            Surface(
                shape = RoundedCornerShape(10.dp),
                color = EmeraldRest.copy(alpha = 0.18f),
                onClick = onLogDirect
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Add,
                        contentDescription = stringResource(R.string.nutrition_rec_log_btn),
                        tint = EmeraldRest,
                        modifier = Modifier.size(15.dp)
                    )
                    Text(
                        text = stringResource(R.string.nutrition_rec_log_btn),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = EmeraldRest,
                        maxLines = 1
                    )
                }
            }
        }
    }
}
