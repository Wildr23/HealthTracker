package com.gymtracker.app.ui.navigation

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.FitnessCenter
import androidx.compose.material.icons.filled.LocalHospital
import androidx.compose.material.icons.filled.MonitorWeight
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.Today
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.sp
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.gymtracker.app.R
import com.gymtracker.app.domain.holistic.StackOptimizationItem
import com.gymtracker.app.ui.activity.WatchActivityScreen
import com.gymtracker.app.ui.exercise.ExerciseDetailScreen
import com.gymtracker.app.ui.gym.GymScreen
import com.gymtracker.app.ui.health.HealthScreen
import com.gymtracker.app.ui.health.sleep.SleepDetailScreen
import com.gymtracker.app.ui.importcsv.JefitImportScreen
import com.gymtracker.app.ui.insights.InsightsScreen
import com.gymtracker.app.ui.recovery.MuscleRecoveryScreen
import com.gymtracker.app.ui.scale.XiaomiScaleScreen
import com.gymtracker.app.ui.settings.ConnectedDevicesScreen
import com.gymtracker.app.ui.settings.SettingsScreen
import com.gymtracker.app.ui.stack.StackScreen
import com.gymtracker.app.ui.summary.WorkoutSummaryScreen
import com.gymtracker.app.ui.theme.ElectricBlue
import com.gymtracker.app.ui.today.TodayScreen
import com.gymtracker.app.ui.workout.ActiveWorkoutScreen

private data class TopTab(
    val route: String,
    @StringRes val labelRes: Int,
    val icon: ImageVector
)

