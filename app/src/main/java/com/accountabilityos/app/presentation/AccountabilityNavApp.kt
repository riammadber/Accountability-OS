package com.accountabilityos.app.presentation

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.unit.dp
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.accountabilityos.app.worker.CloudSyncWorker
import com.accountabilityos.app.worker.DailyReminderWorker
import kotlinx.coroutines.delay
import com.accountabilityos.app.core.designsystem.*
import com.accountabilityos.app.core.strings.LocalAppStrings
import com.accountabilityos.app.data.update.AppUpdateManager
import com.accountabilityos.app.feature.fund.FundScreen
import com.accountabilityos.app.feature.goals.GoalsScreen
import com.accountabilityos.app.feature.habits.HabitsScreen
import com.accountabilityos.app.feature.group.GroupScreen
import com.accountabilityos.app.feature.group.MemberProgressDetailDialog
import com.accountabilityos.app.feature.manager.ManagerConsoleScreen
import com.accountabilityos.app.feature.manager.SuperAdminScreen
import com.accountabilityos.app.feature.onboarding.OnboardingCovenantScreen
import com.accountabilityos.app.feature.today.TodayScreen
import com.accountabilityos.app.feature.update.AppUpdateDialog
import org.koin.androidx.compose.koinViewModel
import org.koin.compose.koinInject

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
    val context = LocalContext.current
    val appContext = context.applicationContext
    val appUpdateManager: AppUpdateManager = koinInject()

    LaunchedEffect(Unit) {
        viewModel.checkForAppUpdate(manualTrigger = false)
    }

    LaunchedEffect(state.user.covenantAccepted) {
        if (state.user.covenantAccepted) {
            DailyReminderWorker.schedulePeriodicReminder(appContext)
            CloudSyncWorker.schedulePeriodicSync(appContext)
            viewModel.checkForAppUpdate(manualTrigger = false)
        }
    }

    LaunchedEffect(Unit) {
        viewModel.snackbarEvents.collect { msg ->
            snackbarHostState.showSnackbar(msg)
        }
    }

    // Live clock refresh (30s ticker + foreground resume) so midnight rollovers & countdowns stay accurate
    LaunchedEffect(Unit) {
        while (true) {
            delay(30_000L)
            viewModel.refreshClock()
        }
    }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        viewModel.refreshClock()
        viewModel.onResumeAfterInstallPermission()
        if (state.user.covenantAccepted) {
            viewModel.triggerSilentCloudSync()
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

            !state.user.covenantAccepted || state.isPasswordRecoveryReady -> {
                OnboardingCovenantScreen(
                    currentUser = state.user,
                    isSupabaseConfigured = state.isLiveSupabaseSync,
                    isAuthLoading = state.isAuthLoading,
                    otpSentForEmail = state.authOtpSentEmail,
                    unverifiedLoginEmail = state.unverifiedLoginEmail,
                    resendCooldownUntilEpochMs = state.resendCooldownUntilEpochMs,
                    authDeepLinkBannerMessage = state.authDeepLinkBannerMessage,
                    authDeepLinkErrorIsRecovery = state.authDeepLinkErrorIsRecovery,
                    isPasswordRecoveryReady = state.isPasswordRecoveryReady,
                    snackbarHostState = snackbarHostState,
                    onToggleLanguage = viewModel::toggleLanguage,
                    onSignUpWithEmailLink = viewModel::signUpWithEmailLink,
                    onResendVerificationLink = viewModel::resendSignUpVerificationLink,
                    onDismissDeepLinkBanner = viewModel::dismissAuthDeepLinkError,
                    onRequestPasswordResetLink = viewModel::requestPasswordResetLink,
                    onCompletePasswordResetAfterDeepLink = viewModel::completePasswordResetAfterDeepLink,
                    onRequestSignUpOtp = viewModel::requestSignUpOtp,
                    onCompleteSignUpWithOtp = viewModel::completeSignUpWithOtp,
                    onLoginWithPassword = viewModel::loginWithPassword,
                    onRequestPasswordResetOtp = viewModel::requestPasswordResetOtp,
                    onCompletePasswordResetWithOtp = viewModel::completePasswordResetWithOtp,
                    onClearOtpState = viewModel::clearAuthOtpState,
                    onEnterOfflineOrSolo = { name, email, code ->
                        viewModel.enterOfflineOrSolo(name, email, code)
                    },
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

        if (state.shouldShowUpdateDialog) {
            state.availableUpdate?.let { eval ->
                AppUpdateDialog(
                    evaluation = eval,
                    downloadState = state.updateDownloadState,
                    onStartDownload = viewModel::startUpdateDownload,
                    onCancelDownload = viewModel::cancelUpdateDownload,
                    onDismissForSession = viewModel::dismissUpdateForSession,
                    onOpenInstallPermissionSettings = { appUpdateManager.launchUnknownSourcesSettings(context) },
                    onLaunchInstaller = { path -> appUpdateManager.launchApkInstaller(context, path) },
                    onOpenInBrowser = { url -> appUpdateManager.openFallbackInBrowser(context, url) }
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
    var selectedTabRoute by rememberSaveable { mutableStateOf("today") }
    var showManagerConsole by rememberSaveable { mutableStateOf(false) }
    var showSuperAdminConsole by rememberSaveable { mutableStateOf(false) }
    val saveableStateHolder = rememberSaveableStateHolder()

    BackHandler(enabled = showSuperAdminConsole || showManagerConsole || selectedTabRoute != "today") {
        when {
            showSuperAdminConsole -> showSuperAdminConsole = false
            showManagerConsole -> showManagerConsole = false
            else -> selectedTabRoute = "today"
        }
    }

    val tabs = remember {
        listOf(
            BottomTabItem("today", { it.navToday }, Icons.Outlined.CalendarToday),
            BottomTabItem("goals", { it.navGoals }, Icons.Outlined.TrackChanges),
            BottomTabItem("habits", { it.navHabits }, Icons.Outlined.CheckCircleOutline),
            BottomTabItem("group", { it.navGroup }, Icons.Outlined.Groups),
            BottomTabItem("fund", { it.navFund }, Icons.Outlined.AccountBalanceWallet)
        )
    }

    val showBottomBar = !showManagerConsole && !showSuperAdminConsole
    val activeRoute = when {
        showSuperAdminConsole -> "super_admin"
        showManagerConsole -> "manager_console"
        else -> selectedTabRoute
    }

    LaunchedEffect(activeRoute) {
        if (activeRoute == "group" || activeRoute == "manager_console") {
            viewModel.triggerSilentCloudSync()
        }
    }

    // Auto-exit Manager Console immediately if user stepped down as Manager or left/was removed from group
    val isCurrentUserStillManager = state.group.isUserManager(state.user.id, state.user.isSuperAdmin)
    LaunchedEffect(isCurrentUserStillManager, state.group.isSoloMode) {
        if (showManagerConsole && (!isCurrentUserStillManager || state.group.isSoloMode)) {
            showManagerConsole = false
        }
    }

    Scaffold(
        containerColor = WarmAlabaster,
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        bottomBar = {
            if (showBottomBar) {
                Column {
                    HorizontalDivider(color = CardHairlineBorder, thickness = 1.dp)
                    NavigationBar(
                        containerColor = PureCardWhite,
                        contentColor = CharcoalInk
                    ) {
                        tabs.forEach { tab ->
                            val selected = selectedTabRoute == tab.route
                            NavigationBarItem(
                                selected = selected,
                                onClick = {
                                    showManagerConsole = false
                                    showSuperAdminConsole = false
                                    selectedTabRoute = tab.route
                                },
                                icon = {
                                    Icon(
                                        imageVector = tab.icon,
                                        contentDescription = tab.labelSelector(strings)
                                    )
                                },
                                label = { Text(tab.labelSelector(strings)) },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = ForestEmerald,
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
        }
    ) { innerPadding ->
        // Direct single-screen switch on an opaque Surface eliminates NavHost's AnimatedContent
        // ghosting/text-overlap frames completely for instant, crisp tab switching.
        Surface(
            color = WarmAlabaster,
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            saveableStateHolder.SaveableStateProvider(key = activeRoute) {
                when (activeRoute) {
                    "today" -> {
                        val liveNow by viewModel.liveClock.collectAsStateWithLifecycle()
                        val onSaveTimeLog = remember(viewModel) {
                            { dateIso: String, planned: Int, actual: Int, note: String ->
                                viewModel.saveDailyTimeTracking(planned, actual, note, dateIso)
                            }
                        }
                        val onShareUpdate = remember(viewModel) { { viewModel.shareTodayUpdate() } }
                        TodayScreen(
                            state = state,
                            onToggleLanguage = viewModel::toggleLanguage,
                            onToggleHabitDate = viewModel::toggleHabitDate,
                            onToggleHabitDay = viewModel::toggleHabitDay,
                            onLogHabitUnits = viewModel::logHabitUnits,
                            onUpdateProgramSchedule = viewModel::updateProgramSchedule,
                            onToggleTask = viewModel::toggleDailyTask,
                            onAddDailyTodo = viewModel::addDailyTodo,
                            onDeleteTask = viewModel::deleteDailyTask,
                            onUpdateWeeklyDayProgress = viewModel::updateWeeklyGoalDayProgress,
                            onAddNextWeekGoal = viewModel::addNextWeekGoal,
                            onSaveDailyTimeLog = onSaveTimeLog,
                            onShareTodayUpdate = onShareUpdate,
                            onTriggerSync = viewModel::triggerManualCloudSync,
                            liveNow = liveNow
                        )
                    }

                    "goals" -> GoalsScreen(
                        state = state,
                        onAddScopedGoal = viewModel::addScopedGoal,
                        onAddNextWeekGoal = viewModel::addNextWeekGoal,
                        onUpdateWeeklyDayProgress = viewModel::updateWeeklyGoalDayProgress,
                        onDeleteDefaultGoal = viewModel::deleteDefaultGoal,
                        onRequestGoalDeletion = viewModel::requestGoalDeletion,
                        onEditGoal = viewModel::editGoal,
                        onSelfDeleteGoal = viewModel::selfDeleteGoal,
                        onUpdateProgramSchedule = viewModel::updateProgramSchedule,
                        onDeleteDefaultLog = viewModel::deleteDefaultProgressLog,
                        onClearAllDefaults = viewModel::clearAllDefaultItems,
                        onRespondToGoalRestoreRequest = viewModel::respondToGoalRestoreRequest
                    )

                    "habits" -> HabitsScreen(
                        state = state,
                        onToggleHabitDay = viewModel::toggleHabitDay,
                        onToggleHabitDate = viewModel::toggleHabitDate,
                        onLogHabitUnits = viewModel::logHabitUnits,
                        onAddHabit = viewModel::addHabit,
                        onEditHabit = viewModel::editHabit,
                        onSelfDeleteHabit = viewModel::selfDeleteHabit,
                        onDeleteDefaultHabit = viewModel::deleteDefaultHabit,
                        onRequestHabitDeletion = viewModel::requestHabitDeletion,
                        onClearAllDefaults = viewModel::clearAllDefaultItems
                    )

                    "group" -> GroupScreen(
                        state = state,
                        onOpenManagerConsole = { showManagerConsole = true },
                        onOpenSuperAdmin = { showSuperAdminConsole = true },
                        onCreateGroup = viewModel::createNewGroup,
                        onJoinGroupByCode = viewModel::joinGroupByInviteCode,
                        onLeaveGroup = viewModel::leaveCurrentGroup,
                        onStepDownManager = viewModel::stepDownAsManager,
                        onRespondToGroupInvitation = viewModel::respondToGroupInvitation,
                        onTriggerSync = viewModel::triggerManualCloudSync,
                        onCheckForUpdate = { viewModel.checkForAppUpdate(manualTrigger = true) },
                        onSignOut = viewModel::signOut,
                        onSyncAndSignOut = viewModel::syncAndSignOut,
                        onSubmitWeeklyReview = viewModel::submitWeeklyReview,
                        onEncourageSubmission = viewModel::encourageSubmission,
                        onVerifySubmission = viewModel::verifySubmissionAsCaptain,
                        onInspectMember = viewModel::inspectMemberForManager,
                        onLockedPeerTap = viewModel::notifyPeerProgressLocked,
                        onRespondToGoalRestoreRequest = viewModel::respondToGoalRestoreRequest
                    )

                    "fund" -> FundScreen(
                        state = state,
                        onUpdateMonthlyIncome = viewModel::updateMonthlyIncome,
                        onResetDemoFundLedger = viewModel::resetFundLedgerToFreshStart
                    )

                    "manager_console" -> ManagerConsoleScreen(
                        state = state,
                        onBack = { showManagerConsole = false },
                        onRefreshSync = viewModel::triggerManualCloudSync,
                        onAddMember = viewModel::addMember,
                        onInviteOrAddMemberByEmail = viewModel::inviteOrAddMemberByEmail,
                        onCancelGroupInvitation = viewModel::cancelGroupInvitation,
                        onRemoveMember = viewModel::removeMember,
                        onRotateCaptain = viewModel::rotateCaptain,
                        onSetSubTeamCaptain = viewModel::setSubTeamCaptain,
                        onToggleGroupFeature = viewModel::toggleGroupFeature,
                        onSetMemberFeatureOverride = viewModel::setMemberFeatureOverride,
                        onPublishMonthlyResults = viewModel::publishMonthlyResults,
                        onApproveDeletionRequest = viewModel::approveDeletionRequest,
                        onRejectDeletionRequest = viewModel::rejectDeletionRequest,
                        onResolveJoinRequest = viewModel::resolveGroupJoinRequest,
                        onSetMemberManagerRole = viewModel::setMemberManagerRole,
                        onStepDownManager = viewModel::stepDownAsManager,
                        onInspectMember = viewModel::inspectMemberForManager,
                        onLockedPeerTap = viewModel::notifyPeerProgressLocked,
                        onDismissMemberInspection = viewModel::dismissMemberInspection,
                        onManagerDirectDeleteGoal = viewModel::managerDirectDeleteGoal,
                        onManagerDirectDeleteHabit = viewModel::managerDirectDeleteHabit
                    )

                    "super_admin" -> SuperAdminScreen(
                        state = state,
                        onBack = { showSuperAdminConsole = false },
                        onRefreshGroups = viewModel::loadSuperAdminGroups,
                        onApproveDeletionRequest = viewModel::approveDeletionRequest,
                        onRejectDeletionRequest = viewModel::rejectDeletionRequest,
                        onResolveJoinRequest = viewModel::resolveGroupJoinRequest,
                        onPublishAppRelease = viewModel::publishAppRelease
                    )
                }
            }
        }
    }

    state.inspectedMemberSnapshot?.let { snapshot ->
        val peerVisibilityOn = com.accountabilityos.domain.model.UnlockableFeature.PEER_PROGRESS_VISIBILITY in state.unlockedFeatures
        val canDirectDelete = isCurrentUserStillManager && peerVisibilityOn && snapshot.member.userId != state.user.id
        MemberProgressDetailDialog(
            snapshot = snapshot,
            sentRestoreRequests = state.sentGoalRestoreRequests,
            canDirectDelete = canDirectDelete,
            todayDate = state.todayDate,
            onDismiss = viewModel::dismissMemberInspection,
            onDirectDeleteGoal = viewModel::managerDirectDeleteGoal,
            onDirectDeleteHabit = viewModel::managerDirectDeleteHabit,
            onRefreshMember = viewModel::refreshInspectedMember,
            onRequestGoalRestore = viewModel::requestGoalRestore,
            onCancelGoalRestore = viewModel::cancelGoalRestoreRequest
        )
    }
}
