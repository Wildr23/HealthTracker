package com.gymtracker.app.ui.gym

import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.AccessibilityNew
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Watch
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.TextButton
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gymtracker.app.R
import com.gymtracker.app.data.db.ExerciseEntity
import com.gymtracker.app.data.db.RoutineDayWithExercises
import com.gymtracker.app.data.db.WorkoutFull
import com.gymtracker.app.data.prefs.ExerciseGoalConfig
import com.gymtracker.app.domain.PrEngine
import com.gymtracker.app.ui.gym.goals.GoalEditorBottomSheet
import com.gymtracker.app.ui.gym.goals.MyGoalsHeroSection
import com.gymtracker.app.ui.common.formatDurationMinSec
import com.gymtracker.app.ui.common.formatInstantShort
import com.gymtracker.app.ui.common.isUkrainianLocale
import com.gymtracker.app.ui.common.labelRes
import com.gymtracker.app.ui.common.localizedName
import com.gymtracker.app.ui.components.BodyMapCanvas
import com.gymtracker.app.ui.components.BodyMapModalSheet
import com.gymtracker.app.ui.components.BodyMapMode
import com.gymtracker.app.ui.components.MiniBodyMap
import com.gymtracker.app.ui.components.MuscleCategoryCircle
import com.gymtracker.app.ui.components.MuscleCategoryGroup
import com.gymtracker.app.ui.components.computeRoutineDayMuscleBreakdown
import com.gymtracker.app.ui.components.labelRes as recGroupLabelRes
import com.gymtracker.app.ui.components.muscleIntensityForExercise
import com.gymtracker.app.ui.theme.CardElevated
import com.gymtracker.app.ui.theme.CoralEnergy
import com.gymtracker.app.ui.theme.ElectricBlue
import com.gymtracker.app.ui.theme.EmeraldRest
import com.gymtracker.app.ui.theme.GoldPr
import com.gymtracker.app.ui.theme.ObsidianCard
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.roundToInt