private val TOP_TABS = listOf(
    TopTab(Routes.TODAY, R.string.tab_today, Icons.Default.Today),
    TopTab(Routes.GYM, R.string.tab_gym, Icons.Default.FitnessCenter),
    TopTab(Routes.STACK, R.string.tab_food_stack, Icons.Default.Bolt),
    TopTab(Routes.HEALTH, R.string.tab_health, Icons.Default.LocalHospital),
    TopTab(Routes.INSIGHTS, R.string.tab_insights, Icons.Default.AutoAwesome)
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GymTrackerApp(
    openRoute: String? = null,
    onOpenRouteHandled: () -> Unit = {},
    openStackSubTab: Int? = null,
    onOpenStackSubTabHandled: () -> Unit = {},
    sharedEmrPath: String? = null,
    onSharedEmrPathHandled: () -> Unit = {}
) {
    val navController = rememberNavController()
    val backStack by navController.currentBackStackEntryAsState()
    val currentRoute = backStack?.destination?.route
    val currentTopTab = TOP_TABS.firstOrNull { it.route == currentRoute }

    var todaySyncTrigger by rememberSaveable { mutableIntStateOf(0) }
    var healthSyncTrigger by rememberSaveable { mutableIntStateOf(0) }
    var requestedGymTab by rememberSaveable { mutableStateOf<Int?>(null) }
    var requestedHealthTab by rememberSaveable { mutableStateOf<Int?>(null) }
    var requestedStackTab by rememberSaveable { mutableStateOf<Int?>(null) }
    var activeStackSegment by rememberSaveable { mutableIntStateOf(0) }
    var openFoodQuickAdd by rememberSaveable { mutableStateOf(false) }
    var pendingStackPrefill by remember { mutableStateOf<StackOptimizationItem?>(null) }

    fun navigateTopTab(route: String) {
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    LaunchedEffect(openRoute, openStackSubTab) {
        if (openStackSubTab != null) {
            requestedStackTab = openStackSubTab
            onOpenStackSubTabHandled()
        }
        if (!openRoute.isNullOrBlank()) {
            navigateTopTab(openRoute)
            onOpenRouteHandled()
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            if (currentTopTab != null) {
                val topBarTitleRes = if (currentRoute == Routes.STACK) {
                    if (activeStackSegment == 1) R.string.stack_tab_stack else R.string.stack_tab_food
                } else {
                    currentTopTab.labelRes
                }
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
                    title = { Text(stringResource(topBarTitleRes), style = MaterialTheme.typography.headlineSmall) },
                    actions = {
                        if (currentRoute == Routes.TODAY) {
                            IconButton(onClick = { todaySyncTrigger++ }) {
                                Icon(
                                    imageVector = Icons.Default.Sync,
                                    contentDescription = stringResource(R.string.action_refresh),
                                    tint = ElectricBlue
                                )
                            }
                        }
                        if (currentRoute == Routes.HEALTH) {
                            IconButton(onClick = { healthSyncTrigger++ }) {
                                Icon(
                                    imageVector = Icons.Default.Sync,
                                    contentDescription = stringResource(R.string.action_refresh),
                                    tint = ElectricBlue
                                )
                            }
                            IconButton(onClick = { navController.navigate(Routes.XIAOMI_SCALE) }) {
                                Icon(
                                    imageVector = Icons.Default.MonitorWeight,
                                    contentDescription = stringResource(R.string.scale_action_weigh_in),
                                    tint = ElectricBlue
                                )
                            }
                        }
                        IconButton(onClick = { navController.navigate(Routes.SETTINGS) }) {
                            Icon(Icons.Default.Settings, contentDescription = stringResource(R.string.settings_title))
                        }
                    }
                )
            }
        },
        bottomBar = {
            if (currentTopTab != null) {
                NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
                    TOP_TABS.forEach { tab ->
                        val selected = backStack?.destination?.hierarchy?.any { it.route == tab.route } == true
                        NavigationBarItem(
                            selected = selected,
                            onClick = { navigateTopTab(tab.route) },
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = ElectricBlue,
                                selectedTextColor = ElectricBlue,
                                indicatorColor = ElectricBlue.copy(alpha = 0.16f)
                            ),
                            icon = { Icon(tab.icon, contentDescription = stringResource(tab.labelRes)) },
                            label = {
                                Text(
                                    text = stringResource(tab.labelRes),
                                    fontSize = 11.sp,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        )
                    }
                }
            }
        }
    ) { innerPadding ->
        NavHost(
            navController = navController,
            startDestination = Routes.TODAY,
            modifier = Modifier.padding(innerPadding)
        ) {
            composable(Routes.TODAY) {
                TodayScreen(
                    onOpenActiveWorkout = { wId -> navController.navigate(Routes.activeWorkout(wId)) },
                    onOpenWorkoutSummary = { wId -> navController.navigate(Routes.workoutSummary(wId)) },
                    onOpenWatchActivity = { navController.navigate(Routes.WATCH_ACTIVITY) },
                    onOpenSleepDetail = { dateIso -> navController.navigate(Routes.sleepDetail(dateIso)) },
                    onOpenStack = {
                        requestedStackTab = 1
                        navigateTopTab(Routes.STACK)
                    },
                    onOpenFood = {
                        requestedStackTab = 0
                        navigateTopTab(Routes.STACK)
                    },
                    onOpenFoodQuickAdd = {
                        requestedStackTab = 0
                        openFoodQuickAdd = true
                        navigateTopTab(Routes.STACK)
                    },
                    syncTrigger = todaySyncTrigger
                )
            }
            composable(Routes.GYM) {
                GymScreen(
                    onOpenActiveWorkout = { wId -> navController.navigate(Routes.activeWorkout(wId)) },
                    onOpenWorkoutSummary = { wId -> navController.navigate(Routes.workoutSummary(wId)) },
                    onOpenExerciseDetail = { exId -> navController.navigate(Routes.exerciseDetail(exId)) },
                    onOpenMuscleRecovery = { navController.navigate(Routes.MUSCLE_RECOVERY) },
                    requestedTab = requestedGymTab,
                    onRequestedTabConsumed = { requestedGymTab = null }
                )
            }
            composable(Routes.MUSCLE_RECOVERY) {
                MuscleRecoveryScreen(onBack = { navController.popBackStack() })
            }
            composable(Routes.WATCH_ACTIVITY) {
                WatchActivityScreen(
                    onBack = { navController.popBackStack() },
                    onOpenConnectedDevices = { navController.navigate(Routes.CONNECTED_DEVICES) }
                )
            }
            composable(Routes.STACK) {
                StackScreen(
                    prefillOptimization = pendingStackPrefill,
                    onPrefillConsumed = { pendingStackPrefill = null },
                    requestedTab = requestedStackTab,
                    onRequestedTabConsumed = { requestedStackTab = null },
                    openFoodQuickAdd = openFoodQuickAdd,
                    onOpenFoodQuickAddConsumed = { openFoodQuickAdd = false },
                    onSelectedTabChanged = { activeStackSegment = it }
                )
            }
            composable(Routes.HEALTH) {
                HealthScreen(
                    onOpenSleepDetail = { dateIso -> navController.navigate(Routes.sleepDetail(dateIso)) },
                    onOpenWatchActivity = { navController.navigate(Routes.WATCH_ACTIVITY) },
                    onOpenXiaomiScale = { navController.navigate(Routes.XIAOMI_SCALE) },
                    sharedEmrPath = sharedEmrPath,
                    onSharedEmrPathHandled = onSharedEmrPathHandled,
                    requestedTab = requestedHealthTab,
                    onRequestedTabConsumed = { requestedHealthTab = null },
                    syncTrigger = healthSyncTrigger
                )
            }
            composable(
                route = Routes.SLEEP_DETAIL,
                arguments = listOf(
                    navArgument("date") {
                        type = NavType.StringType
                        nullable = true
                        defaultValue = null
                    }
                )
            ) {
                SleepDetailScreen(onBack = { navController.popBackStack() })
            }
            composable(Routes.XIAOMI_SCALE) {
                XiaomiScaleScreen(onBack = { navController.popBackStack() })
            }
            composable(Routes.INSIGHTS) {
                InsightsScreen(
                    onOpenExerciseDetail = { exId -> navController.navigate(Routes.exerciseDetail(exId)) },
                    onOpenSettings = { navController.navigate(Routes.SETTINGS) },
                    onOpenGymGoals = {
                        requestedGymTab = 2
                        navigateTopTab(Routes.GYM)
                    },
                    onOpenStack = { prefillOpt ->
                        pendingStackPrefill = prefillOpt
                        requestedStackTab = 1
                        navigateTopTab(Routes.STACK)
                    },
                    onOpenFood = {
                        requestedStackTab = 0
                        navigateTopTab(Routes.STACK)
                    },
                    onOpenLabs = {
                        requestedHealthTab = 1
                        navigateTopTab(Routes.HEALTH)
                    },
                    onOpenSleepDetail = { navController.navigate(Routes.sleepDetail()) },
                    onOpenMuscleRecovery = { navController.navigate(Routes.MUSCLE_RECOVERY) }
                )
            }
            composable(Routes.SETTINGS) {
                SettingsScreen(
                    onBack = { navController.popBackStack() },
                    onOpenJefitImport = { navController.navigate(Routes.JEFIT_IMPORT) },
                    onOpenConnectedDevices = { navController.navigate(Routes.CONNECTED_DEVICES) }
                )
            }
            composable(Routes.CONNECTED_DEVICES) {
                ConnectedDevicesScreen(
                    onBack = { navController.popBackStack() },
                    onOpenXiaomiScale = { navController.navigate(Routes.XIAOMI_SCALE) }
                )
            }
            composable(Routes.JEFIT_IMPORT) {
                JefitImportScreen(onBack = { navController.popBackStack() })
            }
            composable(
                route = Routes.ACTIVE_WORKOUT,
                arguments = listOf(navArgument("workoutId") { type = NavType.LongType })
            ) {
                ActiveWorkoutScreen(
                    onNavigateBack = { navController.popBackStack() },
                    onWorkoutFinished = { wId ->
                        navController.navigate(Routes.workoutSummary(wId)) {
                            popUpTo(Routes.ACTIVE_WORKOUT) { inclusive = true }
                        }
                    },
                    onOpenExerciseDetail = { exId -> navController.navigate(Routes.exerciseDetail(exId)) }
                )
            }
            composable(
                route = Routes.WORKOUT_SUMMARY,
                arguments = listOf(navArgument("workoutId") { type = NavType.LongType })
            ) {
                WorkoutSummaryScreen(
                    onBack = { navController.popBackStack() },
                    onOpenExercise = { exId -> navController.navigate(Routes.exerciseDetail(exId)) }
                )
            }
            composable(
                route = Routes.EXERCISE_DETAIL,
                arguments = listOf(navArgument("exerciseId") { type = NavType.LongType })
            ) {
                ExerciseDetailScreen(
                    onBack = { navController.popBackStack() },
                    onOpenWorkout = { wId -> navController.navigate(Routes.workoutSummary(wId)) }
                )
            }
        }
    }
}
