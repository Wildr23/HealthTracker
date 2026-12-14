package com.gymtracker.app.ui.workout

import android.app.Activity
import android.view.WindowManager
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.FormatListBulleted
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Calculate
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Percent
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gymtracker.app.R
import com.gymtracker.app.data.db.BodyPainLogEntity
import com.gymtracker.app.data.db.BodyZone
import com.gymtracker.app.data.db.ExerciseEntity
import com.gymtracker.app.data.db.ExerciseType
import com.gymtracker.app.data.db.SetType
import com.gymtracker.app.data.db.WorkoutExerciseWithSets
import com.gymtracker.app.data.db.WorkoutSetEntity
import com.gymtracker.app.domain.EffectiveLoadCalculator
import com.gymtracker.app.domain.ExerciseGoalProgress
import com.gymtracker.app.domain.PrEngine
import com.gymtracker.app.ui.gym.goals.ActiveExerciseGoalPill
import com.gymtracker.app.domain.SupersetEngine
import com.gymtracker.app.ui.common.formatDurationMinSec
import com.gymtracker.app.ui.common.isUkrainianLocale
import com.gymtracker.app.ui.common.labelRes
import com.gymtracker.app.ui.common.GuardedModalBottomSheet
import com.gymtracker.app.ui.common.localizedName
import com.gymtracker.app.ui.components.MiniBodyMap
import com.gymtracker.app.ui.components.muscleIntensityForExercise
import com.gymtracker.app.ui.theme.CardElevated
import com.gymtracker.app.ui.theme.CardSurface
import com.gymtracker.app.ui.theme.CoralEnergy
import com.gymtracker.app.ui.theme.ElectricBlue
import com.gymtracker.app.ui.theme.EmeraldRest
import com.gymtracker.app.ui.theme.GoldPr
import com.gymtracker.app.ui.theme.ObsidianBg
import com.gymtracker.app.ui.theme.ObsidianCard
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ActiveWorkoutScreen(
    onNavigateBack: () -> Unit,
    onWorkoutFinished: (Long) -> Unit,
    onOpenExerciseDetail: (Long) -> Unit,
    viewModel: ActiveWorkoutViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val isUk = isUkrainianLocale()
    val view = LocalView.current
    val scope = rememberCoroutineScope()

    DisposableEffect(state.keepScreenAwake) {
        val window = (view.context as? Activity)?.window
        if (state.keepScreenAwake) {
            window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
        onDispose { window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
    }

    var showFinishDialog by rememberSaveable { mutableStateOf(false) }
    var showDiscardDialog by rememberSaveable { mutableStateOf(false) }
    var showAddExerciseDialog by rememberSaveable { mutableStateOf(false) }
    var showExerciseListSheet by rememberSaveable { mutableStateOf(false) }
    var pendingRemoveWorkoutExId by rememberSaveable { mutableStateOf<Long?>(null) }
    var editingSetExerciseId by rememberSaveable { mutableStateOf<Long?>(null) }
    var editingSetId by rememberSaveable { mutableStateOf<Long?>(null) }
    var editingNoteWorkoutExId by rememberSaveable { mutableStateOf<Long?>(null) }

    val wf = state.workoutFull
    val orderedExercises = remember(wf) {
        wf?.exercises?.sortedBy { it.workoutExercise.orderIndex }.orEmpty()
    }
    val completedVolume = remember(orderedExercises, state.userBodyWeightKg) {
        orderedExercises.sumOf { ex ->
            ex.sets.filter { it.completedAt != null && it.setType != SetType.WARMUP }
                .sumOf {
                    EffectiveLoadCalculator.effectiveWeightKg(
                        ex.exercise.type,
                        it.weightKg,
                        state.userBodyWeightKg
                    ) * (it.reps ?: 0)
                }
        }
    }

    val pagerState = rememberPagerState(pageCount = { orderedExercises.size.coerceAtLeast(1) })
    val latestOrderedExercises by rememberUpdatedState(orderedExercises)
    LaunchedEffect(viewModel.workoutId, isUk) {
        viewModel.loadAiWorkoutPlan(isUk = isUk, forceRefresh = false)
    }
    LaunchedEffect(Unit) {
        viewModel.autoScrollToPage.collect { targetPage ->
            if (targetPage !in latestOrderedExercises.indices) {
                kotlinx.coroutines.delay(50L)
            }
            val list = latestOrderedExercises
            if (targetPage in list.indices && targetPage != pagerState.currentPage) {
                pagerState.animateScrollToPage(targetPage)
            }
        }
    }
    val currentExercise = orderedExercises.getOrNull(pagerState.currentPage)

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.action_back))
                    }
                },
                title = {
                    Column {
                        Text(
                            text = wf?.workout?.title ?: stringResource(R.string.active_workout_title),
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "${formatDurationMinSec(state.elapsedSec)} • ${completedVolume.roundToInt()} ${stringResource(R.string.unit_kg)}",
                            style = MaterialTheme.typography.labelMedium,
                            color = ElectricBlue
                        )
                    }
                },
                actions = {
                    IconButton(onClick = { viewModel.togglePreWorkout(!(wf?.workout?.tookPreWorkout ?: false)) }) {
                        Icon(
                            Icons.Default.Bolt,
                            contentDescription = stringResource(R.string.today_preworkout_toggle),
                            tint = if (wf?.workout?.tookPreWorkout == true) GoldPr else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    IconButton(onClick = { showExerciseListSheet = true }) {
                        Icon(Icons.AutoMirrored.Filled.FormatListBulleted, contentDescription = stringResource(R.string.active_all_exercises))
                    }
                    var showOverflowMenu by remember { mutableStateOf(false) }
                    Box {
                        IconButton(onClick = { showOverflowMenu = true }) {
                            Icon(Icons.Default.MoreVert, contentDescription = stringResource(R.string.active_menu_cd))
                        }
                        DropdownMenu(
                            expanded = showOverflowMenu,
                            onDismissRequest = { showOverflowMenu = false }
                        ) {
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = if (state.keepScreenAwake) {
                                            "✓ ${stringResource(R.string.keep_screen_awake)}"
                                        } else {
                                            stringResource(R.string.keep_screen_awake)
                                        }
                                    )
                                },
                                onClick = {
                                    viewModel.setKeepScreenAwake(!state.keepScreenAwake)
                                    showOverflowMenu = false
                                }
                            )
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = stringResource(R.string.workout_discard),
                                        color = MaterialTheme.colorScheme.error
                                    )
                                },
                                onClick = {
                                    showOverflowMenu = false
                                    showDiscardDialog = true
                                }
                            )
                        }
                    }
                    Button(
                        onClick = { showFinishDialog = true },
                        shape = RoundedCornerShape(20.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        modifier = Modifier.padding(end = 6.dp)
                    ) {
                        Text(stringResource(R.string.action_finish), maxLines = 1)
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            // Segmented Exercise Progress Bar (Jefit style)
            if (orderedExercises.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    orderedExercises.forEachIndexed { idx, ex ->
                        val allSetsDone = ex.sets.isNotEmpty() && ex.sets.all { it.completedAt != null }
                        val isCurrent = idx == pagerState.currentPage
                        val segColor = when {
                            isCurrent -> ElectricBlue
                            allSetsDone -> EmeraldRest
                            else -> MaterialTheme.colorScheme.surfaceVariant
                        }
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .clickable { scope.launch { pagerState.animateScrollToPage(idx) } },
                            contentAlignment = Alignment.Center
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(6.dp)
                                    .clip(RoundedCornerShape(3.dp))
                                    .background(segColor)
                            )
                        }
                    }
                }
            }

            // Live PR Banner
            if (state.livePrHits.isNotEmpty()) {
                val topHit = state.livePrHits.first()
                ObsidianCard(
                    highlightedBorder = GoldPr,
                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                    onClick = { viewModel.dismissLivePrBanner() },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Default.EmojiEvents, contentDescription = null, tint = GoldPr)
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = stringResource(
                                R.string.workout_live_pr_banner,
                                "${stringResource(topHit.type.labelRes())}: ${PrEngine.formatKg(topHit.newValue)}"
                            ),
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }

            // Main Content: Loading state before DB hydration, else 1 Exercise Per Page (HorizontalPager)
            if (wf == null) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator()
                }
            } else if (orderedExercises.isEmpty()) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Button(
                        onClick = { showAddExerciseDialog = true },
                        shape = RoundedCornerShape(24.dp),
                        modifier = Modifier.height(52.dp)
                    ) {
                        Icon(Icons.Default.Add, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.workout_add_exercise), style = MaterialTheme.typography.titleMedium)
                    }
                }
            } else {
                HorizontalPager(
                    state = pagerState,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                ) { pageIdx ->
                    val exItem = orderedExercises.getOrNull(pageIdx) ?: return@HorizontalPager
                    val ssGroup = exItem.workoutExercise.supersetGroup
                    val groupIndices = if (ssGroup != null) {
                        orderedExercises.indices.filter { orderedExercises[it].workoutExercise.supersetGroup == ssGroup }
                    } else emptyList()
                    val ssPos = groupIndices.indexOf(pageIdx)
                    val partnerIdx = if (groupIndices.size >= 2 && ssPos >= 0) {
                        groupIndices[(ssPos + 1) % groupIndices.size]
                    } else null
                    val partnerName = partnerIdx?.let { orderedExercises[it].exercise.localizedName(isUk) }

                    val aiTargetForEx = state.aiPlan?.targets?.firstOrNull { it.exerciseId == exItem.exercise.id }
                    val aiMoodTag = state.aiPlan?.effectiveMood

                    ExercisePagerPage(
                        item = exItem,
                        isUk = isUk,
                        userBodyWeightKg = state.userBodyWeightKg,
                        bestE1rmKg = state.exerciseBestE1rmMap[exItem.exercise.id],
                        goalProgress = state.exerciseGoalProgressMap[exItem.exercise.id],
                        restSec = state.exerciseRestSecMap[exItem.exercise.id] ?: state.defaultRestSec,
                        painWarnings = state.painWarningsByExerciseId[exItem.exercise.id].orEmpty(),
                        activeIllnessTitle = state.activeIllnessTitle,
                        aiTarget = aiTargetForEx,
                        aiPhaseLabel = state.aiPlan?.phaseLabel,
                        aiMoodTag = aiMoodTag,
                        aiUsedGemini = state.aiPlan?.usedAi == true,
                        onApplyAiTarget = aiTargetForEx?.let { tgt ->
                            { viewModel.applyAiTargetToExercise(exItem.workoutExercise.id, tgt) }
                        },
                        onSwapAiAlternative = aiTargetForEx?.suggestedSwapExerciseId?.let { swapId ->
                            { viewModel.swapExerciseWithAlternative(exItem.workoutExercise.id, swapId, isUk) }
                        },
                        onOpenTechnique = {
                            viewModel.openTechniqueSheet(exItem.exercise.id, exItem.exercise.localizedName(isUk), isUk)
                        },
                        supersetPosInGroup = if (groupIndices.size >= 2 && ssPos >= 0) ssPos + 1 else null,
                        supersetGroupSize = if (groupIndices.size >= 2) groupIndices.size else null,
                        supersetPartnerName = partnerName,
                        onJumpToSupersetPartner = partnerIdx?.let { pIdx ->
                            { scope.launch { pagerState.animateScrollToPage(pIdx) } }
                        },
                        onChangeRestSec = { sec -> viewModel.setExerciseRestSeconds(exItem.exercise.id, sec) },
                        onOpenDetail = { onOpenExerciseDetail(exItem.exercise.id) },
                        onOpenPlates = { w -> viewModel.showPlateCalculator(w) },
                        onOpenRepMax = { w, r ->
                            viewModel.showRepMaxTable(
                                exerciseType = exItem.exercise.type,
                                weightKg = w,
                                reps = r,
                                fallbackE1rm = state.exerciseBestE1rmMap[exItem.exercise.id]
                            )
                        },
                        onEditNote = { editingNoteWorkoutExId = exItem.workoutExercise.id },
                        onTapSetValues = { set ->
                            editingSetExerciseId = exItem.workoutExercise.id
                            editingSetId = set.id
                        },
                        onToggleSetDone = { set ->
                            viewModel.toggleSetDone(
                                workoutExerciseId = exItem.workoutExercise.id,
                                exerciseId = exItem.exercise.id,
                                set = set,
                                weightKg = set.weightKg,
                                reps = set.reps,
                                rpe = set.rpe,
                                setType = set.setType
                            )
                        },
                        onUpdateRpe = { set, rpeVal ->
                            viewModel.updateSetDraft(set, set.weightKg, set.reps, set.setType, rpeVal)
                        },
                        onUpdateCardio = { set, durSec, distKm, cal ->
                            viewModel.updateCardioSet(set, durSec, distKm, cal)
                        },
                        onAddSet = { viewModel.addSet(exItem.workoutExercise.id) },
                        onRemoveLastSet = { viewModel.removeLastSet(exItem.sets) }
                    )
                }
            }

            // Bottom Pinned Thumb Zone: Giant Emerald Rest Banner OR Next Exercise CTA
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.background)
            ) {
                if (state.restRemainingSec > 0) {
                    Surface(
                        color = EmeraldRest,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 18.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            TextButton(onClick = { viewModel.adjustRest(-15) }) {
                                Text("-15s", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                            }
                            Row(
                                verticalAlignment = Alignment.Bottom,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = formatDurationMinSec(state.restRemainingSec),
                                    color = Color.White,
                                    fontSize = 40.sp,
                                    fontWeight = FontWeight.ExtraBold
                                )
                                Text(
                                    text = stringResource(R.string.active_rest_banner_label),
                                    color = Color.White.copy(alpha = 0.9f),
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.Medium,
                                    modifier = Modifier.padding(bottom = 6.dp)
                                )
                            }
                            TextButton(onClick = { viewModel.adjustRest(15) }) {
                                Text("+15s", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val hasNote = !currentExercise?.workoutExercise?.note.isNullOrBlank()
                    Surface(
                        onClick = { currentExercise?.let { editingNoteWorkoutExId = it.workoutExercise.id } },
                        shape = RoundedCornerShape(14.dp),
                        color = CardSurface,
                        modifier = Modifier.size(50.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            BadgedBox(
                                badge = {
                                    if (hasNote) {
                                        Badge(containerColor = ElectricBlue) { Text("1") }
                                    }
                                }
                            ) {
                                Icon(Icons.Default.EditNote, contentDescription = null)
                            }
                        }
                    }

                    Surface(
                        onClick = { showAddExerciseDialog = true },
                        shape = RoundedCornerShape(14.dp),
                        color = CardSurface,
                        modifier = Modifier.size(50.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(Icons.Default.Add, contentDescription = stringResource(R.string.workout_add_exercise))
                        }
                    }

                    if (state.restRemainingSec > 0) {
                        Button(
                            onClick = { viewModel.skipRest() },
                            shape = RoundedCornerShape(26.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = CardSurface,
                                contentColor = ElectricBlue
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .height(50.dp)
                        ) {
                            Text(
                                text = stringResource(R.string.active_skip_rest),
                                fontWeight = FontWeight.Bold,
                                maxLines = 1
                            )
                        }
                    } else {
                        val currentSetsSorted = currentExercise?.sets
                            ?.filter { it.deletedAt == null }
                            ?.sortedBy { it.setIndex }
                            .orEmpty()
                        val nextPendingSet = currentSetsSorted.firstOrNull { it.completedAt == null }
                        val nextPendingSetNum = nextPendingSet?.let { currentSetsSorted.indexOf(it) + 1 }
                        val nextIncompleteExIdx = SupersetEngine.findNextIncompleteExerciseIndex(
                            orderedExercises = orderedExercises,
                            currentIndex = pagerState.currentPage
                        )
                        val allDone = orderedExercises.isNotEmpty() && nextPendingSet == null && nextIncompleteExIdx == null

                        Button(
                            onClick = {
                                when {
                                    orderedExercises.isEmpty() -> showAddExerciseDialog = true
                                    nextPendingSet != null && currentExercise != null -> {
                                        viewModel.toggleSetDone(
                                            workoutExerciseId = currentExercise.workoutExercise.id,
                                            exerciseId = currentExercise.exercise.id,
                                            set = nextPendingSet,
                                            weightKg = nextPendingSet.weightKg,
                                            reps = nextPendingSet.reps,
                                            rpe = nextPendingSet.rpe,
                                            setType = nextPendingSet.setType
                                        )
                                    }
                                    nextIncompleteExIdx != null -> {
                                        scope.launch { pagerState.animateScrollToPage(nextIncompleteExIdx) }
                                    }
                                    else -> showFinishDialog = true
                                }
                            },
                            shape = RoundedCornerShape(26.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = when {
                                    nextPendingSet != null || allDone -> EmeraldRest
                                    else -> ElectricBlue
                                }
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .height(50.dp)
                        ) {
                            val ctaLabel = when {
                                orderedExercises.isEmpty() -> stringResource(R.string.workout_add_exercise)
                                nextPendingSetNum != null -> stringResource(R.string.active_log_set_cta, nextPendingSetNum)
                                nextIncompleteExIdx != null -> stringResource(R.string.active_next_exercise)
                                else -> stringResource(R.string.active_finish_workout_cta)
                            }
                            Text(
                                text = ctaLabel,
                                fontWeight = FontWeight.Bold,
                                style = MaterialTheme.typography.titleMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        if (orderedExercises.size > 1 && nextPendingSet != null) {
                            val jumpTarget = nextIncompleteExIdx
                                ?: ((pagerState.currentPage + 1) % orderedExercises.size)
                            Surface(
                                onClick = { scope.launch { pagerState.animateScrollToPage(jumpTarget) } },
                                shape = RoundedCornerShape(14.dp),
                                color = CardSurface,
                                modifier = Modifier.size(50.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                        contentDescription = stringResource(R.string.active_next_exercise),
                                        tint = ElectricBlue
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // Quick Set Editor Bottom Sheet (Kg / Reps / SetType / Steppers)
    val resolvedEditingSet = remember(orderedExercises, editingSetExerciseId, editingSetId) {
        val exId = editingSetExerciseId ?: return@remember null
        val sId = editingSetId ?: return@remember null
        val exItem = orderedExercises.firstOrNull { it.workoutExercise.id == exId } ?: return@remember null
        val set = exItem.sets.firstOrNull { it.id == sId } ?: return@remember null
        exItem to set
    }
    resolvedEditingSet?.let { (exItem, set) ->
        SetEditBottomSheet(
            setNumber = exItem.sets.sortedBy { it.setIndex }.indexOfFirst { it.id == set.id } + 1,
            exerciseName = exItem.exercise.localizedName(isUk),
            isBodyweight = exItem.exercise.type == ExerciseType.BODYWEIGHT,
            userBodyWeightKg = state.userBodyWeightKg,
            set = set,
            onSave = { w, r, st ->
                viewModel.updateSetDraft(set, w, r, st, set.rpe)
                editingSetExerciseId = null
                editingSetId = null
            },
            onSaveAndDone = { w, r, st ->
                viewModel.saveSetAndComplete(
                    workoutExerciseId = exItem.workoutExercise.id,
                    exerciseId = exItem.exercise.id,
                    set = set,
                    weightKg = w,
                    reps = r,
                    setType = st
                )
                editingSetExerciseId = null
                editingSetId = null
            },
            onOpenPlates = { w, r, st ->
                viewModel.updateSetDraft(set, w, r, st, set.rpe)
                editingSetExerciseId = null
                editingSetId = null
                viewModel.showPlateCalculator(w ?: 0.0)
            },
            onDelete = {
                viewModel.deleteSet(set.id)
                editingSetExerciseId = null
                editingSetId = null
            },
            onDismiss = {
                editingSetExerciseId = null
                editingSetId = null
            }
        )
    }

    // Exercise Note Dialog
    val resolvedEditingNote = remember(orderedExercises, editingNoteWorkoutExId) {
        val exId = editingNoteWorkoutExId ?: return@remember null
        orderedExercises.firstOrNull { it.workoutExercise.id == exId }
    }
    resolvedEditingNote?.let { target ->
        var noteDraft by rememberSaveable(target.workoutExercise.id) {
            mutableStateOf(target.workoutExercise.note.orEmpty())
        }
        AlertDialog(
            onDismissRequest = { editingNoteWorkoutExId = null },
            title = { Text(target.exercise.localizedName(isUk)) },
            text = {
                OutlinedTextField(
                    value = noteDraft,
                    onValueChange = { noteDraft = it },
                    placeholder = { Text(stringResource(R.string.workout_note_hint)) },
                    minLines = 2,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(onClick = {
                    viewModel.updateNote(target.workoutExercise.id, noteDraft)
                    editingNoteWorkoutExId = null
                }) { Text(stringResource(R.string.action_save)) }
            },
            dismissButton = {
                TextButton(onClick = { editingNoteWorkoutExId = null }) { Text(stringResource(R.string.action_cancel)) }
            }
        )
    }

    // All Exercises List Bottom Sheet (scrollable LazyColumn: jump, reorder, delete)
    if (showExerciseListSheet) {
        ModalBottomSheet(onDismissRequest = { showExerciseListSheet = false }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = stringResource(R.string.active_all_exercises),
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.fillMaxWidth()
                )
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(420.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(bottom = 24.dp)
                ) {
                    itemsIndexed(orderedExercises, key = { _, ex -> ex.workoutExercise.id }) { idx, ex ->
                        val doneCount = ex.sets.count { it.completedAt != null }
                        ObsidianCard(
                            highlightedBorder = if (idx == pagerState.currentPage) ElectricBlue else null,
                            onClick = {
                                showExerciseListSheet = false
                                scope.launch { pagerState.animateScrollToPage(idx) }
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                MiniBodyMap(
                                    muscleIntensity = muscleIntensityForExercise(ex.exercise),
                                    modifier = Modifier.size(44.dp)
                                )
                                Spacer(Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(ex.exercise.localizedName(isUk), fontWeight = FontWeight.SemiBold)
                                    Text(
                                        text = "$doneCount / ${ex.sets.size}",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = if (doneCount == ex.sets.size && ex.sets.isNotEmpty()) EmeraldRest else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                if (idx > 0) {
                                    IconButton(onClick = { viewModel.moveExercise(ex.workoutExercise.id, -1) }) {
                                        Icon(Icons.Default.ArrowUpward, contentDescription = null)
                                    }
                                }
                                if (idx < orderedExercises.lastIndex) {
                                    IconButton(onClick = { viewModel.moveExercise(ex.workoutExercise.id, 1) }) {
                                        Icon(Icons.Default.ArrowDownward, contentDescription = null)
                                    }
                                }
                                IconButton(onClick = {
                                    if (doneCount > 0) {
                                        pendingRemoveWorkoutExId = ex.workoutExercise.id
                                    } else {
                                        viewModel.removeExercise(ex.workoutExercise.id)
                                    }
                                }) {
                                    Icon(Icons.Default.Delete, contentDescription = stringResource(R.string.action_delete))
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    pendingRemoveWorkoutExId?.let { exId ->
        AlertDialog(
            onDismissRequest = { pendingRemoveWorkoutExId = null },
            title = { Text(stringResource(R.string.confirm_remove_active_exercise_title)) },
            text = { Text(stringResource(R.string.confirm_remove_active_exercise_body)) },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.removeExercise(exId)
                    pendingRemoveWorkoutExId = null
                }) {
                    Text(stringResource(R.string.action_delete), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingRemoveWorkoutExId = null }) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }

    if (showAddExerciseDialog) {
        AddExerciseDialog(
            exercises = state.allExercises,
            isUk = isUk,
            onSelect = { exId ->
                viewModel.addExercise(exId)
                showAddExerciseDialog = false
            },
            onDismiss = { showAddExerciseDialog = false }
        )
    }

    if (showFinishDialog) {
        val completedSetsCount = orderedExercises.sumOf { ex ->
            ex.sets.count { it.deletedAt == null && it.completedAt != null }
        }
        val totalSetsCount = orderedExercises.sumOf { ex ->
            ex.sets.count { it.deletedAt == null }
        }
        val completedExercisesCount = orderedExercises.count { ex ->
            ex.sets.any { it.deletedAt == null && it.completedAt != null }
        }
        val totalExercisesCount = orderedExercises.size

        if (completedSetsCount == 0) {
            AlertDialog(
                onDismissRequest = { showFinishDialog = false },
                title = { Text(stringResource(R.string.workout_finish_empty_title)) },
                text = { Text(stringResource(R.string.workout_finish_empty_body)) },
                confirmButton = {
                    Button(
                        onClick = {
                            showFinishDialog = false
                            viewModel.discardWorkout(onNavigateBack)
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                    ) { Text(stringResource(R.string.action_delete)) }
                },
                dismissButton = {
                    TextButton(onClick = { showFinishDialog = false }) { Text(stringResource(R.string.action_cancel)) }
                }
            )
        } else {
            val statsSummary = stringResource(
                R.string.workout_finish_stats_summary,
                completedExercisesCount,
                totalExercisesCount,
                completedSetsCount,
                totalSetsCount,
                completedVolume.roundToInt()
            )
            val bodyText = if (completedSetsCount < totalSetsCount) {
                "$statsSummary\n\n${stringResource(R.string.workout_finish_partial_note)}"
            } else {
                statsSummary
            }
            AlertDialog(
                onDismissRequest = { showFinishDialog = false },
                title = { Text(stringResource(R.string.workout_finish_confirm_title)) },
                text = { Text(bodyText) },
                confirmButton = {
                    Button(onClick = {
                        showFinishDialog = false
                        viewModel.finishWorkout(onWorkoutFinished)
                    }) { Text(stringResource(R.string.action_finish)) }
                },
                dismissButton = {
                    TextButton(onClick = { showFinishDialog = false }) { Text(stringResource(R.string.action_cancel)) }
                }
            )
        }
    }

    if (showDiscardDialog) {
        AlertDialog(
            onDismissRequest = { showDiscardDialog = false },
            title = { Text(stringResource(R.string.workout_discard)) },
            text = { Text(stringResource(R.string.workout_discard_confirm)) },
            confirmButton = {
                Button(
                    onClick = {
                        showDiscardDialog = false
                        viewModel.discardWorkout(onNavigateBack)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) { Text(stringResource(R.string.action_delete)) }
            },
            dismissButton = {
                TextButton(onClick = { showDiscardDialog = false }) { Text(stringResource(R.string.action_cancel)) }
            }
        )
    }

    state.plateBreakdown?.let { pb ->
        ModalBottomSheet(onDismissRequest = { viewModel.dismissPlateCalculator() }) {
            Column(
                modifier = Modifier.padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(stringResource(R.string.plate_calc_title), style = MaterialTheme.typography.titleLarge)
                Text(
                    text = stringResource(R.string.plate_achievable, PrEngine.formatKg(pb.achievableWeightKg)),
                    style = MaterialTheme.typography.titleMedium,
                    color = GoldPr
                )
                if (pb.platesPerSide.isEmpty()) {
                    Text(stringResource(R.string.plate_bar_only))
                } else {
                    Text(stringResource(R.string.plate_per_side), style = MaterialTheme.typography.labelMedium)
                    pb.platesPerSide.forEach { pc ->
                        Text("• ${pc.countPerSide} × ${PrEngine.formatKg(pc.weightKg)} ${stringResource(R.string.unit_kg)}")
                    }
                }
                Spacer(Modifier.height(16.dp))
            }
        }
    }

    if (state.repMaxRows.isNotEmpty()) {
        ModalBottomSheet(onDismissRequest = { viewModel.dismissRepMaxTable() }) {
            Column(
                modifier = Modifier.padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(stringResource(R.string.ex_detail_rep_max_title), style = MaterialTheme.typography.titleLarge)
                state.repMaxRows.forEach { row ->
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("${row.percent}%", fontWeight = FontWeight.Bold)
                        Text("~${row.estimatedMaxReps} ${stringResource(R.string.workout_reps_hint)}")
                        Text("${PrEngine.formatKg(row.targetWeightKg)} ${stringResource(R.string.unit_kg)}", color = ElectricBlue)
                    }
                }
                Spacer(Modifier.height(16.dp))
            }
        }
    }

    if (state.techniqueSheetExerciseId != null) {
        val techExId = state.techniqueSheetExerciseId!!
        val techTitle = state.techniqueSheetTitle.orEmpty()
        ModalBottomSheet(onDismissRequest = { viewModel.dismissTechniqueSheet() }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = techTitle.ifBlank { if (isUk) "Техніка виконання" else "Exercise Technique" },
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(
                        onClick = { viewModel.openTechniqueSheet(techExId, techTitle, isUk, forceRefresh = true) },
                        enabled = !state.isLoadingTechnique
                    ) {
                        Icon(Icons.Default.Refresh, contentDescription = null)
                    }
                }
                when {
                    state.isLoadingTechnique -> {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.padding(vertical = 12.dp)
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                            Text(if (isUk) "Генеруємо техніку (Gemini)..." else "Generating technique guide...")
                        }
                    }
                    state.techniqueError != null -> {
                        Text(
                            text = state.techniqueError!!,
                            color = CoralEnergy,
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                    state.techniqueGuide != null -> {
                        val g = state.techniqueGuide!!
                        if (g.setupSteps.isNotEmpty()) {
                            Text(if (isUk) "Вихідне положення" else "Setup", fontWeight = FontWeight.Bold, color = ElectricBlue)
                            g.setupSteps.forEach { Text("• $it", style = MaterialTheme.typography.bodyMedium) }
                        }
                        if (g.executionSteps.isNotEmpty()) {
                            Text(if (isUk) "Виконання" else "Execution", fontWeight = FontWeight.Bold, color = EmeraldRest)
                            g.executionSteps.forEachIndexed { idx, s -> Text("${idx + 1}. $s", style = MaterialTheme.typography.bodyMedium) }
                        }
                        if (g.breathingCue.isNotBlank()) {
                            Text(
                                text = (if (isUk) "Дихання: " else "Breathing: ") + g.breathingCue,
                                style = MaterialTheme.typography.bodyMedium,
                                color = GoldPr
                            )
                        }
                        if (g.commonMistakes.isNotEmpty()) {
                            Text(if (isUk) "Типові помилки" else "Common Mistakes", fontWeight = FontWeight.Bold, color = CoralEnergy)
                            g.commonMistakes.forEach { Text("• $it", style = MaterialTheme.typography.bodyMedium) }
                        }
                        g.painTip?.let { tip ->
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = GoldPr.copy(alpha = 0.14f),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = "⚠️ $tip",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = GoldPr,
                                    modifier = Modifier.padding(10.dp)
                                )
                            }
                        }
                    }
                }
                Spacer(Modifier.height(20.dp))
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ExercisePagerPage(
    item: WorkoutExerciseWithSets,
    isUk: Boolean,
    userBodyWeightKg: Double,
    bestE1rmKg: Double?,
    restSec: Int,
    onChangeRestSec: (Int) -> Unit,
    onOpenDetail: () -> Unit,
    onOpenPlates: (Double) -> Unit,
    onOpenRepMax: (Double?, Int?) -> Unit,
    onEditNote: () -> Unit,
    onTapSetValues: (WorkoutSetEntity) -> Unit,
    onToggleSetDone: (WorkoutSetEntity) -> Unit,
    onUpdateRpe: (WorkoutSetEntity, Float?) -> Unit,
    onUpdateCardio: (WorkoutSetEntity, Int?, Double?, Double?) -> Unit,
    onAddSet: () -> Unit,
    onRemoveLastSet: () -> Unit,
    goalProgress: ExerciseGoalProgress? = null,
    painWarnings: List<BodyPainLogEntity> = emptyList(),
    activeIllnessTitle: String? = null,
    aiTarget: com.gymtracker.app.data.repo.ActiveExerciseAiTarget? = null,
    aiPhaseLabel: String? = null,
    aiMoodTag: String? = null,
    aiUsedGemini: Boolean = false,
    onApplyAiTarget: (() -> Unit)? = null,
    onSwapAiAlternative: (() -> Unit)? = null,
    onOpenTechnique: (() -> Unit)? = null,
    supersetPosInGroup: Int? = null,
    supersetGroupSize: Int? = null,
    supersetPartnerName: String? = null,
    onJumpToSupersetPartner: (() -> Unit)? = null
) {
    val ex = item.exercise
    val sets = item.sets.sortedBy { it.setIndex }
    val activeSetIdx = sets.indexOfFirst { it.completedAt == null }
    val lastCompletedSet = sets.lastOrNull { it.completedAt != null }
    var restMenuExpanded by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Exercise Header with MiniBodyMap + 1RM + quick tool icons
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            MiniBodyMap(
                muscleIntensity = muscleIntensityForExercise(ex),
                modifier = Modifier.size(64.dp)
            )
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = ex.localizedName(isUk),
                    style = MaterialTheme.typography.titleLarge,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = stringResource(ex.primaryMuscle.labelRes()),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (goalProgress != null && ex.type != ExerciseType.CARDIO) {
                    ActiveExerciseGoalPill(progress = goalProgress)
                }
            }
            if (ex.type != ExerciseType.CARDIO && bestE1rmKg != null) {
                Column(horizontalAlignment = Alignment.End) {
                    Text("1RM", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(
                        text = "${PrEngine.formatKg(bestE1rmKg)} ${stringResource(R.string.unit_kg)}",
                        style = MaterialTheme.typography.titleMedium,
                        color = ElectricBlue,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        if (supersetPosInGroup != null && supersetGroupSize != null && !supersetPartnerName.isNullOrBlank()) {
            Surface(
                onClick = { onJumpToSupersetPartner?.invoke() },
                shape = RoundedCornerShape(12.dp),
                color = ElectricBlue.copy(alpha = 0.14f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Default.Link, contentDescription = null, tint = ElectricBlue, modifier = Modifier.size(16.dp))
                    Text(
                        text = stringResource(
                            R.string.active_superset_badge,
                            supersetPosInGroup,
                            supersetGroupSize,
                            supersetPartnerName
                        ),
                        style = MaterialTheme.typography.labelLarge,
                        color = ElectricBlue,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Icon(
                        Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        contentDescription = null,
                        tint = ElectricBlue,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }

        if (!activeIllnessTitle.isNullOrBlank() || painWarnings.isNotEmpty()) {
            val worstPain = painWarnings.maxByOrNull { it.painLevel1To10 }
            val highlight = if ((worstPain?.painLevel1To10 ?: 0) >= 6 || !activeIllnessTitle.isNullOrBlank()) {
                CoralEnergy
            } else {
                GoldPr
            }
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = highlight.copy(alpha = 0.14f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    if (!activeIllnessTitle.isNullOrBlank()) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(Icons.Default.Warning, contentDescription = null, tint = CoralEnergy, modifier = Modifier.size(16.dp))
                            Text(
                                text = stringResource(R.string.workout_illness_warning, activeIllnessTitle),
                                style = MaterialTheme.typography.labelMedium,
                                color = CoralEnergy,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                    painWarnings.forEach { pain ->
                        val pColor = if (pain.painLevel1To10 >= 6) CoralEnergy else GoldPr
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(Icons.Default.Warning, contentDescription = null, tint = pColor, modifier = Modifier.size(16.dp))
                            Text(
                                text = stringResource(
                                    R.string.workout_pain_warning,
                                    pain.painLevel1To10,
                                    localizedBodyZoneName(pain.bodyZone, isUk)
                                ),
                                style = MaterialTheme.typography.labelMedium,
                                color = pColor,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
                }
            }
        }

        // Rest Timer Pill + Action Tools Row
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box {
                Surface(
                    onClick = { restMenuExpanded = true },
                    shape = RoundedCornerShape(10.dp),
                    color = CardSurface
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(Icons.Default.Timer, contentDescription = null, modifier = Modifier.size(16.dp))
                        Text(stringResource(R.string.active_rest_timer), style = MaterialTheme.typography.bodyMedium)
                        Text(
                            text = formatDurationMinSec(restSec),
                            style = MaterialTheme.typography.bodyMedium,
                            color = ElectricBlue,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
                DropdownMenu(expanded = restMenuExpanded, onDismissRequest = { restMenuExpanded = false }) {
                    listOf(30, 60, 90, 120, 180).forEach { sec ->
                        DropdownMenuItem(
                            text = { Text(formatDurationMinSec(sec)) },
                            onClick = {
                                restMenuExpanded = false
                                onChangeRestSec(sec)
                            }
                        )
                    }
                }
            }

            Spacer(Modifier.weight(1f))

            if (onOpenTechnique != null) {
                IconButton(onClick = onOpenTechnique) {
                    Icon(
                        Icons.Default.Info,
                        contentDescription = if (isUk) "Техніка" else "Technique",
                        tint = GoldPr
                    )
                }
            }
            IconButton(onClick = onOpenDetail) {
                Icon(Icons.Default.BarChart, contentDescription = null, tint = ElectricBlue)
            }
            if (ex.type != ExerciseType.CARDIO) {
                if (ex.type == ExerciseType.WEIGHTED) {
                    val activeW = sets.getOrNull(activeSetIdx.coerceAtLeast(0))?.weightKg ?: 60.0
                    IconButton(onClick = { onOpenPlates(activeW) }) {
                        Icon(Icons.Default.Calculate, contentDescription = stringResource(R.string.workout_plates))
                    }
                }
                IconButton(onClick = {
                    val ref = sets.getOrNull(activeSetIdx.coerceAtLeast(0))
                    onOpenRepMax(ref?.weightKg, ref?.reps)
                }) {
                    Icon(Icons.Default.Percent, contentDescription = stringResource(R.string.workout_1rm_table))
                }
            }
        }

        // Native Jefit-style AI & Health/Cycle Target Banner (1-tap Apply / Swap)
        if (aiTarget != null && ex.type != ExerciseType.CARDIO) {
            var expandedReason by rememberSaveable(ex.id) { mutableStateOf(false) }
            val tagEnum = runCatching { com.gymtracker.app.domain.TargetBadgeTag.valueOf(aiTarget.badgeTag) }
                .getOrDefault(com.gymtracker.app.domain.TargetBadgeTag.HOLD_CONSOLIDATE)
            val accent = when (tagEnum) {
                com.gymtracker.app.domain.TargetBadgeTag.PROGRESSION -> EmeraldRest
                com.gymtracker.app.domain.TargetBadgeTag.CNS_SPARING,
                com.gymtracker.app.domain.TargetBadgeTag.DELOAD,
                com.gymtracker.app.domain.TargetBadgeTag.RAMP_UP -> ElectricBlue
                com.gymtracker.app.domain.TargetBadgeTag.AVOID_SWAP -> CoralEnergy
                com.gymtracker.app.domain.TargetBadgeTag.INJURY_CAUTION,
                com.gymtracker.app.domain.TargetBadgeTag.ILLNESS_BRIDGE,
                com.gymtracker.app.domain.TargetBadgeTag.MEDICATION_GUARD -> GoldPr
                com.gymtracker.app.domain.TargetBadgeTag.HOLD_CONSOLIDATE -> ElectricBlue
            }
            val badgeLabel = aiTarget.safetyHeadline ?: when (tagEnum) {
                com.gymtracker.app.domain.TargetBadgeTag.PROGRESSION -> if (isUk) "Прогресія" else "Progression"
                com.gymtracker.app.domain.TargetBadgeTag.CNS_SPARING -> if (isUk) "Щадний ЦНС" else "CNS-Sparing"
                com.gymtracker.app.domain.TargetBadgeTag.DELOAD -> if (isUk) "Deload" else "Deload"
                com.gymtracker.app.domain.TargetBadgeTag.RAMP_UP -> if (isUk) "Втягування" else "Ramp-up"
                com.gymtracker.app.domain.TargetBadgeTag.AVOID_SWAP -> if (isUk) "Краще замінити" else "Swap Advised"
                com.gymtracker.app.domain.TargetBadgeTag.INJURY_CAUTION -> if (isUk) "Захист травми" else "Injury Guard"
                com.gymtracker.app.domain.TargetBadgeTag.ILLNESS_BRIDGE -> if (isUk) "Після хвороби" else "Illness Bridge"
                com.gymtracker.app.domain.TargetBadgeTag.MEDICATION_GUARD -> if (isUk) "Ліки: без відмови" else "Med Guard"
                com.gymtracker.app.domain.TargetBadgeTag.HOLD_CONSOLIDATE -> if (isUk) "Закріплення" else "Consolidate"
            }
            val moodEmoji = when (aiMoodTag) {
                "SUPPORTIVE" -> "🤝"
                "BRO_FRIEND" -> "👊"
                "BRATISHKA_HARDCORE" -> "🔥"
                "METICULOUS" -> "🔬"
                "DRILL_SERGEANT" -> "🪖"
                else -> "🎯"
            }
            val targetWeightLabel = when {
                ex.type == ExerciseType.BODYWEIGHT -> {
                    val extra = (aiTarget.targetWeightKg ?: 0.0).coerceAtLeast(0.0)
                    if (extra > 0.0) "BW+${PrEngine.formatKg(extra)}" else "BW"
                }
                aiTarget.targetWeightKg != null -> "${PrEngine.formatKg(aiTarget.targetWeightKg)} ${stringResource(R.string.unit_kg)}"
                else -> "—"
            }

            Surface(
                onClick = { expandedReason = !expandedReason },
                shape = RoundedCornerShape(14.dp),
                color = accent.copy(alpha = 0.12f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = "$moodEmoji $targetWeightLabel × ${aiTarget.targetRepsMin}–${aiTarget.targetRepsMax} • RIR ${aiTarget.targetRir}",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onBackground
                                )
                            }
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = accent.copy(alpha = 0.22f)
                                ) {
                                    Text(
                                        text = badgeLabel,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = accent,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                    )
                                }
                                if (!aiPhaseLabel.isNullOrBlank()) {
                                    Text(
                                        text = aiPhaseLabel + if (aiUsedGemini) " • AI" else "",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                        if (onApplyAiTarget != null && aiTarget.targetWeightKg != null) {
                            OutlinedButton(
                                onClick = onApplyAiTarget,
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                shape = RoundedCornerShape(14.dp)
                            ) {
                                Text(
                                    text = if (isUk) "Застосувати" else "Apply",
                                    style = MaterialTheme.typography.labelMedium,
                                    maxLines = 1
                                )
                            }
                        }
                    }

                    if (expandedReason || tagEnum in listOf(
                            com.gymtracker.app.domain.TargetBadgeTag.AVOID_SWAP,
                            com.gymtracker.app.domain.TargetBadgeTag.INJURY_CAUTION,
                            com.gymtracker.app.domain.TargetBadgeTag.MEDICATION_GUARD,
                            com.gymtracker.app.domain.TargetBadgeTag.ILLNESS_BRIDGE
                        )
                    ) {
                        if (aiTarget.shortReason.isNotBlank()) {
                            Text(
                                text = aiTarget.shortReason,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    if (onSwapAiAlternative != null && !aiTarget.suggestedSwapName.isNullOrBlank()) {
                        AssistChip(
                            onClick = onSwapAiAlternative,
                            leadingIcon = { Icon(Icons.Default.SwapHoriz, contentDescription = null, modifier = Modifier.size(16.dp), tint = accent) },
                            label = {
                                Text(
                                    text = (if (isUk) "Замінити: " else "Swap: ") + aiTarget.suggestedSwapName,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        )
                    }
                }
            }
        }

        // Note chip if present
        item.workoutExercise.note?.takeIf { it.isNotBlank() }?.let { note ->
            Surface(
                onClick = onEditNote,
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.45f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "📝 $note",
                    style = MaterialTheme.typography.bodyMedium,
                    color = GoldPr,
                    modifier = Modifier.padding(10.dp)
                )
            }
        }

        if (ex.type == ExerciseType.CARDIO) {
            // Cardio layout matching Jefit 110747
            sets.forEachIndexed { idx, s ->
                CardioSetCard(
                    setNumber = idx + 1,
                    set = s,
                    onUpdate = { dur, dist, cal -> onUpdateCardio(s, dur, dist, cal) },
                    onToggleDone = { onToggleSetDone(s) }
                )
            }
        } else {
            // Borderless Set Table Header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.active_col_set),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.width(44.dp)
                )
                Text(
                    text = if (ex.type == ExerciseType.BODYWEIGHT) {
                        stringResource(R.string.active_col_bw_extra, userBodyWeightKg.roundToInt())
                    } else {
                        stringResource(R.string.active_col_kg)
                    },
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = stringResource(R.string.active_col_reps),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f)
                )
                Spacer(Modifier.width(48.dp))
            }

            sets.forEachIndexed { idx, s ->
                val isActive = idx == activeSetIdx
                val isDone = s.completedAt != null
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = when {
                        isActive -> CardElevated
                        isDone -> EmeraldRest.copy(alpha = 0.10f)
                        else -> Color.Transparent
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val typeSuffix = if (s.setType == SetType.WORK) "" else stringResource(s.setType.labelRes()).take(1)
                        Text(
                            text = "${idx + 1}$typeSuffix",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = if (isDone) EmeraldRest else MaterialTheme.colorScheme.onBackground,
                            modifier = Modifier.width(40.dp)
                        )

                        val wDisplay = if (ex.type == ExerciseType.BODYWEIGHT) {
                            val extra = (s.weightKg ?: 0.0).coerceAtLeast(0.0)
                            if (extra > 0.0) "+${PrEngine.formatKg(extra)}" else "BW"
                        } else {
                            s.weightKg?.let { PrEngine.formatKg(it) } ?: "0"
                        }
                        Text(
                            text = wDisplay,
                            fontSize = 22.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (isActive) ElectricBlue else MaterialTheme.colorScheme.onBackground,
                            textDecoration = if (isActive) TextDecoration.Underline else TextDecoration.None,
                            modifier = Modifier
                                .weight(1f)
                                .clickable { onTapSetValues(s) }
                                .padding(vertical = 4.dp)
                        )

                        val rDisplay = s.reps?.toString() ?: "0"
                        Text(
                            text = rDisplay,
                            fontSize = 22.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (isActive) ElectricBlue else MaterialTheme.colorScheme.onBackground,
                            textDecoration = if (isActive) TextDecoration.Underline else TextDecoration.None,
                            modifier = Modifier
                                .weight(1f)
                                .clickable { onTapSetValues(s) }
                                .padding(vertical = 4.dp)
                        )

                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .background(if (isDone) EmeraldRest else CardSurface)
                                .clickable { onToggleSetDone(s) },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                Icons.Default.Check,
                                contentDescription = null,
                                tint = if (isDone) Color.White else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            // Ghost '+' Add Set / Remove row (Jefit 110755)
            val template = sets.lastOrNull()
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onAddSet() }
                    .padding(horizontal = 10.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    Icons.Default.Add,
                    contentDescription = stringResource(R.string.workout_add_set),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.width(40.dp)
                )
                Text(
                    text = template?.weightKg?.let { PrEngine.formatKg(it) } ?: "—",
                    fontSize = 20.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f),
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = template?.reps?.toString() ?: "—",
                    fontSize = 20.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f),
                    modifier = Modifier.weight(1f)
                )
                if (sets.size > 1) {
                    TextButton(onClick = onRemoveLastSet, contentPadding = PaddingValues(horizontal = 4.dp)) {
                        Text(
                            text = stringResource(R.string.active_remove_last_set),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                } else {
                    Spacer(Modifier.width(48.dp))
                }
            }

            // 1-tap RPE pills for the most recently completed set
            if (lastCompletedSet != null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf(
                        7f to R.string.workout_rpe_easy,
                        8.5f to R.string.workout_rpe_mod,
                        10f to R.string.workout_rpe_fail
                    ).forEach { (rpeVal, labelRes) ->
                        FilterChip(
                            selected = lastCompletedSet.rpe == rpeVal,
                            onClick = {
                                val next = if (lastCompletedSet.rpe == rpeVal) null else rpeVal
                                onUpdateRpe(lastCompletedSet, next)
                            },
                            label = { Text(stringResource(labelRes), maxLines = 1) }
                        )
                    }
                }
            }
        }
        Spacer(Modifier.height(12.dp))
    }
}

@Composable
private fun CardioSetCard(
    setNumber: Int,
    set: WorkoutSetEntity,
    onUpdate: (Int?, Double?, Double?) -> Unit,
    onToggleDone: () -> Unit
) {
    val isDone = set.completedAt != null
    var minText by remember(set.id) {
        mutableStateOf(set.durationSec?.let { (it / 60).toString() }.orEmpty())
    }
    var distText by remember(set.id) {
        mutableStateOf(set.distanceKm?.let { PrEngine.formatKg(it) }.orEmpty())
    }
    var calText by remember(set.id) {
        mutableStateOf(set.calories?.roundToInt()?.toString().orEmpty())
    }

    ObsidianCard(
        highlightedBorder = if (isDone) EmeraldRest else null,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("#$setNumber", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(if (isDone) EmeraldRest else CardElevated)
                        .clickable { onToggleDone() },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Default.Check, contentDescription = null, tint = Color.White)
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = minText,
                    onValueChange = {
                        minText = it
                        onUpdate(it.toIntOrNull()?.times(60), distText.replace(',', '.').toDoubleOrNull(), calText.toDoubleOrNull())
                    },
                    label = { Text(stringResource(R.string.active_cardio_duration)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = distText,
                    onValueChange = {
                        distText = it
                        onUpdate(minText.toIntOrNull()?.times(60), it.replace(',', '.').toDoubleOrNull(), calText.toDoubleOrNull())
                    },
                    label = { Text(stringResource(R.string.active_cardio_distance)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = calText,
                    onValueChange = {
                        calText = it
                        onUpdate(minText.toIntOrNull()?.times(60), distText.replace(',', '.').toDoubleOrNull(), it.toDoubleOrNull())
                    },
                    label = { Text(stringResource(R.string.active_cardio_calories)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun SetEditBottomSheet(
    setNumber: Int,
    exerciseName: String,
    isBodyweight: Boolean,
    userBodyWeightKg: Double,
    set: WorkoutSetEntity,
    onSave: (Double?, Int?, SetType) -> Unit,
    onSaveAndDone: (Double?, Int?, SetType) -> Unit,
    onOpenPlates: (Double?, Int?, SetType) -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit
) {
    val initialWeightText = remember(set.id) { set.weightKg?.let { PrEngine.formatKg(it) } ?: "0" }
    val initialRepsText = remember(set.id) { set.reps?.toString() ?: "10" }
    var weightText by rememberSaveable(set.id) { mutableStateOf(initialWeightText) }
    var repsText by rememberSaveable(set.id) { mutableStateOf(initialRepsText) }
    var setType by rememberSaveable(set.id) { mutableStateOf(set.setType) }
    val isDirty = weightText != initialWeightText || repsText != initialRepsText || setType != set.setType

    fun adjustWeight(delta: Double) {
        val cur = weightText.replace(',', '.').toDoubleOrNull() ?: 0.0
        weightText = PrEngine.formatKg((cur + delta).coerceAtLeast(0.0))
    }

    fun adjustReps(delta: Int) {
        val cur = repsText.toIntOrNull() ?: 0
        repsText = (cur + delta).coerceAtLeast(0).toString()
    }

    GuardedModalBottomSheet(
        isDirty = isDirty,
        onDismiss = onDismiss
    ) { _ ->
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(stringResource(R.string.active_edit_set, setNumber), style = MaterialTheme.typography.titleLarge)
                    Text(exerciseName, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                IconButton(onClick = onDelete) {
                    Icon(Icons.Default.Delete, contentDescription = stringResource(R.string.action_delete), tint = MaterialTheme.colorScheme.error)
                }
            }

            OutlinedTextField(
                value = weightText,
                onValueChange = { weightText = it },
                label = {
                    Text(
                        if (isBodyweight) {
                            stringResource(R.string.active_bw_extra_field_label, userBodyWeightKg.roundToInt())
                        } else {
                            stringResource(R.string.active_col_kg)
                        }
                    )
                },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(-5.0, -2.5, 2.5, 5.0).forEach { d ->
                    OutlinedButton(
                        onClick = { adjustWeight(d) },
                        contentPadding = PaddingValues(horizontal = 6.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(if (d > 0) "+${PrEngine.formatKg(d)}" else PrEngine.formatKg(d), maxLines = 1)
                    }
                }
            }

            OutlinedTextField(
                value = repsText,
                onValueChange = { repsText = it },
                label = { Text(stringResource(R.string.active_col_reps)) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(-2, -1, 1, 2).forEach { d ->
                    OutlinedButton(
                        onClick = { adjustReps(d) },
                        contentPadding = PaddingValues(horizontal = 6.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(if (d > 0) "+$d" else "$d", maxLines = 1)
                    }
                }
            }

            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                SetType.entries.forEach { st ->
                    FilterChip(
                        selected = setType == st,
                        onClick = { setType = st },
                        label = { Text(stringResource(st.labelRes()), maxLines = 1) }
                    )
                }
            }

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (!isBodyweight) {
                    val w = weightText.replace(',', '.').toDoubleOrNull()
                    val r = repsText.toIntOrNull()
                    OutlinedButton(
                        onClick = { onOpenPlates(w, r, setType) },
                        modifier = Modifier.weight(1f).height(48.dp)
                    ) {
                        Icon(Icons.Default.Calculate, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.workout_plates), maxLines = 1)
                    }
                }
                Button(
                    onClick = {
                        val w = weightText.replace(',', '.').toDoubleOrNull()
                        val r = repsText.toIntOrNull()
                        if (set.completedAt == null) {
                            onSaveAndDone(w, r, setType)
                        } else {
                            onSave(w, r, setType)
                        }
                    },
                    colors = if (set.completedAt == null) {
                        ButtonDefaults.buttonColors(containerColor = EmeraldRest)
                    } else {
                        ButtonDefaults.buttonColors()
                    },
                    modifier = Modifier.weight(1f).height(48.dp)
                ) {
                    Text(
                        text = stringResource(
                            if (set.completedAt == null) R.string.active_save_and_done else R.string.action_save
                        ),
                        fontWeight = FontWeight.Bold,
                        maxLines = 1
                    )
                }
            }
            if (set.completedAt == null) {
                TextButton(
                    onClick = {
                        onSave(
                            weightText.replace(',', '.').toDoubleOrNull(),
                            repsText.toIntOrNull(),
                            setType
                        )
                    },
                    modifier = Modifier.align(Alignment.End)
                ) {
                    Text(stringResource(R.string.active_save_draft_only))
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}

@Composable
private fun AddExerciseDialog(
    exercises: List<ExerciseEntity>,
    isUk: Boolean,
    onSelect: (Long) -> Unit,
    onDismiss: () -> Unit
) {
    var query by remember { mutableStateOf("") }
    val filtered = remember(query, exercises) {
        val q = query.trim().lowercase()
        exercises.filter {
            q.isBlank() || it.nameEn.lowercase().contains(q) || it.nameUk.lowercase().contains(q)
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.workout_add_exercise)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                    placeholder = { Text(stringResource(R.string.gym_search_exercises)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                LazyColumn(modifier = Modifier.height(300.dp)) {
                    itemsIndexed(filtered, key = { _, ex -> ex.id }) { _, ex ->
                        TextButton(
                            onClick = { onSelect(ex.id) },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(ex.localizedName(isUk), modifier = Modifier.fillMaxWidth())
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_close)) }
        }
    )
}

private fun localizedBodyZoneName(zone: BodyZone, isUk: Boolean): String = when (zone) {
    BodyZone.LEFT_SHOULDER -> if (isUk) "Ліве плече" else "Left Shoulder"
    BodyZone.RIGHT_SHOULDER -> if (isUk) "Праве плече" else "Right Shoulder"
    BodyZone.LOWER_BACK -> if (isUk) "Поперек" else "Lower Back"
    BodyZone.UPPER_BACK -> if (isUk) "Верх спини" else "Upper Back"
    BodyZone.LEFT_KNEE -> if (isUk) "Ліве коліно" else "Left Knee"
    BodyZone.RIGHT_KNEE -> if (isUk) "Праве коліно" else "Right Knee"
    BodyZone.LEFT_ELBOW -> if (isUk) "Лівий лікоть" else "Left Elbow"
    BodyZone.RIGHT_ELBOW -> if (isUk) "Правий лікоть" else "Right Elbow"
    BodyZone.LEFT_WRIST -> if (isUk) "Ліве зап'ястя" else "Left Wrist"
    BodyZone.RIGHT_WRIST -> if (isUk) "Праве зап'ястя" else "Right Wrist"
    BodyZone.NECK -> if (isUk) "Шия" else "Neck"
    BodyZone.LEFT_HIP -> if (isUk) "Ліве стегно" else "Left Hip"
    BodyZone.RIGHT_HIP -> if (isUk) "Праве стегно" else "Right Hip"
    BodyZone.CHEST -> if (isUk) "Груди" else "Chest"
    BodyZone.ABS -> if (isUk) "Прес" else "Abs"
}