@Composable
fun GymScreen(
    onOpenActiveWorkout: (Long) -> Unit,
    onOpenWorkoutSummary: (Long) -> Unit,
    onOpenExerciseDetail: (Long) -> Unit,
    onOpenMuscleRecovery: () -> Unit = {},
    requestedTab: Int? = null,
    onRequestedTabConsumed: () -> Unit = {},
    viewModel: GymViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val isUk = isUkrainianLocale()
    var selectedTab by rememberSaveable { mutableIntStateOf(0) }

    LaunchedEffect(requestedTab) {
        if (requestedTab != null && requestedTab in 0..2) {
            selectedTab = requestedTab
            onRequestedTabConsumed()
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        TabRow(selectedTabIndex = selectedTab) {
            Tab(
                selected = selectedTab == 0,
                onClick = { selectedTab = 0 },
                text = { Text(stringResource(R.string.gym_tab_routines), maxLines = 1) }
            )
            Tab(
                selected = selectedTab == 1,
                onClick = { selectedTab = 1 },
                text = { Text(stringResource(R.string.gym_tab_exercises), maxLines = 1) }
            )
            Tab(
                selected = selectedTab == 2,
                onClick = { selectedTab = 2 },
                text = { Text(stringResource(R.string.gym_tab_progress), maxLines = 1) }
            )
        }

        when (selectedTab) {
            0 -> RoutinesTab(
                state = state,
                isUk = isUk,
                onSelectRoutine = viewModel::selectRoutine,
                onSelectDay = viewModel::selectRoutineDay,
                onStartDay = { dayId, name -> viewModel.startRoutineDay(dayId, name, onOpenActiveWorkout) },
                onCreateRoutine = viewModel::createRoutine,
                onRenameRoutine = viewModel::renameRoutine,
                onDeleteRoutine = viewModel::deleteRoutine,
                onAddDay = viewModel::addRoutineDay,
                onRenameDay = viewModel::renameRoutineDay,
                onMoveDay = viewModel::moveRoutineDay,
                onDeleteDay = viewModel::deleteRoutineDay,
                onAddExerciseToDay = viewModel::addExerciseToDay,
                onUpdateDayExercise = viewModel::updateDayExercise,
                onMoveDayExercise = viewModel::moveDayExercise,
                onToggleSupersetWithNext = viewModel::toggleSupersetWithNext,
                onRemoveExerciseFromDay = viewModel::removeExerciseFromDay
            )
            1 -> ExercisesTab(
                state = state,
                isUk = isUk,
                onQueryChange = viewModel::setSearchQuery,
                onSelectCategory = viewModel::selectCategory,
                onOpenExercise = onOpenExerciseDetail,
                onCreateCustomExercise = viewModel::createCustomExercise,
                onUpdateCustomExercise = viewModel::updateCustomExercise,
                onArchiveCustomExercise = viewModel::archiveCustomExercise
            )
            2 -> ProgressTab(
                state = state,
                isUk = isUk,
                onToggleExternal = viewModel::setShowExternalCardio,
                onRefreshPending = viewModel::refreshPendingHc,
                onOpenWorkout = onOpenWorkoutSummary,
                onOpenRecovery = onOpenMuscleRecovery,
                onSaveGoal = viewModel::saveExerciseGoal,
                onRemoveGoal = viewModel::removeExerciseGoal
            )
        }
    }
}

@Composable
private fun RoutinesTab(
    state: GymUiState,
    isUk: Boolean,
    onSelectRoutine: (Long) -> Unit,
    onSelectDay: (Long) -> Unit,
    onStartDay: (Long, String) -> Unit,
    onCreateRoutine: (String, String) -> Unit,
    onRenameRoutine: (Long, String) -> Unit,
    onDeleteRoutine: (Long) -> Unit,
    onAddDay: (Long, String) -> Unit,
    onRenameDay: (Long, String) -> Unit,
    onMoveDay: (Long, Long, Int) -> Unit,
    onDeleteDay: (Long) -> Unit,
    onAddExerciseToDay: (Long, Long, Int, String?, Int?) -> Unit,
    onUpdateDayExercise: (Long, Int, String?, Int?) -> Unit,
    onMoveDayExercise: (Long, Long, Int) -> Unit,
    onToggleSupersetWithNext: (Long, Long) -> Unit,
    onRemoveExerciseFromDay: (Long, Long) -> Unit
) {
    var subMode by rememberSaveable { mutableIntStateOf(0) } // 0 = Overview, 1 = Day Details
    var editMode by rememberSaveable { mutableStateOf(false) }
    var showBodyMapDayId by rememberSaveable { mutableStateOf<Long?>(null) }

    var showCreateRoutineDialog by rememberSaveable { mutableStateOf(false) }
    var renameRoutineTarget by remember { mutableStateOf<com.gymtracker.app.data.db.RoutineWithDays?>(null) }
    var showAddDayDialog by rememberSaveable { mutableStateOf(false) }
    var renameDayTarget by remember { mutableStateOf<RoutineDayWithExercises?>(null) }
    var pendingDeleteRoutineId by rememberSaveable { mutableStateOf<Long?>(null) }
    var pendingDeleteDayId by rememberSaveable { mutableStateOf<Long?>(null) }
    var showAddExDialog by rememberSaveable { mutableStateOf(false) }
    var editDayExTarget by remember { mutableStateOf<com.gymtracker.app.data.db.RoutineDayExerciseWithExercise?>(null) }

    val selectedRoutine = remember(state.routines, state.selectedRoutineId) {
        state.routines.firstOrNull { it.routine.id == state.selectedRoutineId } ?: state.routines.firstOrNull()
    }
    val allDays = remember(selectedRoutine) {
        selectedRoutine?.days?.filter { it.day.deletedAt == null }?.sortedBy { it.day.orderIndex }.orEmpty()
    }
    val selectedDay = remember(allDays, state.selectedRoutineDayId) {
        allDays.firstOrNull { it.day.id == state.selectedRoutineDayId } ?: allDays.firstOrNull()
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Split Selector Chips + Title + Edit Toggle + Watch Reminder
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    state.routines.forEach { r ->
                        FilterChip(
                            selected = r.routine.id == selectedRoutine?.routine?.id,
                            onClick = { onSelectRoutine(r.routine.id) },
                            label = { Text(r.routine.name, maxLines = 1) }
                        )
                    }
                    AssistChip(
                        onClick = { showCreateRoutineDialog = true },
                        leadingIcon = { Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp)) },
                        label = { Text(stringResource(R.string.builder_new_routine_chip), maxLines = 1) }
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = selectedRoutine?.routine?.name ?: stringResource(R.string.gym_tab_routines),
                        style = MaterialTheme.typography.headlineSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    if (selectedRoutine != null) {
                        if (editMode) {
                            TextButton(onClick = { renameRoutineTarget = selectedRoutine }) {
                                Text(stringResource(R.string.gym_rename_routine_btn))
                            }
                            if (state.routines.size > 1) {
                                IconButton(onClick = { pendingDeleteRoutineId = selectedRoutine.routine.id }) {
                                    Icon(Icons.Default.Delete, contentDescription = stringResource(R.string.action_delete), tint = CoralEnergy)
                                }
                            }
                        }
                        TextButton(onClick = { editMode = !editMode }) {
                            Text(
                                text = stringResource(if (editMode) R.string.gym_done_editing_btn else R.string.gym_edit_routine_btn),
                                color = if (editMode) ElectricBlue else MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    FilterChip(
                        selected = subMode == 0,
                        onClick = { subMode = 0 },
                        label = { Text(stringResource(R.string.routines_overview)) },
                        modifier = Modifier.weight(1f)
                    )
                    FilterChip(
                        selected = subMode == 1,
                        onClick = { subMode = 1 },
                        label = { Text(stringResource(R.string.routines_day_details)) },
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            if (allDays.isEmpty()) {
                Column(
                    modifier = Modifier.fillMaxSize().padding(24.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(stringResource(R.string.gym_no_routines), style = MaterialTheme.typography.bodyLarge)
                    Spacer(Modifier.height(12.dp))
                    if (selectedRoutine != null) {
                        Button(onClick = { showAddDayDialog = true }) {
                            Icon(Icons.Default.Add, contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(R.string.builder_add_day_btn))
                        }
                    } else {
                        Button(onClick = { showCreateRoutineDialog = true }) {
                            Icon(Icons.Default.Add, contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(R.string.builder_new_routine_chip))
                        }
                    }
                }
            } else if (subMode == 0) {
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 104.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    itemsIndexed(allDays, key = { _, it -> it.day.id }) { idx, dayWithEx ->
                        val isSelected = dayWithEx.day.id == selectedDay?.day?.id
                        val (muscles, _) = remember(dayWithEx.exercises) {
                            computeRoutineDayMuscleBreakdown(dayWithEx.exercises)
                        }
                        val estMin = remember(dayWithEx.exercises) {
                            val setsMin = dayWithEx.exercises.sumOf { it.dayExercise.targetSets * 3 }
                            setsMin.coerceAtLeast(15)
                        }
                        val lastDate = state.lastDoneByDayId[dayWithEx.day.id]
                        val lastLabel = lastDate?.let { d ->
                            val diff = ChronoUnit.DAYS.between(d, LocalDate.now()).toInt()
                            when {
                                diff <= 0 -> stringResource(R.string.routines_today)
                                diff == 1 -> stringResource(R.string.routines_yesterday)
                                else -> stringResource(R.string.routines_days_ago, diff)
                            }
                        } ?: stringResource(R.string.routines_never)

                        ObsidianCard(
                            highlightedBorder = if (isSelected) ElectricBlue else null,
                            onClick = {
                                onSelectDay(dayWithEx.day.id)
                                if (editMode) subMode = 1
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    MiniBodyMap(
                                        muscleIntensity = muscles,
                                        modifier = Modifier.size(58.dp)
                                    )
                                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Surface(shape = RoundedCornerShape(6.dp), color = CardElevated) {
                                                Text(
                                                    text = stringResource(dayTagLabelRes(dayWithEx.day.name)),
                                                    style = MaterialTheme.typography.labelMedium,
                                                    color = ElectricBlue,
                                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                                )
                                            }
                                            val ready = state.dayReadinessByDayId[dayWithEx.day.id]
                                            if (ready != null) {
                                                val rColor = when {
                                                    ready >= 85 -> EmeraldRest
                                                    ready >= 60 -> GoldPr
                                                    else -> CoralEnergy
                                                }
                                                Surface(shape = RoundedCornerShape(6.dp), color = rColor.copy(alpha = 0.16f)) {
                                                    Text(
                                                        text = stringResource(R.string.recovery_day_badge, ready),
                                                        style = MaterialTheme.typography.labelMedium,
                                                        fontWeight = FontWeight.SemiBold,
                                                        color = rColor,
                                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                                    )
                                                }
                                            }
                                        }
                                        Text(
                                            text = dayWithEx.day.name,
                                            style = MaterialTheme.typography.titleMedium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = "~$estMin ${stringResource(R.string.unit_min)} • ${dayWithEx.exercises.size} ${stringResource(R.string.unit_ex_short)}",
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Text(
                                        text = lastLabel,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }

                                if (editMode && selectedRoutine != null) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.End
                                    ) {
                                        if (idx > 0) {
                                            IconButton(onClick = { onMoveDay(selectedRoutine.routine.id, dayWithEx.day.id, -1) }) {
                                                Icon(Icons.Default.ArrowUpward, contentDescription = null)
                                            }
                                        }
                                        if (idx < allDays.lastIndex) {
                                            IconButton(onClick = { onMoveDay(selectedRoutine.routine.id, dayWithEx.day.id, 1) }) {
                                                Icon(Icons.Default.ArrowDownward, contentDescription = null)
                                            }
                                        }
                                        IconButton(onClick = { renameDayTarget = dayWithEx }) {
                                            Icon(Icons.Default.Edit, contentDescription = null)
                                        }
                                        IconButton(onClick = { pendingDeleteDayId = dayWithEx.day.id }) {
                                            Icon(Icons.Default.Delete, contentDescription = null, tint = CoralEnergy)
                                        }
                                    }
                                }
                            }
                        }
                    }

                    if (selectedRoutine != null) {
                        item {
                            OutlinedButton(
                                onClick = { showAddDayDialog = true },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Icon(Icons.Default.Add, contentDescription = null)
                                Spacer(Modifier.width(6.dp))
                                Text(stringResource(R.string.builder_add_day_btn))
                            }
                        }
                    }
                }
            } else if (selectedDay != null) {
                val orderedDayExercises = selectedDay.exercises
                    .filter { it.dayExercise.deletedAt == null }
                    .sortedBy { it.dayExercise.orderIndex }
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 104.dp),
                    verticalArrangement = Arrangement.spacedBy(0.dp)
                ) {
                    item {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(selectedDay.day.name, style = MaterialTheme.typography.titleLarge)
                                Text(
                                    text = stringResource(R.string.routines_exercises_count, orderedDayExercises.size),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            OutlinedButton(onClick = { showBodyMapDayId = selectedDay.day.id }) {
                                Icon(Icons.Default.AccessibilityNew, contentDescription = null, tint = ElectricBlue)
                                Spacer(Modifier.width(6.dp))
                                Text("BodyMap")
                            }
                        }
                    }

                    itemsIndexed(orderedDayExercises, key = { _, it -> it.dayExercise.id }) { idx, de ->
                        val nextDe = orderedDayExercises.getOrNull(idx + 1)
                        val isLinkedSuperset = de.dayExercise.supersetGroup != null &&
                            nextDe?.dayExercise?.supersetGroup == de.dayExercise.supersetGroup

                        ObsidianCard(
                            onClick = { editDayExTarget = de },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    MiniBodyMap(
                                        muscleIntensity = muscleIntensityForExercise(de.exercise),
                                        modifier = Modifier.size(52.dp)
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(de.exercise.localizedName(isUk), style = MaterialTheme.typography.titleMedium)
                                        val repsSummary = de.dayExercise.targetReps?.let { " × $it" } ?: ""
                                        val restSummary = de.dayExercise.restSeconds?.let { " • ${it}s" } ?: ""
                                        Text(
                                            text = stringResource(R.string.routines_sets_count, de.dayExercise.targetSets) + repsSummary + restSummary,
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    if (editMode) {
                                        IconButton(onClick = { editDayExTarget = de }) {
                                            Icon(Icons.Default.Edit, contentDescription = null)
                                        }
                                    }
                                }
                                if (editMode) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.End
                                    ) {
                                        if (idx > 0) {
                                            IconButton(onClick = { onMoveDayExercise(selectedDay.day.id, de.dayExercise.id, -1) }) {
                                                Icon(Icons.Default.ArrowUpward, contentDescription = null)
                                            }
                                        }
                                        if (idx < orderedDayExercises.lastIndex) {
                                            IconButton(onClick = { onMoveDayExercise(selectedDay.day.id, de.dayExercise.id, 1) }) {
                                                Icon(Icons.Default.ArrowDownward, contentDescription = null)
                                            }
                                            IconButton(onClick = { onToggleSupersetWithNext(selectedDay.day.id, de.dayExercise.id) }) {
                                                Icon(
                                                    Icons.Default.Link,
                                                    contentDescription = null,
                                                    tint = if (isLinkedSuperset) ElectricBlue else MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                        }
                                        IconButton(onClick = { onRemoveExerciseFromDay(selectedDay.day.id, de.dayExercise.id) }) {
                                            Icon(Icons.Default.Delete, contentDescription = null, tint = CoralEnergy)
                                        }
                                    }
                                }
                            }
                        }
                        if (isLinkedSuperset) {
                            SupersetConnector()
                        } else {
                            Spacer(Modifier.height(8.dp))
                        }
                    }

                    item {
                        Spacer(Modifier.height(4.dp))
                        OutlinedButton(
                            onClick = { showAddExDialog = true },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Default.Add, contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(R.string.builder_add_exercise_title))
                        }
                    }
                }
            }
        }

        // Bottom floating Start Workout CTA matching Jefit 110727
        if (selectedDay != null) {
            Button(
                onClick = { onStartDay(selectedDay.day.id, selectedDay.day.name) },
                shape = RoundedCornerShape(28.dp),
                colors = ButtonDefaults.buttonColors(containerColor = ElectricBlue),
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(16.dp)
                    .height(52.dp)
            ) {
                Icon(Icons.Default.PlayArrow, contentDescription = null)
                Spacer(Modifier.width(6.dp))
                Text(
                    text = stringResource(R.string.today_start_workout),
                    fontWeight = FontWeight.Bold,
                    maxLines = 1
                )
            }
        }
    }

    if (showCreateRoutineDialog) {
        CreateRenameTextDialog(
            title = stringResource(R.string.builder_new_routine_chip),
            label = stringResource(R.string.builder_routine_name_label),
            secondaryLabel = stringResource(R.string.builder_first_day_label),
            secondaryInitial = if (isUk) "День 1" else "Day 1",
            confirmText = stringResource(R.string.action_save),
            onConfirm = { name, day1 ->
                onCreateRoutine(name, day1.ifBlank { "Day 1" })
                showCreateRoutineDialog = false
            },
            onDismiss = { showCreateRoutineDialog = false }
        )
    }

    pendingDeleteRoutineId?.let { routineId ->
        AlertDialog(
            onDismissRequest = { pendingDeleteRoutineId = null },
            title = { Text(stringResource(R.string.confirm_delete_routine_title)) },
            text = { Text(stringResource(R.string.confirm_delete_routine_body)) },
            confirmButton = {
                TextButton(onClick = {
                    onDeleteRoutine(routineId)
                    pendingDeleteRoutineId = null
                }) {
                    Text(stringResource(R.string.action_delete), color = CoralEnergy)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDeleteRoutineId = null }) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }

    pendingDeleteDayId?.let { dayId ->
        AlertDialog(
            onDismissRequest = { pendingDeleteDayId = null },
            title = { Text(stringResource(R.string.confirm_delete_day_title)) },
            text = { Text(stringResource(R.string.confirm_delete_day_body)) },
            confirmButton = {
                TextButton(onClick = {
                    onDeleteDay(dayId)
                    pendingDeleteDayId = null
                }) {
                    Text(stringResource(R.string.action_delete), color = CoralEnergy)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDeleteDayId = null }) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }

    renameRoutineTarget?.let { target ->
        CreateRenameTextDialog(
            title = stringResource(R.string.builder_rename_routine_title),
            label = stringResource(R.string.builder_routine_name_label),
            initialValue = target.routine.name,
            confirmText = stringResource(R.string.action_save),
            onConfirm = { name, _ ->
                onRenameRoutine(target.routine.id, name)
                renameRoutineTarget = null
            },
            onDismiss = { renameRoutineTarget = null }
        )
    }

    if (showAddDayDialog && selectedRoutine != null) {
        CreateRenameTextDialog(
            title = stringResource(R.string.builder_add_day_btn),
            label = stringResource(R.string.builder_day_name_label),
            confirmText = stringResource(R.string.action_save),
            onConfirm = { dayName, _ ->
                onAddDay(selectedRoutine.routine.id, dayName)
                showAddDayDialog = false
            },
            onDismiss = { showAddDayDialog = false }
        )
    }

    renameDayTarget?.let { target ->
        CreateRenameTextDialog(
            title = stringResource(R.string.builder_rename_day_title),
            label = stringResource(R.string.builder_day_name_label),
            initialValue = target.day.name,
            confirmText = stringResource(R.string.action_save),
            onConfirm = { dayName, _ ->
                onRenameDay(target.day.id, dayName)
                renameDayTarget = null
            },
            onDismiss = { renameDayTarget = null }
        )
    }

    if (showAddExDialog && selectedDay != null) {
        AddExerciseToDayDialog(
            exercises = state.allCatalogExercises,
            isUk = isUk,
            onSelect = { exId, sets, reps, restSec ->
                onAddExerciseToDay(selectedDay.day.id, exId, sets, reps, restSec)
                showAddExDialog = false
            },
            onDismiss = { showAddExDialog = false }
        )
    }

    editDayExTarget?.let { de ->
        EditDayExerciseDialog(
            item = de,
            isUk = isUk,
            onSave = { sets, reps, rest ->
                onUpdateDayExercise(de.dayExercise.id, sets, reps, rest)
                editDayExTarget = null
            },
            onDismiss = { editDayExTarget = null }
        )
    }

    allDays.firstOrNull { it.day.id == showBodyMapDayId }?.let { day ->
        val (muscles, breakdown) = remember(day) { computeRoutineDayMuscleBreakdown(day.exercises) }
        BodyMapModalSheet(
            title = day.day.name,
            muscleIntensity = muscles,
            breakdown = breakdown,
            onDismiss = { showBodyMapDayId = null }
        )
    }
}

@Composable
private fun SupersetConnector() {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 34.dp)
            .height(22.dp),
        contentAlignment = Alignment.CenterStart
    ) {
        val lineColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
        Canvas(modifier = Modifier.width(20.dp).height(22.dp)) {
            drawLine(
                color = lineColor,
                start = Offset(size.width / 2f, 0f),
                end = Offset(size.width / 2f, size.height),
                strokeWidth = 2.dp.toPx(),
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 4f))
            )
        }
        Icon(
            Icons.Default.Link,
            contentDescription = null,
            tint = ElectricBlue,
            modifier = Modifier
                .size(18.dp)
                .background(MaterialTheme.colorScheme.background, CircleShape)
        )
    }
}

