package com.accountabilityos.app.presentation

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import java.time.LocalDate
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.accountabilityos.app.core.designsystem.*
import com.accountabilityos.app.core.strings.LocalAppStrings
import com.accountabilityos.app.feature.fund.FundScreen
import com.accountabilityos.app.feature.goals.GoalsScreen
import com.accountabilityos.app.feature.habits.HabitsScreen
import com.accountabilityos.app.feature.group.GroupScreen
import com.accountabilityos.app.feature.manager.ManagerConsoleScreen
import com.accountabilityos.app.feature.onboarding.OnboardingCovenantScreen
import com.accountabilityos.app.feature.today.TodayScreen
import org.koin.androidx.compose.koinViewModel

private data class BottomTabItem(
    val route: String,
    val labelSelector: (com.accountabilityos.app.core.strings.AppStrings) -> String,
    val icon: ImageVector
)

@Composable
fun AccountabilityNavApp(
    viewModel: AccountabilityViewModel = koinViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(Unit) {
        viewModel.snackbarEvents.collect { msg ->
            snackbarHostState.showSnackbar(msg)
        }
    }

    AccountabilityOSTheme(language = state.user.preferredLanguage) {
        when {
            state.isInitializing -> {
                Surface(color = WarmAlabaster, modifier = Modifier.fillMaxSize()) {
                    Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                        CircularProgressIndicator(color = ForestEmerald)
                    }
                }
            }

            !state.user.covenantAccepted -> {
                OnboardingCovenantScreen(
                    currentUser = state.user,
                    onToggleLanguage = viewModel::toggleLanguage,
                    onAcceptCovenant = viewModel::acceptCovenant
                )
            }

            else -> {
                MainScaffoldShell(
                    state = state,
                    viewModel = viewModel,
                    snackbarHostState = snackbarHostState
                )
            }
        }
    }
}

@Composable
private fun MainScaffoldShell(
    state: AccountabilityUiState,
    viewModel: AccountabilityViewModel,
    snackbarHostState: SnackbarHostState
) {
    val strings = LocalAppStrings.current
    val navController = rememberNavController()
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry?.destination?.route ?: "today"

    val tabs = remember {
        listOf(
            BottomTabItem("today", { it.navToday }, Icons.Outlined.CalendarToday),
            BottomTabItem("goals", { it.navGoals }, Icons.Outlined.TrackChanges),
            BottomTabItem("habits", { it.navHabits }, Icons.Outlined.CheckCircleOutline),
            BottomTabItem("group", { it.navGroup }, Icons.Outlined.Groups),
            BottomTabItem("fund", { it.navFund }, Icons.Outlined.Savings)
        )
    }

    val showBottomBar = currentRoute != "manager_console"

    Scaffold(
        containerColor = WarmAlabaster,
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        bottomBar = {
            if (showBottomBar) {
                NavigationBar(
                    containerColor = PureCardWhite,
                    contentColor = CharcoalInk
                ) {
                    tabs.forEach { tab ->
                        val selected = currentRoute == tab.route
                        NavigationBarItem(
                            selected = selected,
                            onClick = {
                                navController.navigate(tab.route) {
                                    popUpTo(navController.graph.findStartDestination().id) {
                                        saveState = true
                                    }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            },
                            icon = {
                                Icon(
                                    imageVector = tab.icon,
                                    contentDescription = tab.labelSelector(strings)
                                )
                            },
                            label = { Text(tab.labelSelector(strings)) },
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = ForestEmeraldDark,
                                selectedTextColor = ForestEmeraldDark,
                                indicatorColor = ForestEmeraldSoft,
                                unselectedIconColor = WarmSlate,
                                unselectedTextColor = WarmSlate
                            )
                        )
                    }
                }
            }
        }
    ) { innerPadding ->
        NavHost(
            navController = navController,
            startDestination = "today",
            modifier = Modifier.padding(innerPadding)
        ) {
            composable("today") {
                TodayScreen(
                    state = state,
                    onToggleLanguage = viewModel::toggleLanguage,
                    onToggleTask = viewModel::toggleDailyTask,
                    onDeleteDefaultTask = viewModel::deleteDefaultDailyTask,
                    onClearAllDefaults = viewModel::clearAllDefaultItems,
                    onAddLinkedTask = viewModel::addLinkedDailyTask,
                    onAddScheduleSlot = viewModel::addScheduleSlot,
                    onDeleteDefaultSlot = viewModel::deleteDefaultScheduleSlot,
                    onLogSlotProgress = viewModel::logDailySlotProgress,
                    onToggleMustDoHabitToday = { habitId ->
                        val todayIdx = (LocalDate.now().dayOfWeek.value + 1) % 7
                        viewModel.toggleHabitDay(habitId, todayIdx)
                    },
                    onShareTodayUpdate = { viewModel.shareTodayUpdate() }
                )
            }

            composable("goals") {
                GoalsScreen(
                    state = state,
                    onAddGoalCascade = viewModel::addGoalCascade,
                    onLogWeeklyGoalProgress = viewModel::logWeeklyGoalProgress,
                    onDeleteDefaultGoal = viewModel::deleteDefaultGoal,
                    onDeleteDefaultLog = viewModel::deleteDefaultProgressLog,
                    onClearAllDefaults = viewModel::clearAllDefaultItems
                )
            }

            composable("habits") {
                HabitsScreen(
                    state = state,
                    onToggleHabitDay = viewModel::toggleHabitDay,
                    onAddHabit = viewModel::addHabit,
                    onDeleteDefaultHabit = viewModel::deleteDefaultHabit,
                    onClearAllDefaults = viewModel::clearAllDefaultItems
                )
            }

            composable("group") {
                GroupScreen(
                    state = state,
                    onOpenManagerConsole = { navController.navigate("manager_console") },
                    onSubmitWeeklyReview = viewModel::submitWeeklyReview,
                    onEncourageSubmission = viewModel::encourageSubmission,
                    onVerifySubmission = viewModel::verifySubmissionAsCaptain
                )
            }

            composable("fund") {
                FundScreen(
                    state = state,
                    onUpdateMonthlyIncome = viewModel::updateMonthlyIncome,
                    onResetDemoFundLedger = viewModel::resetFundLedgerToFreshStart
                )
            }

            composable("manager_console") {
                ManagerConsoleScreen(
                    state = state,
                    onBack = { navController.popBackStack() },
                    onAddMember = viewModel::addMember,
                    onRemoveMember = viewModel::removeMember,
                    onRotateCaptain = viewModel::rotateCaptain,
                    onToggleGroupFeature = viewModel::toggleGroupFeature,
                    onSetMemberFeatureOverride = viewModel::setMemberFeatureOverride,
                    onPublishMonthlyResults = viewModel::publishMonthlyResults
                )
            }
        }
    }
}