@StringRes
private fun dayTagLabelRes(name: String): Int {
    val lower = name.lowercase()
    return when {
        lower.contains("chest") || lower.contains("push") || lower.contains("груд") || lower.contains("жим") -> R.string.gym_day_tag_chest
        lower.contains("back") || lower.contains("pull") || lower.contains("спин") || lower.contains("тяг") -> R.string.gym_day_tag_back
        lower.contains("leg") || lower.contains("ніг") || lower.contains("ног") -> R.string.gym_day_tag_legs
        else -> R.string.gym_day_tag_any
    }
}

@Composable
private fun ExercisesTab(
    state: GymUiState,
    isUk: Boolean,
    onQueryChange: (String) -> Unit,
    onSelectCategory: (MuscleCategoryGroup?) -> Unit,
    onOpenExercise: (Long) -> Unit,
    onCreateCustomExercise: (
        nameEn: String,
        nameUk: String,
        type: com.gymtracker.app.data.db.ExerciseType,
        primaryMuscle: com.gymtracker.app.data.db.Muscle,
        secondaryMuscles: List<com.gymtracker.app.data.db.Muscle>,
        calorieTier: com.gymtracker.app.data.db.CalorieTier
    ) -> Unit,
    onUpdateCustomExercise: (
        exerciseId: Long,
        nameEn: String,
        nameUk: String,
        type: com.gymtracker.app.data.db.ExerciseType,
        primaryMuscle: com.gymtracker.app.data.db.Muscle,
        secondaryMuscles: List<com.gymtracker.app.data.db.Muscle>,
        calorieTier: com.gymtracker.app.data.db.CalorieTier
    ) -> Unit,
    onArchiveCustomExercise: (Long) -> Unit
) {
    val showGrid = state.selectedCategory == null && state.searchQuery.isBlank()
    var showCreateCustomExDialog by rememberSaveable { mutableStateOf(false) }
    var editingCustomEx by remember { mutableStateOf<com.gymtracker.app.data.db.ExerciseEntity?>(null) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            OutlinedTextField(
                value = state.searchQuery,
                onValueChange = onQueryChange,
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                trailingIcon = {
                    if (state.searchQuery.isNotBlank()) {
                        IconButton(onClick = { onQueryChange("") }) {
                            Icon(Icons.Default.Close, contentDescription = null)
                        }
                    }
                },
                placeholder = { Text(stringResource(R.string.gym_search_exercises)) },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            )
        }

        // Mode switcher: Body Grid | All List + Custom Exercise creator
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                FilterChip(
                    selected = showGrid,
                    onClick = {
                        onQueryChange("")
                        onSelectCategory(null)
                    },
                    label = { Text(stringResource(R.string.exercises_grid_mode)) }
                )
                FilterChip(
                    selected = !showGrid,
                    onClick = {
                        if (state.selectedCategory == null) onSelectCategory(MuscleCategoryGroup.ALL)
                    },
                    label = { Text(stringResource(R.string.exercises_list_mode)) }
                )
                state.selectedCategory?.takeIf { it != MuscleCategoryGroup.ALL }?.let { cat ->
                    FilterChip(
                        selected = true,
                        onClick = { onSelectCategory(null) },
                        trailingIcon = { Icon(Icons.Default.Close, contentDescription = null, modifier = Modifier.size(16.dp)) },
                        label = { Text(stringResource(cat.labelRes)) }
                    )
                }
                AssistChip(
                    onClick = { showCreateCustomExDialog = true },
                    leadingIcon = {
                        Icon(
                            Icons.Default.Add,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                    },
                    label = { Text(stringResource(R.string.gym_add_custom_exercise), maxLines = 1) }
                )
            }
        }

        if (showGrid) {
            if (state.big3.benchKg != null || state.big3.squatKg != null || state.big3.deadliftKg != null) {
                item {
                    ObsidianCard(
                        highlightedBorder = GoldPr.copy(alpha = 0.55f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Default.EmojiEvents, contentDescription = null, tint = GoldPr)
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = stringResource(R.string.gym_big3_title),
                                    style = MaterialTheme.typography.titleMedium,
                                    modifier = Modifier.weight(1f)
                                )
                                state.big3.totalKg?.let { tot ->
                                    Text(
                                        text = "${tot.roundToInt()} ${stringResource(R.string.unit_kg)}",
                                        style = MaterialTheme.typography.titleLarge,
                                        color = GoldPr,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("Bench: ${state.big3.benchKg?.roundToInt() ?: "—"} ${stringResource(R.string.unit_kg)}", style = MaterialTheme.typography.bodyMedium)
                                Text("Squat: ${state.big3.squatKg?.roundToInt() ?: "—"} ${stringResource(R.string.unit_kg)}", style = MaterialTheme.typography.bodyMedium)
                                Text("Deadlift: ${state.big3.deadliftKg?.roundToInt() ?: "—"} ${stringResource(R.string.unit_kg)}", style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                    }
                }
            }

            // 3x4 Circular Muscle Group Grid matching Jefit 110907
            val rows = MuscleCategoryGroup.entries.chunked(3)
            items(rows) { rowCats ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    rowCats.forEach { cat ->
                        MuscleCategoryCircle(
                            category = cat,
                            selected = false,
                            onClick = { onSelectCategory(cat) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        } else {
            item {
                Text(
                    text = stringResource(R.string.exercises_found_count, state.exercises.size),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            items(state.exercises, key = { it.exercise.id }) { item ->
                ObsidianCard(
                    onClick = { onOpenExercise(item.exercise.id) },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        MiniBodyMap(
                            muscleIntensity = muscleIntensityForExercise(item.exercise),
                            modifier = Modifier.size(50.dp)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = item.exercise.localizedName(isUk),
                                style = MaterialTheme.typography.titleMedium,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${stringResource(item.exercise.primaryMuscle.labelRes())} • ${
                                    pluralStringResource(R.plurals.workouts_count, item.usageCount, item.usageCount)
                                }",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        item.bestE1rmKg?.let { e1 ->
                            Column(horizontalAlignment = Alignment.End) {
                                Text(
                                    text = "${e1.roundToInt()} ${stringResource(R.string.unit_kg)}",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = ElectricBlue,
                                    fontWeight = FontWeight.Bold
                                )
                                Text("e1RM", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                        if (item.exercise.slug.startsWith("custom-")) {
                            IconButton(onClick = { editingCustomEx = item.exercise }) {
                                Icon(
                                    Icons.Default.Edit,
                                    contentDescription = stringResource(R.string.gym_edit_custom_ex_title),
                                    tint = ElectricBlue,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showCreateCustomExDialog) {
        CreateCustomExerciseDialog(
            isUk = isUk,
            onCreate = { nameEn, nameUk, type, primary, secondary, tier ->
                onCreateCustomExercise(nameEn, nameUk, type, primary, secondary, tier)
                showCreateCustomExDialog = false
            },
            onDismiss = { showCreateCustomExDialog = false }
        )
    }

    editingCustomEx?.let { customEx ->
        CreateCustomExerciseDialog(
            isUk = isUk,
            initialExercise = customEx,
            onCreate = { nameEn, nameUk, type, primary, secondary, tier ->
                onUpdateCustomExercise(customEx.id, nameEn, nameUk, type, primary, secondary, tier)
                editingCustomEx = null
            },
            onArchive = {
                onArchiveCustomExercise(customEx.id)
                editingCustomEx = null
            },
            onDismiss = { editingCustomEx = null }
        )
    }
}

@Composable
private fun ProgressTab(
    state: GymUiState,
    isUk: Boolean,
    onToggleExternal: (Boolean) -> Unit,
    onRefreshPending: () -> Unit,
    onOpenWorkout: (Long) -> Unit,
    onOpenRecovery: () -> Unit,
    onSaveGoal: (ExerciseEntity, ExerciseGoalConfig) -> Unit,
    onRemoveGoal: (ExerciseEntity) -> Unit
) {
    var displayedMonth by remember { mutableStateOf(YearMonth.now()) }
    var showGoalSheet by rememberSaveable { mutableStateOf(false) }
    var editingGoalExerciseId by rememberSaveable { mutableStateOf<Long?>(null) }
    val kpi = state.weeklyKpis

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (state.isRefreshingPending) {
            item { LinearProgressIndicator(modifier = Modifier.fillMaxWidth()) }
        }

        // Jefit-Style "My Goals" Hero Section (Single Home for visual training goals)
        item {
            MyGoalsHeroSection(
                goals = state.goalCards,
                isUk = isUk,
                onAddGoal = {
                    editingGoalExerciseId = null
                    showGoalSheet = true
                },
                onEditGoal = { card ->
                    editingGoalExerciseId = card.exercise.id
                    showGoalSheet = true
                }
            )
        }

        // 2-column Weekly KPI Cards (Jefit 110950)
        item {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                ObsidianCard(modifier = Modifier.weight(1f)) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(stringResource(R.string.progress_volume_week), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = "${kpi.volumeKg.roundToInt()} ${stringResource(R.string.unit_kg)}",
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold
                            )
                            kpi.volumeDeltaPercent?.let { d ->
                                val txt = if (d >= 0) "↗ $d%" else "↘ ${-d}%"
                                Text(txt, color = if (d >= 0) EmeraldRest else CoralEnergy, style = MaterialTheme.typography.labelMedium)
                            }
                        }
                        Text(stringResource(R.string.progress_this_week), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                ObsidianCard(modifier = Modifier.weight(1f)) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(stringResource(R.string.progress_time_week), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = "${kpi.workoutMinutes} ${stringResource(R.string.unit_min)}",
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold
                            )
                            kpi.timeDeltaPercent?.let { d ->
                                val txt = if (d >= 0) "↗ $d%" else "↘ ${-d}%"
                                Text(txt, color = if (d >= 0) EmeraldRest else CoralEnergy, style = MaterialTheme.typography.labelMedium)
                            }
                        }
                        Text(stringResource(R.string.progress_this_week), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }

        // Muscle Recovery Banner Card
        state.recovery?.let { rec ->
            item {
                val badgeColor = when {
                    rec.overallReadinessPercent >= 85 -> EmeraldRest
                    rec.overallReadinessPercent >= 60 -> GoldPr
                    else -> CoralEnergy
                }
                val recovering = rec.items.filter { it.recoveryPercent < 100 }.sortedBy { it.recoveryPercent }
                ObsidianCard(onClick = onOpenRecovery, modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        BodyMapCanvas(
                            muscleIntensity = rec.muscleFatigueMap,
                            showBack = true,
                            mode = BodyMapMode.RECOVERY,
                            injuredMuscles = rec.injuredMuscleSet,
                            modifier = Modifier.size(width = 88.dp, height = 78.dp)
                        )
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(stringResource(R.string.recovery_title), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                                Surface(shape = RoundedCornerShape(10.dp), color = badgeColor.copy(alpha = 0.16f)) {
                                    Text(
                                        text = "${rec.overallReadinessPercent}%",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = badgeColor,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                    )
                                }
                                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            val statusSummary = if (recovering.isEmpty()) {
                                stringResource(R.string.recovery_all_fresh)
                            } else {
                                recovering.take(2).map {
                                    "${stringResource(it.group.recGroupLabelRes())} ${it.recoveryPercent}%"
                                }.joinToString(" • ")
                            }
                            Text(
                                text = statusSummary,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }

        // Compact 7-day strip + collapsible Monthly Calendar toggle
        item {
            var calendarExpanded by rememberSaveable { mutableStateOf(false) }
            var dayPickerWorkouts by remember { mutableStateOf<List<WorkoutFull>?>(null) }
            val today = LocalDate.now()
            val last7Days = (6 downTo 0).map { today.minusDays(it.toLong()) }
            val locale = Locale.getDefault()

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                ObsidianCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "${pluralStringResource(R.plurals.workouts_count, kpi.totalSessions, kpi.totalSessions)} • ${kpi.currentWeekStreak}w",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(onClick = { calendarExpanded = !calendarExpanded }) {
                                Icon(
                                    imageVector = Icons.Default.CalendarMonth,
                                    contentDescription = stringResource(R.string.gym_calendar_toggle_cd),
                                    tint = if (calendarExpanded) ElectricBlue else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            last7Days.forEach { d ->
                                val dayWorkouts = state.workoutsByDate[d].orEmpty()
                                val hasW = dayWorkouts.isNotEmpty()
                                val isToday = d == today
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(8.dp))
                                        .clickable(enabled = hasW) {
                                            if (dayWorkouts.size == 1) {
                                                onOpenWorkout(dayWorkouts.first().workout.id)
                                            } else if (dayWorkouts.size > 1) {
                                                dayPickerWorkouts = dayWorkouts
                                            }
                                        }
                                        .padding(vertical = 4.dp)
                                ) {
                                    Text(
                                        text = d.dayOfWeek.getDisplayName(TextStyle.NARROW, locale).uppercase(),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Box(
                                        modifier = Modifier
                                            .size(28.dp)
                                            .clip(CircleShape)
                                            .background(if (hasW) ElectricBlue else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f))
                                            .then(
                                                if (isToday && !hasW) Modifier.border(1.dp, ElectricBlue, CircleShape) else Modifier
                                            ),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = d.dayOfMonth.toString(),
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = if (hasW || isToday) FontWeight.Bold else FontWeight.Normal,
                                            color = if (hasW) Color.White else MaterialTheme.colorScheme.onSurface
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                AnimatedVisibility(visible = calendarExpanded) {
                    MonthlyWorkoutCalendarCard(
                        yearMonth = displayedMonth,
                        workoutsByDate = state.workoutsByDate,
                        totalSessions = kpi.totalSessions,
                        streakWeeks = kpi.currentWeekStreak,
                        onPrevMonth = { displayedMonth = displayedMonth.minusMonths(1) },
                        onNextMonth = { displayedMonth = displayedMonth.plusMonths(1) },
                        onTapWorkoutDay = { workoutsOnDay ->
                            if (workoutsOnDay.size == 1) {
                                onOpenWorkout(workoutsOnDay.first().workout.id)
                            } else if (workoutsOnDay.size > 1) {
                                dayPickerWorkouts = workoutsOnDay
                            }
                        }
                    )
                }
            }

            dayPickerWorkouts?.let { list ->
                val dateLabel = list.firstOrNull()?.workout?.startedAt?.let { formatInstantShort(it) }.orEmpty()
                AlertDialog(
                    onDismissRequest = { dayPickerWorkouts = null },
                    title = { Text(stringResource(R.string.gym_pick_workout_title, dateLabel)) },
                    text = {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            list.forEach { wf ->
                                ObsidianCard(
                                    onClick = {
                                        dayPickerWorkouts = null
                                        onOpenWorkout(wf.workout.id)
                                    },
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(modifier = Modifier.padding(12.dp)) {
                                        Text(
                                            text = wf.workout.title ?: stringResource(R.string.active_workout_title),
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                        wf.metrics?.let { m ->
                                            Text(
                                                text = "${formatDurationMinSec(m.durationSec)} • ${m.volumeKg.roundToInt()} ${stringResource(R.string.unit_kg)}",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    },
                    confirmButton = {
                        TextButton(onClick = { dayPickerWorkouts = null }) {
                            Text(stringResource(R.string.action_close))
                        }
                    }
                )
            }
        }

        // Filter row + refresh
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                FilterChip(
                    selected = state.showExternalCardio,
                    onClick = { onToggleExternal(!state.showExternalCardio) },
                    label = { Text(stringResource(R.string.gym_include_external), maxLines = 1) }
                )
                Spacer(Modifier.weight(1f))
                OutlinedButton(
                    onClick = onRefreshPending,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(stringResource(R.string.action_refresh), maxLines = 1)
                }
            }
        }

        items(
            items = state.historyItems,
            key = { item ->
                when (item) {
                    is HistoryListItem.MonthHeader -> "m_${item.yearMonth}"
                    is HistoryListItem.BreakSeparator -> "b_${item.days}_${item.hashCode()}"
                    is HistoryListItem.WorkoutRow -> "w_${item.workout.workout.id}"
                }
            }
        ) { item ->
            when (item) {
                is HistoryListItem.MonthHeader -> {
                    val fmt = DateTimeFormatter.ofPattern("LLLL yyyy")
                    Text(
                        text = item.yearMonth.format(fmt).replaceFirstChar { it.uppercase() },
                        style = MaterialTheme.typography.titleMedium,
                        color = ElectricBlue,
                        modifier = Modifier.padding(top = 6.dp)
                    )
                }
                is HistoryListItem.BreakSeparator -> {
                    ObsidianCard(
                        containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        val monthsLabel = pluralStringResource(R.plurals.months_count, item.months, item.months)
                        Text(
                            text = stringResource(R.string.gym_break_badge, monthsLabel, item.days),
                            style = MaterialTheme.typography.labelMedium,
                            color = GoldPr,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                        )
                    }
                }
                is HistoryListItem.WorkoutRow -> {
                    val wf = item.workout
                    val w = wf.workout
                    ObsidianCard(
                        onClick = { onOpenWorkout(w.id) },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = w.title ?: wf.exercises.firstOrNull()?.exercise?.localizedName(isUk)
                                    ?: stringResource(R.string.active_workout_title),
                                    style = MaterialTheme.typography.titleMedium,
                                    modifier = Modifier.weight(1f)
                                )
                                Text(
                                    text = if (w.excludedFromStats) stringResource(R.string.gym_external_tag)
                                    else stringResource(w.hcStatus.labelRes()),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (w.excludedFromStats) MaterialTheme.colorScheme.onSurfaceVariant else EmeraldRest
                                )
                            }
                            Text(
                                text = formatInstantShort(w.startedAt),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            val m = wf.metrics
                            if (m != null) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(formatDurationMinSec(m.durationSec))
                                    Text("${m.volumeKg.roundToInt()} ${stringResource(R.string.unit_kg)}")
                                    Text(
                                        "${m.kcalSmartTotal.roundToInt()} ${stringResource(R.string.unit_kcal)}",
                                        color = CoralEnergy
                                    )
                                    Text(m.avgHr?.let { "♥ $it" } ?: "—")
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showGoalSheet) {
        val editEx = editingGoalExerciseId?.let { id -> state.allCatalogExercises.firstOrNull { it.id == id } }
        val editCfg = editEx?.let { state.goalConfigsBySlug[it.slug] }
        GoalEditorBottomSheet(
            allExercises = state.allCatalogExercises,
            bestE1rmByExerciseId = state.bestE1rmByExerciseId,
            maxWeightByExerciseId = state.maxWeightByExerciseId,
            existingConfigs = state.goalConfigsBySlug,
            initialExercise = editEx,
            initialConfig = editCfg,
            lockExercisePicker = false,
            isUk = isUk,
            onDismiss = { showGoalSheet = false },
            onSave = { ex, cfg ->
                onSaveGoal(ex, cfg)
                showGoalSheet = false
            },
            onRemove = { ex ->
                onRemoveGoal(ex)
                showGoalSheet = false
            }
        )
    }
}

@Composable
private fun MonthlyWorkoutCalendarCard(
    yearMonth: YearMonth,
    workoutsByDate: Map<LocalDate, List<WorkoutFull>>,
    totalSessions: Int,
    streakWeeks: Int,
    onPrevMonth: () -> Unit,
    onNextMonth: () -> Unit,
    onTapWorkoutDay: (List<WorkoutFull>) -> Unit
) {
    val today = LocalDate.now()
    val locale = Locale.getDefault()
    val monthTitle = yearMonth.format(DateTimeFormatter.ofPattern("LLLL yyyy", locale))
        .replaceFirstChar { it.uppercase(locale) }

    val daysInMonth = yearMonth.lengthOfMonth()
    // Monday-first grid (1..7)
    val firstDayOffset = (yearMonth.atDay(1).dayOfWeek.value - 1)
    val cells = buildList<LocalDate?> {
        repeat(firstDayOffset) { add(null) }
        for (d in 1..daysInMonth) add(yearMonth.atDay(d))
        while (size % 7 != 0) add(null)
    }

    ObsidianCard(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(monthTitle, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                IconButton(onClick = onPrevMonth) {
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = null)
                }
                IconButton(onClick = onNextMonth) {
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null)
                }
            }

            // Weekday headers Mon..Sun
            Row(modifier = Modifier.fillMaxWidth()) {
                DayOfWeek.entries.forEach { dow ->
                    Text(
                        text = dow.getDisplayName(TextStyle.NARROW, locale).uppercase(),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            cells.chunked(7).forEach { week ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    week.forEach { date ->
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(40.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            if (date != null) {
                                val dayWorkouts = workoutsByDate[date].orEmpty()
                                val hasWorkout = dayWorkouts.isNotEmpty()
                                val isToday = date == today
                                Box(
                                    modifier = Modifier
                                        .size(34.dp)
                                        .clip(CircleShape)
                                        .background(if (hasWorkout) ElectricBlue else CardElevated)
                                        .then(
                                            if (isToday && !hasWorkout) Modifier.border(1.5.dp, ElectricBlue, CircleShape)
                                            else Modifier
                                        )
                                        .clickable(enabled = hasWorkout) { onTapWorkoutDay(dayWorkouts) },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = date.dayOfMonth.toString(),
                                        fontSize = 13.sp,
                                        fontWeight = if (hasWorkout || isToday) FontWeight.Bold else FontWeight.Normal,
                                        color = if (hasWorkout) Color.White else MaterialTheme.colorScheme.onBackground
                                    )
                                }
                            }
                        }
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text("$totalSessions", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Text(stringResource(R.string.progress_total_sessions), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(Icons.Default.LocalFireDepartment, contentDescription = null, tint = GoldPr)
                    Column {
                        Text(
                            text = stringResource(R.string.progress_streak_weeks, streakWeeks),
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold
                        )
                        Text(stringResource(R.string.progress_current_streak), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}
