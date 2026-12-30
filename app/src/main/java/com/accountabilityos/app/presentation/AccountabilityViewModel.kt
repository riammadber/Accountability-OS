package com.accountabilityos.app.presentation

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.accountabilityos.app.BuildConfig
import com.accountabilityos.app.data.remote.AuthDeepLinkError
import com.accountabilityos.app.data.remote.AuthDeepLinkParser
import com.accountabilityos.app.data.update.ApkDownloadProgress
import com.accountabilityos.app.data.update.AppUpdateManager
import com.accountabilityos.domain.model.*
import com.accountabilityos.domain.repository.AccountabilityRepository
import com.accountabilityos.domain.usecase.ActiveWeeklyPlanResolution
import com.accountabilityos.domain.usecase.AppUpdateEvaluation
import com.accountabilityos.domain.usecase.AppUpdateUrlHelper
import com.accountabilityos.domain.usecase.CalculateMonthlyFundSettlementUseCase
import com.accountabilityos.domain.usecase.EvaluateAppUpdateUseCase
import com.accountabilityos.domain.usecase.EvaluateCompletionScoreUseCase
import com.accountabilityos.domain.usecase.EvaluateFeatureAccessUseCase
import com.accountabilityos.domain.usecase.EvaluateGoalFlowProgressUseCase
import com.accountabilityos.domain.usecase.GoalTimelineCalculator
import com.accountabilityos.domain.usecase.NextWeekGoalPrompt
import com.accountabilityos.domain.usecase.ResolveActiveWeeklyPlanUseCase
import com.accountabilityos.domain.usecase.ValidateGoalAndHabitRulesUseCase
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth
import java.time.temporal.ChronoUnit
import java.util.UUID

@Immutable
data class AccountabilityUiState(
    val isInitializing: Boolean = true,
    val nowDateTime: LocalDateTime = LocalDateTime.now(),
    val user: UserProfile = UserProfile(
        id = "user_tariq",
        fullName = "তারিক ইসলাম",
        email = "tariq@accountability.os",
        avatarInitials = "TI"
    ),
    val group: AccountabilityGroup = AccountabilityGroup(
        id = "group_barakah",
        name = "GoalFlow Cohort",
        description = "",
        inviteCode = "AOS-80P",
        managerUserId = "user_tariq"
    ),
    val goals: List<SmartGoal> = emptyList(),
    val scheduleSlots: List<WeeklyScheduleSlot> = emptyList(),
    val dailyProgressLogs: List<DailyProgressLog> = emptyList(),
    val dailyTasks: List<DailyTask> = emptyList(),
    val habits: List<Habit> = emptyList(),
    val weeklySubmissions: List<WeeklySubmission> = emptyList(),
    val scoreSummary: MonthlyScoreSummary = MonthlyScoreSummary(0, 0, 0, false, 0),
    val goalFlowSummary: GoalFlowProgressSummary = GoalFlowProgressSummary(),
    val goalQuotaStatus: GoalQuotaStatus = GoalQuotaStatus(),
    val weeklyPlanResolution: ActiveWeeklyPlanResolution = ResolveActiveWeeklyPlanUseCase().resolve(emptyList()),
    val timeLogs: List<DailyTimeLog> = emptyList(),
    val fundSummary: FundCycleSummary = FundCycleSummary(0L, 0L, 0L, false, emptyList()),
    val sadaqahDisbursements: List<SadaqahDisbursement> = emptyList(),
    val deletionRequests: List<DeletionRequest> = emptyList(),
    val incomingGroupInvitations: List<GroupInvitation> = emptyList(),
    val sentGroupInvitations: List<GroupInvitation> = emptyList(),
    val incomingGoalRestoreRequests: List<GoalRestoreRequest> = emptyList(),
    val sentGoalRestoreRequests: List<GoalRestoreRequest> = emptyList(),
    val encouragedSubmissionIds: Set<String> = emptySet(),
    val unlockedFeatures: Set<UnlockableFeature> = UnlockableFeature.entries.toSet(),
    val isLiveSupabaseSync: Boolean = false,
    val syncStatus: SyncStatusSummary = SyncStatusSummary(),
    val isAuthLoading: Boolean = false,
    val isGroupActionInProgress: Boolean = false,
    val authOtpSentEmail: String? = null,
    val unverifiedLoginEmail: String? = null,
    val resendCooldownUntilEpochMs: Long = 0L,
    val authDeepLinkBannerMessage: String? = null,
    val authDeepLinkErrorIsRecovery: Boolean = false,
    val isPasswordRecoveryReady: Boolean = false,
    val inspectedMemberSnapshot: MemberInspectionSnapshot? = null,
    val isInspectingMember: Boolean = false,
    val superAdminAllGroups: List<AccountabilityGroup> = emptyList(),
    val availableUpdate: AppUpdateEvaluation? = null,
    val isUpdateDialogDismissedForSession: Boolean = false,
    val updateDownloadState: ApkDownloadProgress = ApkDownloadProgress.Idle,
    val isCheckingForUpdate: Boolean = false
) {
    val shouldShowUpdateDialog: Boolean
        get() = availableUpdate != null && (!isUpdateDialogDismissedForSession || availableUpdate.isMandatory)
    val todayDate: LocalDate get() = nowDateTime.toLocalDate()
    val todayIso: String get() = todayDate.toString()
    val hasDefaultGoals: Boolean get() = goals.any { it.isDefaultSeed }
    val hasDefaultTasks: Boolean get() =
        dailyTasks.any { it.isDefaultSeed } || scheduleSlots.any { it.isDefaultSeed }
    val hasDefaultHabits: Boolean get() = habits.any { it.isDefaultSeed }
    val hasDefaultFundData: Boolean get() =
        fundSummary.entries.any { it.isDefaultSeed } || sadaqahDisbursements.any { it.isDefaultSeed }
    val pendingDeletionRequests: List<DeletionRequest> get() =
        deletionRequests.filter { it.status == DeletionRequestStatus.PENDING }
    val pendingGoalDeletionIds: Set<String> get() =
        pendingDeletionRequests.filter { it.targetType == DeletionTargetType.GOAL }.map { it.targetId }.toSet()
    val pendingHabitDeletionIds: Set<String> get() =
        pendingDeletionRequests.filter { it.targetType == DeletionTargetType.HABIT }.map { it.targetId }.toSet()
    val isSelfEditDeleteUnlocked: Boolean get() =
        group.isSoloMode || user.isSuperAdmin || UnlockableFeature.SELF_EDIT_DELETE_GOALS_HABITS in unlockedFeatures
}

class AccountabilityViewModel(
    private val repository: AccountabilityRepository,
    private val evaluateScore: EvaluateCompletionScoreUseCase,
    private val evaluateFeatureAccess: EvaluateFeatureAccessUseCase,
    private val calculateFundSettlement: CalculateMonthlyFundSettlementUseCase,
    private val evaluateGoalFlowProgress: EvaluateGoalFlowProgressUseCase = EvaluateGoalFlowProgressUseCase(),
    private val computationDispatcher: CoroutineDispatcher = Dispatchers.Default,
    private val appUpdateManager: AppUpdateManager? = null,
    private val installedVersionCode: Int = BuildConfig.VERSION_CODE
) : ViewModel() {

    private val resolveWeeklyPlanUseCase = ResolveActiveWeeklyPlanUseCase()
    private val rulesValidatorUseCase = ValidateGoalAndHabitRulesUseCase()
    private val evaluateAppUpdateUseCase = EvaluateAppUpdateUseCase()
    private var updateDownloadJob: kotlinx.coroutines.Job? = null

    private val _snackbarEvents = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val snackbarEvents: SharedFlow<String> = _snackbarEvents.asSharedFlow()

    private val _clockNow = MutableStateFlow(LocalDateTime.now())
    /** Minute-accurate clock collected ONLY by TodayScreen for midnight-cutoff countdowns (OPT-06). */
    val liveClock: StateFlow<LocalDateTime> = _clockNow.asStateFlow()
    private val _todayDateFlow: Flow<LocalDate> = _clockNow
        .map { it.toLocalDate() }
        .distinctUntilChanged()

    private var lastSilentSyncEpochMs: Long = 0L
    private val _encouragedIds = MutableStateFlow<Set<String>>(emptySet())
    private val _uiOverlay = MutableStateFlow(AuthAndAdminOverlay())

    private data class AuthAndAdminOverlay(
        val isAuthLoading: Boolean = false,
        val isSyncingNow: Boolean = false,
        val isGroupActionInProgress: Boolean = false,
        val lastSyncedLabel: String = "",
        val authOtpSentEmail: String? = null,
        val unverifiedLoginEmail: String? = null,
        val resendCooldownUntilEpochMs: Long = 0L,
        val inspectedMemberSnapshot: MemberInspectionSnapshot? = null,
        val isInspectingMember: Boolean = false,
        val superAdminAllGroups: List<AccountabilityGroup> = emptyList(),
        val availableUpdate: AppUpdateEvaluation? = null,
        val isUpdateDialogDismissedForSession: Boolean = false,
        val updateDownloadState: ApkDownloadProgress = ApkDownloadProgress.Idle,
        val isCheckingForUpdate: Boolean = false
    )

    private fun launchGuardedGroupAction(block: suspend () -> Unit) {
        if (_uiOverlay.value.isGroupActionInProgress) return
        viewModelScope.launch {
            _uiOverlay.update { it.copy(isGroupActionInProgress = true) }
            try {
                block()
            } finally {
                _uiOverlay.update { it.copy(isGroupActionInProgress = false) }
            }
        }
    }

    private suspend fun refreshSuperAdminGroupsIfAuthorized() {
        if (!uiState.value.user.isSuperAdmin) return
        repository.fetchAllGroupsForSuperAdmin()
            .onSuccess { list ->
                _uiOverlay.update { it.copy(superAdminAllGroups = list) }
            }
    }

    fun refreshClock() {
        val now = LocalDateTime.now()
        val prev = _clockNow.value
        if (now.truncatedTo(ChronoUnit.MINUTES) != prev.truncatedTo(ChronoUnit.MINUTES)) {
            _clockNow.value = now
        }
    }

    private suspend fun emitLocalized(bn: String, en: String) {
        val isBn = uiState.value.user.preferredLanguage == AppLanguage.BANGLA
        _snackbarEvents.emit(if (isBn) bn else en)
    }

    private val coreStream = combine(
        repository.observeCurrentUser(),
        repository.observeActiveGroup(),
        repository.observeGoals(),
        repository.observeDailyTasks(),
        repository.observeHabits()
    ) { user, group, goals, tasks, habits ->
        CoreBundle(user, group, goals, tasks, habits)
    }

    private val secondaryStream = combine(
        repository.observeScheduleSlots(),
        repository.observeDailyProgressLogs(),
        repository.observeTimeLogs(),
        repository.observeDeletionRequests(),
        _todayDateFlow
    ) { slots, logs, timeLogs, deletionRequests, today ->
        SecondaryBundle(slots, logs, timeLogs, deletionRequests, today)
    }

    private val groupExtrasStream = combine(
        repository.observeWeeklySubmissions(),
        repository.observeFundEntries(),
        repository.observeSadaqahDisbursements(),
        repository.observePendingOutboxCount(),
        _encouragedIds
    ) { submissions, fundEntries, sadaqahList, outboxCount, encouragedIds ->
        GroupExtrasBundle(submissions, fundEntries, sadaqahList, outboxCount, encouragedIds)
    }

    private data class AuthSignalsBundle(
        val isRecoveryReady: Boolean,
        val deepLinkError: AuthDeepLinkErrorEvent?,
        val incomingInvitations: List<GroupInvitation>,
        val sentInvitations: List<GroupInvitation>,
        val incomingRestoreRequests: List<GoalRestoreRequest> = emptyList(),
        val sentRestoreRequests: List<GoalRestoreRequest> = emptyList()
    )

    private val authSignalsStream = combine(
        combine(
            repository.observePendingPasswordRecovery(),
            repository.observeAuthDeepLinkError(),
            repository.observeIncomingGroupInvitations(),
            repository.observeSentGroupInvitations()
        ) { isRecoveryReady, deepLinkError, incomingInvitations, sentInvitations ->
            AuthSignalsBundle(isRecoveryReady, deepLinkError, incomingInvitations, sentInvitations)
        },
        repository.observeIncomingGoalRestoreRequests(),
        repository.observeSentGoalRestoreRequests()
    ) { base, incomingRestores, sentRestores ->
        base.copy(
            incomingRestoreRequests = incomingRestores,
            sentRestoreRequests = sentRestores
        )
    }

    val uiState: StateFlow<AccountabilityUiState> = combine(
        coreStream,
        secondaryStream,
        groupExtrasStream,
        _uiOverlay,
        authSignalsStream
    ) { core, secondary, extras, overlay, authSignals ->
        val isRecoveryReady = authSignals.isRecoveryReady
        val deepLinkError = authSignals.deepLinkError
        val meMember = core.group.members.firstOrNull { it.userId == core.user.id }
            ?: GroupMember(
                id = "member_tariq",
                groupId = core.group.id,
                subTeamId = "team_alfajr",
                userId = core.user.id,
                fullName = core.user.fullName,
                avatarInitials = core.user.avatarInitials,
                role = MemberRole.MEMBER
            )

        val today = secondary.today
        val ymPrefix = YearMonth.from(today).toString()
        val currentMonthTasks = core.tasks
            .filter { it.scheduledDateIso.startsWith(ymPrefix) }

        val todayIso = today.toString()
        val todayTimeLog = secondary.timeLogs.firstOrNull { it.dateIso == todayIso }
        val weeklyPlanResolution = resolveWeeklyPlanUseCase.resolve(core.goals, todayIso)
        val activeGoalsForFlow = weeklyPlanResolution.scoringGoalsForGoalFlow.ifEmpty {
            evaluateGoalFlowProgress.activeGoalsForFlow(core.goals)
        }
        val goalFlowSummary = evaluateGoalFlowProgress.evaluate(
            weeklyOrActiveGoals = activeGoalsForFlow,
            habits = core.habits,
            todayTimeLog = todayTimeLog,
            today = today,
            effectiveStartDate = core.user.effectiveScoringStartDate(today)
        )
        val goalQuotaStatus = rulesValidatorUseCase.evaluateGoalQuota(core.goals)

        val dynamicFundEntries = calculateFundSettlement.rebindEntriesToIncome(
            entries = extras.fundEntries,
            monthlyIncomeBdt = core.user.privateMonthlyIncomeBdt
        )

        AccountabilityUiState(
            isInitializing = false,
            nowDateTime = today.atStartOfDay(),
            user = core.user,
            group = core.group.copy(
                currentMonthIndexInCycle = core.user.personalCycleMonthIndex(today),
                currentDayOfMonth = today.dayOfMonth,
                totalDaysInMonth = YearMonth.from(today).lengthOfMonth()
            ),
            goals = core.goals,
            scheduleSlots = secondary.slots,
            dailyProgressLogs = secondary.progressLogs,
            dailyTasks = core.tasks,
            habits = core.habits,
            weeklySubmissions = extras.submissions,
            scoreSummary = evaluateScore(currentMonthTasks),
            goalFlowSummary = goalFlowSummary,
            goalQuotaStatus = goalQuotaStatus,
            weeklyPlanResolution = weeklyPlanResolution,
            timeLogs = secondary.timeLogs,
            fundSummary = calculateFundSettlement.summarizeSixMonthCycle(
                entries = dynamicFundEntries,
                memberStatus = meMember.status
            ),
            sadaqahDisbursements = extras.sadaqahList,
            deletionRequests = secondary.deletionRequests,
            incomingGroupInvitations = authSignals.incomingInvitations,
            sentGroupInvitations = authSignals.sentInvitations,
            incomingGoalRestoreRequests = authSignals.incomingRestoreRequests,
            sentGoalRestoreRequests = authSignals.sentRestoreRequests,
            encouragedSubmissionIds = extras.encouragedIds,
            unlockedFeatures = evaluateFeatureAccess.unlockedFeaturesFor(core.group, meMember),
            isLiveSupabaseSync = repository.isLiveSupabaseConfigured(),
            syncStatus = SyncStatusSummary(
                isCloudConfigured = repository.isLiveSupabaseConfigured(),
                isSyncingNow = overlay.isSyncingNow,
                pendingOutboxCount = extras.outboxCount,
                lastSyncedLabel = overlay.lastSyncedLabel
            ),
            isAuthLoading = overlay.isAuthLoading,
            isGroupActionInProgress = overlay.isGroupActionInProgress,
            authOtpSentEmail = overlay.authOtpSentEmail,
            unverifiedLoginEmail = overlay.unverifiedLoginEmail,
            resendCooldownUntilEpochMs = overlay.resendCooldownUntilEpochMs,
            authDeepLinkBannerMessage = deepLinkError?.let { ev ->
                AuthDeepLinkParser.formatUserNotice(
                    err = AuthDeepLinkError(
                        errorCode = ev.errorCode,
                        description = ev.description,
                        isExpiredOrInvalid = ev.isExpiredOrInvalid,
                        isRecovery = ev.isRecovery
                    ),
                    isBangla = core.user.preferredLanguage == AppLanguage.BANGLA
                )
            },
            authDeepLinkErrorIsRecovery = deepLinkError?.isRecovery == true,
            isPasswordRecoveryReady = isRecoveryReady,
            inspectedMemberSnapshot = overlay.inspectedMemberSnapshot,
            isInspectingMember = overlay.isInspectingMember,
            superAdminAllGroups = overlay.superAdminAllGroups,
            availableUpdate = overlay.availableUpdate,
            isUpdateDialogDismissedForSession = overlay.isUpdateDialogDismissedForSession,
            updateDownloadState = overlay.updateDownloadState,
            isCheckingForUpdate = overlay.isCheckingForUpdate
        )
    }
        .distinctUntilChanged()
        .flowOn(computationDispatcher)
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = AccountabilityUiState()
        )

    private data class CoreBundle(
        val user: UserProfile,
        val group: AccountabilityGroup,
        val goals: List<SmartGoal>,
        val tasks: List<DailyTask>,
        val habits: List<Habit>
    )

    private data class SecondaryBundle(
        val slots: List<WeeklyScheduleSlot>,
        val progressLogs: List<DailyProgressLog>,
        val timeLogs: List<DailyTimeLog>,
        val deletionRequests: List<DeletionRequest>,
        val today: LocalDate
    )

    private data class GroupExtrasBundle(
        val submissions: List<WeeklySubmission>,
        val fundEntries: List<MonthlyFundEntry>,
        val sadaqahList: List<SadaqahDisbursement>,
        val outboxCount: Int,
        val encouragedIds: Set<String>
    )

    fun toggleLanguage() {
        viewModelScope.launch {
            val next = if (uiState.value.user.preferredLanguage == AppLanguage.BANGLA) {
                AppLanguage.ENGLISH
            } else {
                AppLanguage.BANGLA
            }
            repository.setLanguage(next)
        }
    }

    fun acceptCovenant(fullName: String, email: String, monthlyIncomeBdt: Long) {
        viewModelScope.launch {
            repository.acceptCovenantAndSignIn(fullName, email, monthlyIncomeBdt)
            _snackbarEvents.emit("আলহামদুলিল্লাহ! অঙ্গীকারনামা গৃহীত হয়েছে।")
        }
    }

    fun updateMonthlyIncome(monthlyIncomeBdt: Long) {
        viewModelScope.launch {
            repository.updatePrivateMonthlyIncome(monthlyIncomeBdt)
                .onSuccess { _snackbarEvents.emit("মাসিক আয় ও ফান্ড হিসাব আপডেট হয়েছে ✓") }
        }
    }

    fun updateProgramSchedule(
        trialStartDateIso: String?,
        trialEndDateIso: String?,
        programStartDateIso: String?
    ) {
        viewModelScope.launch {
            val isTrialActive = !trialStartDateIso.isNullOrBlank() && !trialEndDateIso.isNullOrBlank()
            repository.updateProgramSchedule(trialStartDateIso, trialEndDateIso, programStartDateIso)
                .onSuccess {
                    if (isTrialActive) {
                        emitLocalized(
                            "ট্রায়াল পিরিয়ড সংরক্ষিত হয়েছে ✓",
                            "Trial period saved ✓"
                        )
                    } else {
                        emitLocalized(
                            "ট্রায়াল পিরিয়ড বন্ধ করা হয়েছে ✓",
                            "Trial period turned off ✓"
                        )
                    }
                }
                .onFailure { _snackbarEvents.emit(friendlyError(it, "ট্রায়াল সময়সূচি সেভ করা যায়নি")) }
        }
    }

    fun editGoal(
        goalId: String,
        title: String,
        targetValue: Double,
        unit: String,
        priorityRank: GoalPriorityRank
    ) {
        viewModelScope.launch {
            repository.editGoal(goalId, title, targetValue, unit, priorityRank)
                .onSuccess { emitLocalized("গোল আপডেট হয়েছে ✓", "Goal updated ✓") }
                .onFailure { _snackbarEvents.emit(friendlyError(it, "গোল আপডেট করা যায়নি")) }
        }
    }

    fun selfDeleteGoal(goalId: String) {
        viewModelScope.launch {
            repository.selfDeleteGoal(goalId)
                .onSuccess { emitLocalized("গোল মুছে ফেলা হয়েছে ✓", "Goal deleted ✓") }
                .onFailure { _snackbarEvents.emit(friendlyError(it, "গোল ডিলিট করা যায়নি")) }
        }
    }

    fun editHabit(habit: Habit) {
        viewModelScope.launch {
            repository.editHabit(habit)
                .onSuccess { emitLocalized("অভ্যাস আপডেট হয়েছে ✓", "Habit updated ✓") }
                .onFailure { _snackbarEvents.emit(friendlyError(it, "অভ্যাস আপডেট করা যায়নি")) }
        }
    }

    fun logHabitUnits(habitId: String, targetDateIso: String, units: Double) {
        viewModelScope.launch {
            repository.logHabitUnits(habitId, targetDateIso, units)
                .onFailure { _snackbarEvents.emit(friendlyError(it, "অভ্যাস আপডেট করা যায়নি")) }
        }
    }

    fun selfDeleteHabit(habitId: String) {
        viewModelScope.launch {
            repository.selfDeleteHabit(habitId)
                .onSuccess { emitLocalized("অভ্যাস মুছে ফেলা হয়েছে ✓", "Habit deleted ✓") }
                .onFailure { _snackbarEvents.emit(friendlyError(it, "অভ্যাস ডিলিট করা যায়নি")) }
        }
    }

    fun resetFundLedgerToFreshStart() {
        viewModelScope.launch {
            repository.resetFundLedgerToFreshCycle()
                .onSuccess { _snackbarEvents.emit("ডেমো ফান্ড মুছে ১ম মাস থেকে নতুন সাইকেল শুরু হয়েছে ✓") }
        }
    }

    fun toggleDailyTask(taskId: String) {
        viewModelScope.launch {
            repository.toggleDailyTask(taskId)
                .onFailure { _snackbarEvents.emit(friendlyError(it, "আপডেট করা যায়নি")) }
        }
    }

    fun deleteDailyTask(taskId: String) {
        viewModelScope.launch {
            repository.deleteDailyTask(taskId)
                .onSuccess { _snackbarEvents.emit("To-Do মুছে ফেলা হয়েছে ✓") }
                .onFailure { _snackbarEvents.emit(friendlyError(it, "ডিলিট করা যায়নি")) }
        }
    }

    fun deleteDefaultDailyTask(taskId: String) {
        viewModelScope.launch {
            repository.deleteDefaultDailyTask(taskId)
                .onSuccess { _snackbarEvents.emit("ডিফল্ট টাস্ক মুছে ফেলা হয়েছে ✓") }
                .onFailure { _snackbarEvents.emit(friendlyError(it, "ডিলিট করা যায়নি")) }
        }
    }

    fun requestGoalDeletion(goalId: String, reason: String = "") {
        viewModelScope.launch {
            repository.requestItemDeletion(DeletionTargetType.GOAL, goalId, reason)
                .onFailure { _snackbarEvents.emit(friendlyError(it, "ডিলিট আবেদন পাঠানো যায়নি")) }
        }
    }

    fun requestHabitDeletion(habitId: String, reason: String = "") {
        viewModelScope.launch {
            repository.requestItemDeletion(DeletionTargetType.HABIT, habitId, reason)
                .onFailure { _snackbarEvents.emit(friendlyError(it, "ডিলিট আবেদন পাঠানো যায়নি")) }
        }
    }

    fun approveDeletionRequest(requestId: String) {
        launchGuardedGroupAction {
            repository.approveDeletionRequest(requestId)
                .onSuccess {
                    _snackbarEvents.emit("ডিলিট অনুমোদন সম্পন্ন ও আইটেম মুছে ফেলা হয়েছে ✓")
                    refreshSuperAdminGroupsIfAuthorized()
                }
                .onFailure { _snackbarEvents.emit(friendlyError(it, "অনুমোদন ব্যর্থ")) }
        }
    }

    fun rejectDeletionRequest(requestId: String) {
        launchGuardedGroupAction {
            repository.rejectDeletionRequest(requestId)
                .onSuccess {
                    _snackbarEvents.emit("ডিলিট আবেদন প্রত্যাখ্যান করা হয়েছে")
                    refreshSuperAdminGroupsIfAuthorized()
                }
                .onFailure { _snackbarEvents.emit(friendlyError(it, "প্রত্যাখ্যান ব্যর্থ")) }
        }
    }

    fun managerDirectDeleteGoal(goalId: String) {
        viewModelScope.launch {
            repository.managerDirectDeleteGoal(goalId)
                .onSuccess {
                    _uiOverlay.value.inspectedMemberSnapshot?.let { snap ->
                        _uiOverlay.update {
                            it.copy(inspectedMemberSnapshot = snap.copy(goals = snap.goals.filterNot { g -> g.id == goalId }))
                        }
                    }
                    _snackbarEvents.emit("অ্যাডমিন এক্সেসে গোল ডিলিট করা হয়েছে ✓")
                }
                .onFailure { _snackbarEvents.emit(friendlyError(it, "ডিলিট ব্যর্থ")) }
        }
    }

    fun managerDirectDeleteHabit(habitId: String) {
        viewModelScope.launch {
            repository.managerDirectDeleteHabit(habitId)
                .onSuccess {
                    _uiOverlay.value.inspectedMemberSnapshot?.let { snap ->
                        _uiOverlay.update {
                            it.copy(inspectedMemberSnapshot = snap.copy(habits = snap.habits.filterNot { h -> h.id == habitId }))
                        }
                    }
                    _snackbarEvents.emit("অ্যাডমিন এক্সেসে অভ্যাস ডিলিট করা হয়েছে ✓")
                }
                .onFailure { _snackbarEvents.emit(friendlyError(it, "ডিলিট ব্যর্থ")) }
        }
    }

    fun deleteDefaultGoal(goalId: String) {
        viewModelScope.launch {
            repository.deleteDefaultGoal(goalId)
                .onSuccess { _snackbarEvents.emit("ডিফল্ট গোল মুছে ফেলা হয়েছে ✓") }
                .onFailure { _snackbarEvents.emit(friendlyError(it, "ডিলিট করা যায়নি")) }
        }
    }

    fun deleteDefaultHabit(habitId: String) {
        viewModelScope.launch {
            repository.deleteDefaultHabit(habitId)
                .onSuccess { _snackbarEvents.emit("ডিফল্ট অভ্যাস মুছে ফেলা হয়েছে ✓") }
                .onFailure { _snackbarEvents.emit(friendlyError(it, "ডিলিট করা যায়নি")) }
        }
    }

    fun clearAllDefaultItems() {
        viewModelScope.launch {
            repository.clearAllDefaultSeedItems()
                .onSuccess { _snackbarEvents.emit("সব বাই-ডিফল্ট উদাহরণ মুছে ফেলা হয়েছে ✓") }
        }
    }

    fun addLinkedDailyTask(
        title: String,
        weeklyGoal: SmartGoal,
        priorityRank: GoalPriorityRank
    ) {
        addDailyTodo(
            title = title,
            weeklyGoal = weeklyGoal,
            priorityRank = priorityRank,
            scheduledDateIso = LocalDate.now().toString()
        )
    }

    fun addDailyTodo(
        title: String,
        weeklyGoal: SmartGoal?,
        priorityRank: GoalPriorityRank,
        scheduledDateIso: String = LocalDate.now().toString()
    ) {
        viewModelScope.launch {
            val task = DailyTask(
                id = UUID.randomUUID().toString(),
                userId = uiState.value.user.id,
                groupId = uiState.value.group.id,
                weeklyGoalId = weeklyGoal?.id ?: "GENERAL",
                weeklyGoalTitle = weeklyGoal?.title ?: if (uiState.value.user.preferredLanguage == AppLanguage.BANGLA) {
                    "সাধারণ দৈনিক To-Do"
                } else {
                    "General Daily To-Do"
                },
                lifePriority = weeklyGoal?.lifePriority ?: LifePriority.SELF_GROWTH,
                priorityRank = priorityRank,
                scheduledDateIso = scheduledDateIso,
                title = title.trim()
            )
            repository.createDailyTask(task)
                .onSuccess { emitLocalized("নতুন To-Do যুক্ত হয়েছে ✓", "New To-Do added ✓") }
                .onFailure { _snackbarEvents.emit(friendlyError(it, "টাস্ক যোগ করা যায়নি")) }
        }
    }

    fun addGoalCascade(
        title: String,
        unit: String,
        sixMonthTarget: Double,
        quarterTarget: Double,
        monthlyTarget: Double,
        weeklyTarget: Double,
        lifePriority: LifePriority,
        priorityRank: GoalPriorityRank
    ) {
        addScopedGoal(
            title = title,
            unit = unit,
            creationScope = GoalCreationScope.FULL_CASCADE,
            sixMonthTarget = sixMonthTarget,
            quarterTarget = quarterTarget,
            monthlyTarget = monthlyTarget,
            weeklyTarget = weeklyTarget,
            lifePriority = lifePriority,
            priorityRank = priorityRank
        )
    }

    fun addScopedGoal(
        title: String,
        unit: String,
        creationScope: GoalCreationScope,
        sixMonthTarget: Double?,
        quarterTarget: Double?,
        monthlyTarget: Double?,
        weeklyTarget: Double?,
        lifePriority: LifePriority,
        priorityRank: GoalPriorityRank,
        startDateIso: String = uiState.value.todayIso
    ) {
        viewModelScope.launch {
            val cleanTitle = title.trim()
            val cleanUnit = unit.trim().ifBlank { "টি" }
            if (cleanTitle.isBlank()) {
                _snackbarEvents.emit("গোলের নাম লিখুন")
                return@launch
            }

            val currentUser = uiState.value.user
            val userId = currentUser.id
            val groupId = uiState.value.group.id
            val isBangla = currentUser.preferredLanguage == AppLanguage.BANGLA
            val todayDate = uiState.value.todayDate
            val parsedStart = startDateIso.trim()
                .takeIf { it.isNotBlank() }
                ?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
                ?.let { picked -> if (picked.isBefore(todayDate)) todayDate else picked }
                ?: todayDate
            val isFutureStart = parsedStart.isAfter(todayDate)
            val calculator = GoalTimelineCalculator()
            val dates = calculator.computeCascadeDates(parsedStart.toString())
            val effectiveWeeklyStartIso = if (isFutureStart) dates.startDateIso else dates.weeklyStartDateIso
            val weekPeriodLabel = if (isBangla) dates.initialWeekPeriodLabelBn else dates.initialWeekPeriodLabelEn
            val monthPeriodLabel = calculator.formatMonthYearLabel(dates.startDateIso, isBangla)
            val fmt = com.accountabilityos.domain.usecase.DecimalInputHelper
            val rulesValidator = com.accountabilityos.domain.usecase.ValidateGoalAndHabitRulesUseCase()

            val hadNoCustomSixMonthGoal = uiState.value.goals.none {
                !it.isDefaultSeed && it.horizon == GoalHorizon.SIX_MONTH
            }

            val goalsToSave: List<SmartGoal> = when (creationScope) {
                GoalCreationScope.FULL_CASCADE -> {
                    val targets = rulesValidator.resolveCascadeTargets(
                        sixMonthInput = sixMonthTarget,
                        quarterInput = quarterTarget,
                        monthlyInput = monthlyTarget,
                        weeklyInput = weeklyTarget
                    )
                    if (targets == null) {
                        _snackbarEvents.emit("অন্তত সাপ্তাহিক লক্ষ্য সংখ্যা সঠিকভাবে লিখুন")
                        return@launch
                    }
                    val id6m = UUID.randomUUID().toString()
                    val idQ = UUID.randomUUID().toString()
                    val idM = UUID.randomUUID().toString()
                    val idW = UUID.randomUUID().toString()
                    listOf(
                        SmartGoal(
                            id = id6m,
                            userId = userId,
                            groupId = groupId,
                            parentGoalId = null,
                            horizon = GoalHorizon.SIX_MONTH,
                            lifePriority = lifePriority,
                            priorityRank = priorityRank,
                            periodLabel = "৬ মাস",
                            title = cleanTitle,
                            measurableMetric = "${fmt.formatGoalNumber(targets.sixMonth)} $cleanUnit",
                            targetValue = targets.sixMonth,
                            currentValue = 0.0,
                            unit = cleanUnit,
                            startDateIso = dates.startDateIso,
                            dueDateIso = dates.sixMonthDueDateIso
                        ),
                        SmartGoal(
                            id = idQ,
                            userId = userId,
                            groupId = groupId,
                            parentGoalId = id6m,
                            horizon = GoalHorizon.QUARTERLY,
                            lifePriority = lifePriority,
                            priorityRank = priorityRank,
                            periodLabel = "কোয়ার্টার ১",
                            title = cleanTitle,
                            measurableMetric = "${fmt.formatGoalNumber(targets.quarter)} $cleanUnit",
                            targetValue = targets.quarter,
                            currentValue = 0.0,
                            unit = cleanUnit,
                            startDateIso = dates.startDateIso,
                            dueDateIso = dates.quarterlyDueDateIso
                        ),
                        SmartGoal(
                            id = idM,
                            userId = userId,
                            groupId = groupId,
                            parentGoalId = idQ,
                            horizon = GoalHorizon.MONTHLY,
                            lifePriority = lifePriority,
                            priorityRank = priorityRank,
                            periodLabel = monthPeriodLabel,
                            title = cleanTitle,
                            measurableMetric = "${fmt.formatGoalNumber(targets.monthly)} $cleanUnit",
                            targetValue = targets.monthly,
                            currentValue = 0.0,
                            unit = cleanUnit,
                            startDateIso = dates.startDateIso,
                            dueDateIso = dates.monthlyDueDateIso
                        ),
                        SmartGoal(
                            id = idW,
                            userId = userId,
                            groupId = groupId,
                            parentGoalId = idM,
                            horizon = GoalHorizon.WEEKLY,
                            lifePriority = lifePriority,
                            priorityRank = priorityRank,
                            periodLabel = weekPeriodLabel,
                            title = cleanTitle,
                            measurableMetric = "${fmt.formatGoalNumber(targets.weekly)} $cleanUnit",
                            targetValue = targets.weekly,
                            currentValue = 0.0,
                            unit = cleanUnit,
                            startDateIso = effectiveWeeklyStartIso,
                            dueDateIso = dates.weeklyDueDateIso
                        )
                    )
                }

                GoalCreationScope.QUARTERLY_ONLY -> {
                    val q = quarterTarget?.takeIf { it > 0.0 }
                    if (q == null) {
                        _snackbarEvents.emit("৩ মাসের (কোয়ার্টার) লক্ষ্য সংখ্যা সঠিকভাবে লিখুন")
                        return@launch
                    }
                    val idQ = UUID.randomUUID().toString()
                    val mTarget = monthlyTarget?.takeIf { it > 0.0 } ?: fmt.roundTo2(q / 3.0)
                    val wTarget = weeklyTarget?.takeIf { it > 0.0 } ?: fmt.roundTo2(mTarget / 4.0)
                    val idM = UUID.randomUUID().toString()
                    val idW = UUID.randomUUID().toString()
                    listOf(
                        SmartGoal(
                            id = idQ,
                            userId = userId,
                            groupId = groupId,
                            parentGoalId = null,
                            horizon = GoalHorizon.QUARTERLY,
                            lifePriority = lifePriority,
                            priorityRank = priorityRank,
                            periodLabel = if (isBangla) "কোয়ার্টার (৩ মাস)" else "Quarter (3M)",
                            title = cleanTitle,
                            measurableMetric = "${fmt.formatGoalNumber(q)} $cleanUnit",
                            targetValue = fmt.roundTo2(q),
                            currentValue = 0.0,
                            unit = cleanUnit,
                            startDateIso = dates.startDateIso,
                            dueDateIso = dates.quarterlyDueDateIso
                        ),
                        SmartGoal(
                            id = idM,
                            userId = userId,
                            groupId = groupId,
                            parentGoalId = idQ,
                            horizon = GoalHorizon.MONTHLY,
                            lifePriority = lifePriority,
                            priorityRank = priorityRank,
                            periodLabel = monthPeriodLabel,
                            title = cleanTitle,
                            measurableMetric = "${fmt.formatGoalNumber(mTarget)} $cleanUnit",
                            targetValue = fmt.roundTo2(mTarget),
                            currentValue = 0.0,
                            unit = cleanUnit,
                            startDateIso = dates.startDateIso,
                            dueDateIso = dates.monthlyDueDateIso
                        ),
                        SmartGoal(
                            id = idW,
                            userId = userId,
                            groupId = groupId,
                            parentGoalId = idM,
                            horizon = GoalHorizon.WEEKLY,
                            lifePriority = lifePriority,
                            priorityRank = priorityRank,
                            periodLabel = weekPeriodLabel,
                            title = cleanTitle,
                            measurableMetric = "${fmt.formatGoalNumber(wTarget)} $cleanUnit",
                            targetValue = fmt.roundTo2(wTarget),
                            currentValue = 0.0,
                            unit = cleanUnit,
                            startDateIso = effectiveWeeklyStartIso,
                            dueDateIso = dates.weeklyDueDateIso
                        )
                    )
                }

                GoalCreationScope.WEEKLY_ONLY -> {
                    val w = weeklyTarget?.takeIf { it > 0.0 }
                    if (w == null) {
                        _snackbarEvents.emit("সাপ্তাহিক লক্ষ্য সংখ্যা সঠিকভাবে লিখুন")
                        return@launch
                    }
                    listOf(
                        SmartGoal(
                            id = UUID.randomUUID().toString(),
                            userId = userId,
                            groupId = groupId,
                            parentGoalId = null,
                            horizon = GoalHorizon.WEEKLY,
                            lifePriority = lifePriority,
                            priorityRank = priorityRank,
                            periodLabel = weekPeriodLabel,
                            title = cleanTitle,
                            measurableMetric = "${fmt.formatGoalNumber(w)} $cleanUnit",
                            targetValue = fmt.roundTo2(w),
                            currentValue = 0.0,
                            unit = cleanUnit,
                            startDateIso = effectiveWeeklyStartIso,
                            dueDateIso = dates.weeklyDueDateIso
                        )
                    )
                }

                GoalCreationScope.MONTHLY_ONLY -> {
                    val m = monthlyTarget?.takeIf { it > 0.0 }
                    if (m == null) {
                        _snackbarEvents.emit("মাসিক লক্ষ্য সংখ্যা সঠিকভাবে লিখুন")
                        return@launch
                    }
                    listOf(
                        SmartGoal(
                            id = UUID.randomUUID().toString(),
                            userId = userId,
                            groupId = groupId,
                            parentGoalId = null,
                            horizon = GoalHorizon.MONTHLY,
                            lifePriority = lifePriority,
                            priorityRank = priorityRank,
                            periodLabel = monthPeriodLabel,
                            title = cleanTitle,
                            measurableMetric = "${fmt.formatGoalNumber(m)} $cleanUnit",
                            targetValue = fmt.roundTo2(m),
                            currentValue = 0.0,
                            unit = cleanUnit,
                            startDateIso = dates.startDateIso,
                            dueDateIso = dates.monthlyDueDateIso
                        )
                    )
                }
            }

            val startDateNote = if (isFutureStart) {
                val pretty = calculator.formatDateLabel(dates.startDateIso, isBangla)
                if (isBangla) " ($pretty থেকে শুরু)" else " (Starts $pretty)"
            } else ""
            val successMsg = when (creationScope) {
                GoalCreationScope.FULL_CASCADE -> if (isBangla) {
                    "৬ মাস, কোয়ার্টার, মাসিক ও সাপ্তাহিক লক্ষ্য একসাথে সেট হয়েছে$startDateNote ✓"
                } else {
                    "6-Month, Quarterly, Monthly & Weekly goals saved$startDateNote ✓"
                }
                GoalCreationScope.QUARTERLY_ONLY -> if (isBangla) {
                    "কোয়ার্টার (৩ মাস), মাসিক ও সাপ্তাহিক লক্ষ্য সেট হয়েছে$startDateNote ✓"
                } else {
                    "Quarterly (3M), Monthly & Weekly goals saved$startDateNote ✓"
                }
                GoalCreationScope.WEEKLY_ONLY -> if (isBangla) {
                    "শুধু সাপ্তাহিক গোল সংরক্ষণ হয়েছে$startDateNote ✓"
                } else {
                    "Weekly goal saved$startDateNote ✓"
                }
                GoalCreationScope.MONTHLY_ONLY -> if (isBangla) {
                    "শুধু মাসিক গোল সংরক্ষণ হয়েছে$startDateNote ✓"
                } else {
                    "Monthly goal saved$startDateNote ✓"
                }
            }
            repository.createGoalCascade(goalsToSave)
                .onSuccess {
                    if (creationScope == GoalCreationScope.FULL_CASCADE &&
                        (currentUser.programStartDateIso.isNullOrBlank() || hadNoCustomSixMonthGoal)
                    ) {
                        repository.updateProgramSchedule(
                            trialStartDateIso = currentUser.trialStartDateIso,
                            trialEndDateIso = currentUser.trialEndDateIso,
                            programStartDateIso = dates.startDateIso
                        )
                    }
                    _snackbarEvents.emit(successMsg)
                }
                .onFailure { _snackbarEvents.emit(friendlyError(it, "গোল সংরক্ষণ ব্যর্থ")) }
        }
    }

    /**
     * B-07: Progressive Week-by-Week Goal Creation (Week 2, Week 3, Week 4, or Month 2 Week 1)
     * linked under an existing Monthly parent without consuming extra slots from the 6-goal quota.
     */
    fun addNextWeekGoal(
        prompt: NextWeekGoalPrompt,
        customTitle: String,
        weeklyTarget: Double
    ) {
        viewModelScope.launch {
            val isBangla = uiState.value.user.preferredLanguage == AppLanguage.BANGLA
            val cleanTitle = customTitle.trim().ifBlank { prompt.monthlyGoal.title }
            val cleanTarget = com.accountabilityos.domain.usecase.DecimalInputHelper.roundTo2(weeklyTarget)
            if (cleanTarget <= 0.0) {
                emitLocalized(
                    bn = "সাপ্তাহিক লক্ষ্য ০-এর বেশি হতে হবে",
                    en = "Weekly target must be greater than 0"
                )
                return@launch
            }
            val calc = GoalTimelineCalculator()
            val periodLabel = calc.formatPeriodRangeLabel(prompt.timeline, isBangla)
            val newWeeklyGoal = SmartGoal(
                id = UUID.randomUUID().toString(),
                userId = uiState.value.user.id,
                groupId = uiState.value.group.id,
                parentGoalId = prompt.monthlyGoal.id,
                horizon = GoalHorizon.WEEKLY,
                lifePriority = prompt.monthlyGoal.lifePriority,
                priorityRank = prompt.monthlyGoal.priorityRank,
                periodLabel = periodLabel,
                title = cleanTitle,
                measurableMetric = "${com.accountabilityos.domain.usecase.DecimalInputHelper.formatGoalNumber(cleanTarget)} ${prompt.monthlyGoal.unit}",
                targetValue = cleanTarget,
                currentValue = 0.0,
                unit = prompt.monthlyGoal.unit,
                startDateIso = prompt.timeline.weekStartIso,
                dueDateIso = prompt.timeline.weekEndIso,
                isDefaultSeed = false
            )
            repository.createNextWeekGoal(newWeeklyGoal)
                .onSuccess {
                    emitLocalized(
                        bn = "$periodLabel-এর গোল সেট হয়েছে ✓",
                        en = "Goal set for $periodLabel ✓"
                    )
                }
                .onFailure {
                    _snackbarEvents.emit(friendlyError(it, if (isBangla) "গোল সংরক্ষণ ব্যর্থ" else "Failed to save goal"))
                }
        }
    }

    fun addScheduleSlot(
        title: String,
        slotType: ScheduleSlotType,
        timeLabel: String,
        days: Set<RoutineDay>,
        weeklyGoal: SmartGoal,
        priorityRank: GoalPriorityRank
    ) {
        viewModelScope.launch {
            val slot = WeeklyScheduleSlot(
                id = UUID.randomUUID().toString(),
                userId = uiState.value.user.id,
                groupId = uiState.value.group.id,
                weeklyGoalId = weeklyGoal.id,
                weeklyGoalTitle = "${weeklyGoal.periodLabel}: ${weeklyGoal.title}",
                title = title.trim(),
                slotType = slotType,
                timeLabel = timeLabel.trim(),
                daysOfWeek = days,
                priorityRank = priorityRank
            )
            repository.createScheduleSlot(slot)
                .onSuccess { _snackbarEvents.emit("সাপ্তাহিক রুটিন স্লট সংরক্ষিত হয়েছে ✓") }
                .onFailure { _snackbarEvents.emit(friendlyError(it, "রুটিন যোগ ব্যর্থ")) }
        }
    }

    fun deleteDefaultScheduleSlot(slotId: String) {
        viewModelScope.launch {
            repository.deleteDefaultScheduleSlot(slotId)
                .onSuccess { _snackbarEvents.emit("ডিফল্ট রুটিন স্লট মুছে ফেলা হয়েছে ✓") }
        }
    }

    fun logDailySlotProgress(
        slot: WeeklyScheduleSlot,
        completedUnits: Double,
        unitLabel: String,
        note: String,
        makeupForDateIso: String?
    ) {
        viewModelScope.launch {
            val todayIso = LocalDate.now().toString()
            val log = DailyProgressLog(
                id = UUID.randomUUID().toString(),
                userId = uiState.value.user.id,
                groupId = uiState.value.group.id,
                scheduleSlotId = slot.id,
                scheduleSlotTitle = "${slot.title} (${slot.timeLabel})",
                weeklyGoalId = slot.weeklyGoalId,
                logDateIso = todayIso,
                makeupForDateIso = makeupForDateIso,
                completedUnits = com.accountabilityos.domain.usecase.DecimalInputHelper.roundTo2(completedUnits),
                unitLabel = unitLabel,
                note = note.trim()
            )
            repository.logDailySlotProgress(log, todayIso)
                .onSuccess {
                    _snackbarEvents.emit("ডেইলি আপডেট সেভ হয়েছে → উইকলি ও মান্থলি প্রোগ্রেস অটো-আপডেটেড ✓")
                }
                .onFailure {
                    _snackbarEvents.emit(friendlyError(it, "আপডেট সেভ করা যায়নি"))
                }
        }
    }

    fun deleteDefaultProgressLog(logId: String) {
        viewModelScope.launch {
            repository.deleteDefaultProgressLog(logId)
                .onSuccess { _snackbarEvents.emit("ডিফল্ট লগ মুছে ফেলা হয়েছে ✓") }
        }
    }

    fun logWeeklyGoalProgress(
        weeklyGoal: SmartGoal,
        completedUnits: Double,
        note: String
    ) {
        val todayIso = LocalDate.now().toString()
        val existingToday = uiState.value.dailyProgressLogs
            .filter {
                it.weeklyGoalId == weeklyGoal.id &&
                    it.scheduleSlotId == null &&
                    (it.makeupForDateIso ?: it.logDateIso) == todayIso
            }
            .sumOf { it.completedUnits }
        updateWeeklyGoalDayProgress(
            weeklyGoal = weeklyGoal,
            dateIso = todayIso,
            newTotalUnitsForDay = com.accountabilityos.domain.usecase.DecimalInputHelper.roundTo2(
                existingToday + completedUnits
            ),
            note = note
        )
    }

    fun updateWeeklyGoalDayProgress(
        weeklyGoal: SmartGoal,
        dateIso: String,
        newTotalUnitsForDay: Double,
        note: String
    ) {
        viewModelScope.launch {
            val todayIso = LocalDate.now().toString()
            repository.updateWeeklyGoalDayProgress(
                weeklyGoalId = weeklyGoal.id,
                dateIso = dateIso,
                newTotalUnitsForDay = com.accountabilityos.domain.usecase.DecimalInputHelper.roundTo2(
                    newTotalUnitsForDay
                ),
                unitLabel = weeklyGoal.unit,
                note = note.trim(),
                todayIso = todayIso
            ).onSuccess { reachedFullGoal ->
                if (reachedFullGoal) {
                    _snackbarEvents.emit("🎉 আলহামদুলিল্লাহ! You've done your goal. Have a relax! ☕")
                } else if (com.accountabilityos.domain.usecase.DecimalInputHelper.toScaled100(newTotalUnitsForDay) == 0L) {
                    _snackbarEvents.emit("দিনের ইনপুট সংশোধন/রিসেট করা হয়েছে ✓")
                } else {
                    _snackbarEvents.emit("দিনের অর্জন সেভ হয়েছে → মাসিক, কোয়ার্টার ও ৬-মাস আপডেটেড ✓")
                }
            }.onFailure { err ->
                _snackbarEvents.emit(friendlyError(err, "You've done your goal! Have a relax ☕"))
            }
        }
    }

    fun addHabit(
        title: String,
        tier: HabitTier,
        lifePriority: LifePriority,
        scheduledDays: Set<RoutineDay>,
        measurementMode: HabitMeasurementMode = HabitMeasurementMode.CHECKBOX,
        dailyTargetValue: Double = 1.0,
        unit: String = ""
    ) {
        viewModelScope.launch {
            val cleanDays = scheduledDays.toSet()
            val safeTarget = if (measurementMode == HabitMeasurementMode.MEASURABLE) {
                com.accountabilityos.domain.usecase.DecimalInputHelper.roundTo2(dailyTargetValue).coerceAtLeast(0.1)
            } else {
                1.0
            }
            val habit = Habit(
                id = UUID.randomUUID().toString(),
                userId = uiState.value.user.id,
                groupId = uiState.value.group.id,
                lifePriority = lifePriority,
                tier = tier,
                title = title.trim(),
                targetDaysPerWeek = cleanDays.size,
                completedDaysThisWeek = List(7) { false },
                scheduledDays = cleanDays,
                currentStreakDays = 0,
                measurementMode = measurementMode,
                dailyTargetValue = safeTarget,
                unit = if (measurementMode == HabitMeasurementMode.MEASURABLE) unit.trim() else ""
            )
            repository.createHabit(habit)
                .onSuccess { _snackbarEvents.emit("নতুন অভ্যাস যুক্ত হয়েছে ✓") }
                .onFailure { _snackbarEvents.emit(friendlyError(it, "অভ্যাস যোগ করা যায়নি")) }
        }
    }

    fun toggleHabitDay(habitId: String, dayIndex: Int) {
        viewModelScope.launch {
            repository.toggleHabitDay(habitId, dayIndex)
                .onFailure { _snackbarEvents.emit(friendlyError(it, "আপডেট করা যায়নি")) }
        }
    }

    fun toggleHabitDate(habitId: String, targetDateIso: String) {
        viewModelScope.launch {
            repository.toggleHabitDate(habitId, targetDateIso)
                .onFailure { _snackbarEvents.emit(friendlyError(it, "আপডেট করা যায়নি")) }
        }
    }

    fun saveDailyTimeTracking(
        plannedMinutes: Int,
        actualMinutes: Int,
        note: String = "",
        dateIso: String = uiState.value.todayIso
    ) {
        viewModelScope.launch {
            repository.upsertDailyTimeLog(
                DailyTimeLog(
                    dateIso = dateIso,
                    plannedMinutes = plannedMinutes,
                    actualMinutes = actualMinutes,
                    note = note.trim()
                )
            ).onSuccess {
                emitLocalized("সময়ের হিসাব সেভ হয়েছে ✓", "Time log saved ✓")
            }.onFailure { err ->
                _snackbarEvents.emit(friendlyError(err, "সময় সংরক্ষণ ব্যর্থ"))
            }
        }
    }

    fun shareTodayUpdate(note: String = "") {
        viewModelScope.launch {
            repository.shareTodayUpdateWithTeam(note)
                .onSuccess {
                    emitLocalized(
                        "আজকের কাজের আপডেট টিমে শেয়ার করা হয়েছে ✓",
                        "Today's progress shared with squad ✓"
                    )
                }
                .onFailure { _snackbarEvents.emit(friendlyError(it, "আপডেট শেয়ার করা যায়নি")) }
        }
    }

    fun submitWeeklyReview(
        weekLabel: String,
        weeklyTarget: String,
        completedSummary: String,
        whyNotMet: String,
        nextWeekImprovement: String
    ) {
        viewModelScope.launch {
            val state = uiState.value
            val meMember = state.group.members.firstOrNull { it.userId == state.user.id }
            val pct = kotlin.math.round(state.goalFlowSummary.overallPercent).toInt().coerceIn(0, 100)
            val submission = WeeklySubmission(
                id = UUID.randomUUID().toString(),
                groupId = state.group.id,
                subTeamId = meMember?.subTeamId ?: state.group.subTeams.firstOrNull()?.id,
                memberId = meMember?.id ?: state.user.id,
                memberName = state.user.fullName,
                memberInitials = state.user.avatarInitials,
                weekLabel = weekLabel.ifBlank {
                    if (state.user.preferredLanguage == AppLanguage.BANGLA) "সাপ্তাহিক আপডেট" else "Weekly Update"
                },
                weeklyTarget = weeklyTarget,
                completedSummary = completedSummary,
                completionPercentage = pct,
                isTargetMet = pct >= 80,
                whyNotMet = whyNotMet,
                nextWeekImprovement = nextWeekImprovement,
                encouragementsCount = 0,
                captainVerified = false,
                submittedTimeLabel = if (state.user.preferredLanguage == AppLanguage.BANGLA) "এইমাত্র" else "Just now"
            )
            repository.submitWeeklyReview(submission)
                .onSuccess {
                    emitLocalized("সাপ্তাহিক আপডেট গ্রুপে জমা হয়েছে ✓", "Weekly review submitted ✓")
                }
                .onFailure { _snackbarEvents.emit(friendlyError(it, "জমা দেওয়া যায়নি")) }
        }
    }

    fun encourageSubmission(submissionId: String) {
        viewModelScope.launch {
            if (submissionId in _encouragedIds.value) {
                emitLocalized("আপনি ইতিমধ্যে উৎসাহ জানিয়েছেন ✓", "Already encouraged ✓")
                return@launch
            }
            repository.encourageSubmission(submissionId)
                .onSuccess { _encouragedIds.value = _encouragedIds.value + submissionId }
                .onFailure { _snackbarEvents.emit(friendlyError(it, "অ্যাকশন ব্যর্থ")) }
        }
    }

    fun verifySubmissionAsCaptain(submissionId: String) {
        viewModelScope.launch {
            repository.verifySubmissionAsCaptain(submissionId)
                .onFailure { _snackbarEvents.emit(friendlyError(it, "ভেরিফাই করা যায়নি")) }
        }
    }

    // Manager Actions
    fun addMember(fullName: String, subTeamId: String?) {
        viewModelScope.launch {
            repository.addGroupMember(fullName, subTeamId)
                .onSuccess {
                    emitLocalized("নতুন সদস্য গ্রুপে যুক্ত হয়েছেন ✓", "New member added ✓")
                }
                .onFailure { _snackbarEvents.emit(friendlyError(it, "সদস্য যোগ ব্যর্থ")) }
        }
    }

    fun inviteOrAddMemberByEmail(email: String, subTeamId: String?) {
        launchGuardedGroupAction {
            repository.inviteOrAddMemberByEmail(email, subTeamId)
                .onSuccess { result ->
                    val label = result.memberName.ifBlank { result.email }
                    when (result.outcome) {
                        EmailMemberInviteOutcome.ADDED_DIRECTLY -> emitLocalized(
                            "$label-কে সরাসরি আপনার গ্রুপে যুক্ত করা হয়েছে ✓",
                            "$label has been added directly to your group ✓"
                        )
                        EmailMemberInviteOutcome.INVITATION_SENT -> emitLocalized(
                            "$label বর্তমানে অন্য গ্রুপে আছেন — তার কাছে আপনার গ্রুপে জয়েনের রিকোয়েস্ট পাঠানো হয়েছে ✉️",
                            "$label is already in another group — a join invitation request has been sent ✉️"
                        )
                        EmailMemberInviteOutcome.ALREADY_IN_THIS_GROUP -> emitLocalized(
                            "$label ইতিমধ্যে আপনার এই গ্রুপের সক্রিয় সদস্য!",
                            "$label is already an active member of this group!"
                        )
                        EmailMemberInviteOutcome.USER_NOT_FOUND -> emitLocalized(
                            "এই ইমেইলে (${result.email}) কোনো অ্যাকাউন্ট পাওয়া যায়নি। তাকে আগে অ্যাপে সাইন-আপ করতে বলুন অথবা গ্রুপ কোড দিন।",
                            "No account found for ${result.email}. Ask them to sign up first or share the invite code."
                        )
                    }
                }
                .onFailure { _snackbarEvents.emit(friendlyError(it, "সদস্য যোগ বা রিকোয়েস্ট পাঠানো ব্যর্থ হয়েছে")) }
        }
    }

    fun respondToGroupInvitation(invitationId: String, accept: Boolean) {
        launchGuardedGroupAction {
            repository.respondToGroupInvitation(invitationId, accept)
                .onSuccess { groupName ->
                    if (accept) {
                        emitLocalized(
                            "'${groupName.ifBlank { "নতুন" }}' গ্রুপে সফলভাবে যুক্ত হয়েছেন ✓",
                            "Successfully joined '${groupName.ifBlank { "the new" }}' group ✓"
                        )
                    } else {
                        emitLocalized(
                            "গ্রুপে জয়েনের আমন্ত্রণ প্রত্যাখ্যান করা হয়েছে",
                            "Group invitation declined"
                        )
                    }
                }
                .onFailure { _snackbarEvents.emit(friendlyError(it, "অ্যাকশন সম্পন্ন করা যায়নি")) }
        }
    }

    fun cancelGroupInvitation(invitationId: String) {
        launchGuardedGroupAction {
            repository.cancelGroupInvitation(invitationId)
                .onSuccess {
                    emitLocalized("পাঠানো জয়েন আমন্ত্রণ বাতিল করা হয়েছে", "Pending invitation cancelled")
                }
                .onFailure { _snackbarEvents.emit(friendlyError(it, "আমন্ত্রণ বাতিল করা যায়নি")) }
        }
    }

    fun removeMember(memberId: String) {
        launchGuardedGroupAction {
            repository.removeGroupMember(memberId)
                .onSuccess {
                    emitLocalized("সদস্যকে গ্রুপ থেকে সরানো ও ক্লাউডে সিঙ্ক করা হয়েছে ✓", "Member removed & synced ✓")
                    refreshSuperAdminGroupsIfAuthorized()
                }
                .onFailure { _snackbarEvents.emit(friendlyError(it, "সরানো যায়নি")) }
        }
    }

    fun leaveCurrentGroup() {
        launchGuardedGroupAction {
            repository.leaveCurrentGroup()
                .onSuccess {
                    emitLocalized(
                        "আপনি গ্রুপ থেকে লিভ নিয়েছেন এবং ব্যক্তিগত সোলো মোডে ফিরে এসেছেন ✓",
                        "You left the group and returned to Solo Mode ✓"
                    )
                }
                .onFailure { _snackbarEvents.emit(friendlyError(it, "গ্রুপ থেকে বের হওয়া যায়নি")) }
        }
    }

    fun stepDownAsManager() {
        launchGuardedGroupAction {
            repository.stepDownAsManager()
                .onSuccess {
                    emitLocalized(
                        "আপনি ম্যানেজার পদ থেকে সরে সাধারণ সদস্য হয়েছেন ✓",
                        "You stepped down to regular Member ✓"
                    )
                }
                .onFailure { _snackbarEvents.emit(friendlyError(it, "ম্যানেজার পদ ছাড়া যায়নি")) }
        }
    }

    fun rotateCaptain(subTeamId: String) {
        launchGuardedGroupAction {
            val nextMonthKey = YearMonth.from(uiState.value.todayDate).plusMonths(1).toString()
            repository.rotateSubTeamCaptain(subTeamId, nextMonthKey)
                .onSuccess {
                    emitLocalized(
                        "পরবর্তী মাসের নতুন ক্যাপ্টেন নির্বাচিত হয়েছেন ✓",
                        "Next month's Captain rotated ✓"
                    )
                }
                .onFailure { _snackbarEvents.emit(friendlyError(it, "ক্যাপ্টেন রোটেশন ব্যর্থ")) }
        }
    }

    fun setSubTeamCaptain(subTeamId: String, memberId: String?) {
        launchGuardedGroupAction {
            val monthKey = YearMonth.from(uiState.value.todayDate).toString()
            repository.setSubTeamCaptain(subTeamId, memberId, monthKey)
                .onSuccess {
                    if (memberId == null) {
                        emitLocalized("ক্যাপ্টেন পদ থেকে সরানো হয়েছে ✓", "Captain removed ✓")
                    } else {
                        emitLocalized("নতুন ক্যাপ্টেন সেট ও ক্লাউডে সিঙ্ক হয়েছে ✓", "Captain updated & synced ✓")
                    }
                }
                .onFailure { _snackbarEvents.emit(friendlyError(it, "ক্যাপ্টেন পরিবর্তন ব্যর্থ")) }
        }
    }

    fun toggleGroupFeature(feature: UnlockableFeature, enabled: Boolean) {
        viewModelScope.launch {
            repository.toggleGroupFeature(feature, enabled)
                .onFailure { _snackbarEvents.emit(friendlyError(it, "ফিচার আপডেট ব্যর্থ")) }
        }
    }

    fun setMemberFeatureOverride(memberId: String, feature: UnlockableFeature, unlocked: Boolean?) {
        viewModelScope.launch {
            repository.setMemberFeatureOverride(memberId, feature, unlocked)
                .onSuccess {
                    emitLocalized(
                        "সদস্যের ফিচার পারমিশন আপডেট হয়েছে ✓",
                        "Member feature access updated ✓"
                    )
                }
                .onFailure { _snackbarEvents.emit(friendlyError(it, "আপডেট ব্যর্থ")) }
        }
    }

    fun publishMonthlyResults(welfareProjectTitle: String) {
        launchGuardedGroupAction {
            val today = uiState.value.todayDate
            val ym = YearMonth.from(today)
            val isBn = uiState.value.user.preferredLanguage == AppLanguage.BANGLA
            val monthName = GoalTimelineCalculator()
                .formatDateLabel(today.toString(), isBangla = isBn)
                .substringAfter(" ")
            val label = if (isBn) {
                "$monthName ফলাফল (১০ তারিখের মধ্যে প্রকাশিত)"
            } else {
                "$monthName Results (Published)"
            }
            repository.publishMonthlyResults(
                monthKey = ym.toString(),
                monthDisplayLabel = label,
                welfareProjectTitle = welfareProjectTitle
            ).onSuccess {
                emitLocalized(
                    "মাসিক ফলাফল ও সাদাকা তালিকা প্রকাশিত হয়েছে ✓",
                    "Monthly results published ✓"
                )
            }.onFailure {
                _snackbarEvents.emit(friendlyError(it, "ফলাফল প্রকাশ ব্যর্থ"))
            }
        }
    }

    // =========================================================================
    // Auth (OTP Sign-Up -> Password, Password Login, Forgot Password) & Sync
    // =========================================================================

    fun enterOfflineOrSolo(
        fullName: String,
        email: String,
        groupInviteCode: String = "",
        monthlyIncomeBdt: Long = 30_000L
    ) {
        viewModelScope.launch {
            repository.enterOfflineOrSoloMode(fullName, email, groupInviteCode, monthlyIncomeBdt)
                .onSuccess {
                    if (groupInviteCode.isNotBlank()) {
                        emitLocalized(
                            "অফলাইনে প্রবেশ করেছেন — নেট সংযোগ পেলেই '${groupInviteCode.trim().uppercase()}' গ্রুপে রিকোয়েস্ট যাবে ✓",
                            "Entered offline — join request for '${groupInviteCode.trim().uppercase()}' queued ✓"
                        )
                    } else {
                        emitLocalized(
                            "স্বাগতম! অফলাইন/সোলো মোডে প্রবেশ করেছেন ✓",
                            "Welcome! Entered in offline/solo mode ✓"
                        )
                    }
                }
        }
    }

    private fun friendlyError(err: Throwable?, fallback: String): String {
        val isBn = uiState.value.user.preferredLanguage == AppLanguage.BANGLA
        return UserFacingErrorMapper.map(err, fallback, isBangla = isBn)
    }

    private fun friendlyAuthError(
        err: Throwable,
        fallbackBn: String,
        fallbackEn: String
    ): String {
        val isBn = uiState.value.user.preferredLanguage == AppLanguage.BANGLA
        return UserFacingErrorMapper.map(
            err = err,
            fallback = if (isBn) fallbackBn else fallbackEn,
            isBangla = isBn
        )
    }

    fun signUpWithEmailLink(
        fullName: String,
        email: String,
        password: String,
        groupInviteCode: String
    ) {
        viewModelScope.launch {
            _uiOverlay.update { it.copy(isAuthLoading = true) }
            repository.signUpWithEmailPassword(
                fullName = fullName,
                email = email,
                password = password,
                groupInviteCode = groupInviteCode
            ).onSuccess { autoSignedIn ->
                repository.clearAuthDeepLinkError()
                if (autoSignedIn) {
                    _uiOverlay.update {
                        it.copy(
                            isAuthLoading = false,
                            authOtpSentEmail = null,
                            unverifiedLoginEmail = null,
                            resendCooldownUntilEpochMs = 0L
                        )
                    }
                    emitLocalized("অ্যাকাউন্ট তৈরি ও লগইন সম্পন্ন হয়েছে ✓", "Account created & signed in ✓")
                } else {
                    _uiOverlay.update {
                        it.copy(
                            isAuthLoading = false,
                            authOtpSentEmail = email.trim(),
                            unverifiedLoginEmail = null,
                            resendCooldownUntilEpochMs = System.currentTimeMillis() + RESEND_COOLDOWN_MS
                        )
                    }
                    emitLocalized(
                        "আপনার ইমেইলে ভেরিফিকেশন লিংক পাঠানো হয়েছে — সর্বশেষ ইমেইলের লিংকে ক্লিক করুন ✓",
                        "Verification link sent — tap the link in the latest email ✓"
                    )
                }
            }.onFailure { err ->
                _uiOverlay.update { it.copy(isAuthLoading = false) }
                _snackbarEvents.emit(friendlyAuthError(err, "সাইন-আপ সম্পন্ন করা যায়নি। একটু পর আবার চেষ্টা করুন।", "Sign up failed. Please try again."))
            }
        }
    }

    fun resendSignUpVerificationLink(email: String) {
        val cleanEmail = email.trim()
        if (cleanEmail.isBlank()) return
        val nowMs = System.currentTimeMillis()
        val remainingSec = ((_uiOverlay.value.resendCooldownUntilEpochMs - nowMs) / 1000L).toInt()
        if (_uiOverlay.value.isAuthLoading || remainingSec > 0) {
            if (remainingSec > 0) {
                viewModelScope.launch {
                    emitLocalized(
                        "নতুন লিংক পাঠাতে আরও ${remainingSec} সেকেন্ড অপেক্ষা করুন।",
                        "Please wait ${remainingSec}s before requesting another link."
                    )
                }
            }
            return
        }
        viewModelScope.launch {
            _uiOverlay.update { it.copy(isAuthLoading = true) }
            repository.resendSignUpVerificationEmail(cleanEmail)
                .onSuccess {
                    repository.clearAuthDeepLinkError()
                    _uiOverlay.update {
                        it.copy(
                            isAuthLoading = false,
                            authOtpSentEmail = cleanEmail,
                            resendCooldownUntilEpochMs = System.currentTimeMillis() + RESEND_COOLDOWN_MS
                        )
                    }
                    emitLocalized(
                        "নতুন ভেরিফিকেশন লিংক পাঠানো হয়েছে — সর্বশেষ ইমেইলের লিংকে ক্লিক করুন ✓",
                        "New verification link sent — tap the link in the latest email ✓"
                    )
                }
                .onFailure { err ->
                    _uiOverlay.update { it.copy(isAuthLoading = false) }
                    _snackbarEvents.emit(
                        friendlyAuthError(
                            err,
                            "ভেরিফিকেশন লিংক পাঠানো যায়নি। একটু পর আবার চেষ্টা করুন।",
                            "Could not resend verification link. Please try again."
                        )
                    )
                }
        }
    }

    fun dismissAuthDeepLinkError() {
        repository.clearAuthDeepLinkError()
    }

    fun requestPasswordResetLink(email: String) {
        val nowMs = System.currentTimeMillis()
        val remainingSec = ((_uiOverlay.value.resendCooldownUntilEpochMs - nowMs) / 1000L).toInt()
        if (_uiOverlay.value.isAuthLoading || remainingSec > 0) {
            if (remainingSec > 0) {
                viewModelScope.launch {
                    emitLocalized(
                        "নতুন রিসেট লিংক পাঠাতে আরও ${remainingSec} সেকেন্ড অপেক্ষা করুন।",
                        "Please wait ${remainingSec}s before sending another reset link."
                    )
                }
            }
            return
        }
        viewModelScope.launch {
            _uiOverlay.update { it.copy(isAuthLoading = true) }
            repository.sendPasswordResetLink(email)
                .onSuccess {
                    repository.clearAuthDeepLinkError()
                    _uiOverlay.update {
                        it.copy(
                            isAuthLoading = false,
                            authOtpSentEmail = email.trim(),
                            resendCooldownUntilEpochMs = System.currentTimeMillis() + RESEND_COOLDOWN_MS
                        )
                    }
                    emitLocalized(
                        "পাসওয়ার্ড রিসেট লিংক ইমেইলে পাঠানো হয়েছে — ফোনের ইমেইলে লিংকে ক্লিক করুন ✓",
                        "Password reset link sent — tap the link on your phone ✓"
                    )
                }
                .onFailure { err ->
                    _uiOverlay.update { it.copy(isAuthLoading = false) }
                    _snackbarEvents.emit(friendlyAuthError(err, "রিসেট লিংক পাঠানো যায়নি। একটু পর আবার চেষ্টা করুন।", "Could not send reset link. Please try again."))
                }
        }
    }

    fun completePasswordResetAfterDeepLink(newPassword: String) {
        viewModelScope.launch {
            _uiOverlay.update { it.copy(isAuthLoading = true) }
            repository.updatePasswordAfterRecovery(newPassword)
                .onSuccess {
                    _uiOverlay.update { it.copy(isAuthLoading = false, authOtpSentEmail = null) }
                    emitLocalized(
                        "নতুন পাসওয়ার্ড সেট হয়ে লগইন সম্পন্ন হয়েছে ✓",
                        "New password saved & signed in ✓"
                    )
                }
                .onFailure { err ->
                    _uiOverlay.update { it.copy(isAuthLoading = false) }
                    _snackbarEvents.emit(friendlyAuthError(err, "পাসওয়ার্ড আপডেট করা যায়নি। আবার চেষ্টা করুন।", "Could not update password. Please try again."))
                }
        }
    }

    fun requestSignUpOtp(fullName: String, email: String) {
        viewModelScope.launch {
            _uiOverlay.update { it.copy(isAuthLoading = true) }
            repository.sendSignUpOtp(fullName, email)
                .onSuccess {
                    _uiOverlay.update { it.copy(isAuthLoading = false, authOtpSentEmail = email.trim()) }
                    emitLocalized(
                        "আপনার ইমেইলে ৬-সংখ্যার OTP কোড পাঠানো হয়েছে ✓",
                        "6-digit OTP code sent to your email ✓"
                    )
                }
                .onFailure { err ->
                    _uiOverlay.update { it.copy(isAuthLoading = false) }
                    _snackbarEvents.emit(friendlyAuthError(err, "OTP পাঠানো যায়নি। একটু পর আবার চেষ্টা করুন।", "Could not send OTP. Please try again."))
                }
        }
    }

    fun completeSignUpWithOtp(
        fullName: String,
        email: String,
        otpCode: String,
        newPassword: String,
        groupInviteCode: String
    ) {
        viewModelScope.launch {
            _uiOverlay.update { it.copy(isAuthLoading = true) }
            repository.verifySignUpOtpAndSetPassword(
                fullName = fullName,
                email = email,
                otpCode = otpCode,
                newPassword = newPassword,
                groupInviteCode = groupInviteCode
            ).onSuccess {
                _uiOverlay.update { it.copy(isAuthLoading = false, authOtpSentEmail = null) }
                emitLocalized(
                    "অ্যাকাউন্ট ভেরিফাই ও পাসওয়ার্ড সেট সম্পন্ন হয়েছে ✓",
                    "Account verified & password set ✓"
                )
            }.onFailure { err ->
                _uiOverlay.update { it.copy(isAuthLoading = false) }
                _snackbarEvents.emit(friendlyAuthError(err, "OTP ভেরিফিকেশন ব্যর্থ হয়েছে। সঠিক কোড দিয়ে আবার চেষ্টা করুন।", "OTP verification failed. Please check the code and try again."))
            }
        }
    }

    fun loginWithPassword(
        email: String,
        password: String,
        groupInviteCode: String = ""
    ) {
        viewModelScope.launch {
            _uiOverlay.update { it.copy(isAuthLoading = true) }
            repository.signInWithEmailPassword(email, password, groupInviteCode)
                .onSuccess {
                    repository.clearAuthDeepLinkError()
                    _uiOverlay.update {
                        it.copy(
                            isAuthLoading = false,
                            authOtpSentEmail = null,
                            unverifiedLoginEmail = null
                        )
                    }
                    emitLocalized("সফলভাবে লগইন হয়েছে ✓", "Signed in successfully ✓")
                }
                .onFailure { err ->
                    val lower = err.message.orEmpty().lowercase()
                    val isUnverified = lower.contains("email not confirmed") || lower.contains("email_not_confirmed")
                    _uiOverlay.update {
                        it.copy(
                            isAuthLoading = false,
                            unverifiedLoginEmail = if (isUnverified) email.trim() else it.unverifiedLoginEmail
                        )
                    }
                    _snackbarEvents.emit(friendlyAuthError(err, "লগইন করা যায়নি। ইমেইল ও পাসওয়ার্ড চেক করে আবার চেষ্টা করুন।", "Login failed. Please check your email and password."))
                }
        }
    }

    fun requestPasswordResetOtp(email: String) {
        viewModelScope.launch {
            _uiOverlay.update { it.copy(isAuthLoading = true) }
            repository.sendPasswordResetOtp(email)
                .onSuccess {
                    _uiOverlay.update { it.copy(isAuthLoading = false, authOtpSentEmail = email.trim()) }
                    emitLocalized(
                        "পাসওয়ার্ড রিসেট OTP ইমেইলে পাঠানো হয়েছে ✓",
                        "Password reset OTP sent to email ✓"
                    )
                }
                .onFailure { err ->
                    _uiOverlay.update { it.copy(isAuthLoading = false) }
                    _snackbarEvents.emit(friendlyAuthError(err, "রিসেট OTP পাঠানো যায়নি। একটু পর আবার চেষ্টা করুন।", "Could not send reset OTP."))
                }
        }
    }

    fun completePasswordResetWithOtp(
        email: String,
        otpCode: String,
        newPassword: String
    ) {
        viewModelScope.launch {
            _uiOverlay.update { it.copy(isAuthLoading = true) }
            repository.verifyPasswordResetOtpAndUpdatePassword(email, otpCode, newPassword)
                .onSuccess {
                    _uiOverlay.update { it.copy(isAuthLoading = false, authOtpSentEmail = null) }
                    emitLocalized(
                        "নতুন পাসওয়ার্ড সেট হয়ে লগইন সম্পন্ন হয়েছে ✓",
                        "Password updated & logged in ✓"
                    )
                }
                .onFailure { err ->
                    _uiOverlay.update { it.copy(isAuthLoading = false) }
                    _snackbarEvents.emit(friendlyAuthError(err, "পাসওয়ার্ড রিসেট করা যায়নি। আবার চেষ্টা করুন।", "Password reset failed."))
                }
        }
    }

    fun clearAuthOtpState() {
        repository.clearAuthDeepLinkError()
        _uiOverlay.update { it.copy(authOtpSentEmail = null, unverifiedLoginEmail = null) }
    }

    companion object {
        private const val RESEND_COOLDOWN_MS = 60_000L
    }

    fun signOut() {
        viewModelScope.launch {
            repository.signOutAccount()
        }
    }

    /**
     * Attempts to push all pending offline outbox items before signing out.
     * If sync fails or any outbox items remain unsent, keeps the user signed in
     * and notifies them so offline work is never silently wiped.
     */
    fun syncAndSignOut() {
        if (_uiOverlay.value.isSyncingNow) return
        viewModelScope.launch {
            if (!repository.isLiveSupabaseConfigured()) {
                repository.signOutAccount()
                return@launch
            }
            _uiOverlay.update { it.copy(isSyncingNow = true) }
            val syncResult = repository.syncWithCloud()
            val remaining = repository.observePendingOutboxCount().first()
            _uiOverlay.update { it.copy(isSyncingNow = false) }
            if (syncResult.isSuccess && remaining == 0) {
                repository.signOutAccount()
            } else {
                val isBn = uiState.value.user.preferredLanguage == AppLanguage.BANGLA
                val msg = if (syncResult.isFailure) {
                    friendlyError(
                        syncResult.exceptionOrNull(),
                        if (isBn) {
                            "ক্লাউড সিঙ্ক সম্পন্ন হয়নি, তাই আপনার ডেটা সুরক্ষিত রাখতে লগআউট বাতিল করা হয়েছে।"
                        } else {
                            "Cloud sync could not finish, so logout was cancelled to protect your unsynced data."
                        }
                    )
                } else {
                    if (isBn) {
                        "এখনো ${remaining}টি পরিবর্তন সিঙ্ক হয়নি — ডেটা সুরক্ষিত রাখতে লগআউট করা হয়নি। নেট চেক করে আবার চেষ্টা করুন।"
                    } else {
                        "$remaining change(s) are still pending — logout was cancelled to keep your data safe. Check your connection and retry."
                    }
                }
                _snackbarEvents.emit(msg)
            }
        }
    }

    fun triggerSilentCloudSync(force: Boolean = false) {
        if (!repository.isLiveSupabaseConfigured()) return
        val nowMs = System.currentTimeMillis()
        if (!force && uiState.value.syncStatus.pendingOutboxCount == 0 && (nowMs - lastSilentSyncEpochMs) < 15_000L) {
            return
        }
        lastSilentSyncEpochMs = nowMs
        viewModelScope.launch {
            _uiOverlay.update { it.copy(isSyncingNow = true) }
            repository.syncWithCloud()
                .onSuccess {
                    _uiOverlay.update { it.copy(isSyncingNow = false, lastSyncedLabel = "Synced") }
                }
                .onFailure {
                    _uiOverlay.update { it.copy(isSyncingNow = false) }
                }
        }
    }

    fun triggerManualCloudSync() {
        triggerSilentCloudSync(force = true)
    }

    fun createNewGroup(groupName: String, description: String = "") {
        launchGuardedGroupAction {
            repository.createNewAccountabilityGroup(groupName, description)
                .onSuccess { code ->
                    emitLocalized(
                        "নতুন গ্রুপ তৈরি হয়েছে! ইনভাইট কোড: $code ✓",
                        "Group created! Invite code: $code ✓"
                    )
                    refreshSuperAdminGroupsIfAuthorized()
                }
                .onFailure { _snackbarEvents.emit(friendlyError(it, "গ্রুপ তৈরি ব্যর্থ")) }
        }
    }

    fun joinGroupByInviteCode(inviteCode: String) {
        launchGuardedGroupAction {
            repository.requestJoinGroupByCode(inviteCode)
                .onSuccess { status ->
                    if (status == "ACTIVE") {
                        emitLocalized("গ্রুপে যুক্ত হয়েছেন ✓", "Joined group ✓")
                    } else {
                        emitLocalized(
                            "গ্রুপে জয়েনের রিকোয়েস্ট পাঠানো হয়েছে — ম্যানেজারের অনুমোদনের অপেক্ষায় ⏳",
                            "Join request sent — waiting for Manager approval ⏳"
                        )
                    }
                }
                .onFailure { _snackbarEvents.emit(friendlyError(it, "কোড সঠিক নয়")) }
        }
    }

    fun resolveGroupJoinRequest(memberId: String, approve: Boolean) {
        launchGuardedGroupAction {
            repository.resolveGroupJoinRequest(memberId, approve)
                .onSuccess {
                    emitLocalized(
                        if (approve) "সদস্যকে গ্রুপে অনুমোদন দেওয়া হয়েছে ✓" else "জয়েন রিকোয়েস্ট বাতিল করা হয়েছে",
                        if (approve) "Member approved ✓" else "Join request rejected"
                    )
                    refreshSuperAdminGroupsIfAuthorized()
                }
                .onFailure { _snackbarEvents.emit(friendlyError(it, "অ্যাকশন ব্যর্থ")) }
        }
    }

    fun setMemberManagerRole(memberId: String, makeManager: Boolean) {
        launchGuardedGroupAction {
            repository.setMemberManagerRole(memberId, makeManager)
                .onSuccess {
                    emitLocalized(
                        if (makeManager) "কো-ম্যানেজার হিসেবে নিয়োগ দেওয়া হয়েছে ✓" else "সাধারণ সদস্য রোলে পরিবর্তন করা হয়েছে",
                        if (makeManager) "Promoted to Co-Manager ✓" else "Updated to Member role"
                    )
                    refreshSuperAdminGroupsIfAuthorized()
                }
                .onFailure { _snackbarEvents.emit(friendlyError(it, "রোল পরিবর্তন ব্যর্থ")) }
        }
    }

    fun inspectMemberForManager(member: GroupMember) {
        viewModelScope.launch {
            _uiOverlay.update { it.copy(isInspectingMember = true) }
            repository.fetchMemberGoalsAndHabitsForManager(member)
                .onSuccess { snap ->
                    _uiOverlay.update {
                        it.copy(
                            inspectedMemberSnapshot = snap,
                            isInspectingMember = false
                        )
                    }
                }
                .onFailure { err ->
                    _uiOverlay.update { it.copy(isInspectingMember = false) }
                    _snackbarEvents.emit(friendlyError(err, "তথ্য লোড করা যায়নি"))
                }
        }
    }

    fun notifyPeerProgressLocked() {
        viewModelScope.launch {
            emitLocalized(
                "সদস্যদের গোল ও অভ্যাস দেখা বর্তমানে বন্ধ (OFF) আছে। ম্যানেজার চালু করলে সবাই (ম্যানেজার সহ) দেখতে পারবেন।",
                "Goal & habit visibility is currently OFF. When a Manager turns it ON, everyone (incl. Manager) can view."
            )
        }
    }

    fun requestGoalRestore(goalId: String, targetUserId: String, reason: String) {
        viewModelScope.launch {
            repository.requestGoalRestore(goalId, targetUserId, reason)
                .onSuccess {
                    emitLocalized(
                        "Undo অনুরোধ মেম্বারের কাছে পাঠানো হয়েছে ✓",
                        "Undo request sent to the member ✓"
                    )
                    _uiOverlay.value.inspectedMemberSnapshot?.let { snap ->
                        if (snap.member.userId == targetUserId) {
                            _uiOverlay.update {
                                it.copy(
                                    inspectedMemberSnapshot = snap.copy(
                                        pendingRestoreGoalIds = snap.pendingRestoreGoalIds + goalId
                                    )
                                )
                            }
                        }
                    }
                }
                .onFailure { _snackbarEvents.emit(friendlyError(it, "Undo অনুরোধ পাঠানো যায়নি")) }
        }
    }

    fun respondToGoalRestoreRequest(requestId: String, accept: Boolean) {
        viewModelScope.launch {
            repository.respondToGoalRestoreRequest(requestId, accept)
                .onSuccess {
                    emitLocalized(
                        if (accept) "গোলটি আপনার তালিকায় পুনরায় যোগ হয়েছে ✓" else "Undo অনুরোধ প্রত্যাখ্যান করা হয়েছে",
                        if (accept) "Goal restored to your list ✓" else "Undo request declined"
                    )
                }
                .onFailure { _snackbarEvents.emit(friendlyError(it, "অনুরোধ প্রক্রিয়াকরণ ব্যর্থ")) }
        }
    }

    fun cancelGoalRestoreRequest(requestId: String, goalId: String) {
        viewModelScope.launch {
            repository.cancelGoalRestoreRequest(requestId)
                .onSuccess {
                    emitLocalized("Undo অনুরোধ বাতিল করা হয়েছে", "Undo request cancelled")
                    _uiOverlay.value.inspectedMemberSnapshot?.let { snap ->
                        _uiOverlay.update {
                            it.copy(
                                inspectedMemberSnapshot = snap.copy(
                                    pendingRestoreGoalIds = snap.pendingRestoreGoalIds - goalId
                                )
                            )
                        }
                    }
                }
                .onFailure { _snackbarEvents.emit(friendlyError(it, "বাতিল করা যায়নি")) }
        }
    }

    fun dismissMemberInspection() {
        _uiOverlay.update { it.copy(inspectedMemberSnapshot = null, isInspectingMember = false) }
    }

    fun refreshInspectedMember() {
        val currentMember = _uiOverlay.value.inspectedMemberSnapshot?.member ?: return
        viewModelScope.launch {
            _uiOverlay.update { it.copy(isInspectingMember = true) }
            repository.syncWithCloud()
            repository.fetchMemberGoalsAndHabitsForManager(currentMember)
                .onSuccess { snap ->
                    _uiOverlay.update {
                        it.copy(
                            inspectedMemberSnapshot = snap,
                            isInspectingMember = false
                        )
                    }
                }
                .onFailure { err ->
                    _uiOverlay.update { it.copy(isInspectingMember = false) }
                    _snackbarEvents.emit(friendlyError(err, "তথ্য রিফ্রেশ করা যায়নি"))
                }
        }
    }

    fun loadSuperAdminGroups() {
        viewModelScope.launch {
            repository.syncWithCloud()
            repository.fetchAllGroupsForSuperAdmin()
                .onSuccess { list ->
                    _uiOverlay.update { it.copy(superAdminAllGroups = list) }
                }
                .onFailure { _snackbarEvents.emit(friendlyError(it, "লোড ব্যর্থ")) }
        }
    }

    // =========================================================================
    // In-App Self-Update (Google Drive / HTTPS APK + Session-Only Dismiss)
    // =========================================================================

    fun checkForAppUpdate(manualTrigger: Boolean = false) {
        if (_uiOverlay.value.isCheckingForUpdate) return
        viewModelScope.launch {
            appUpdateManager?.cleanupObsoleteCachedApks(installedVersionCode)
            _uiOverlay.update { it.copy(isCheckingForUpdate = true) }
            val result = repository.fetchLatestAppRelease()
            _uiOverlay.update { it.copy(isCheckingForUpdate = false) }
            result.onSuccess { release ->
                val evaluation = evaluateAppUpdateUseCase.evaluate(installedVersionCode, release)
                if (evaluation != null) {
                    val cachedReady = appUpdateManager?.getVerifiedCachedApk(evaluation.release)
                    val initialProgress = when {
                        _uiOverlay.value.updateDownloadState is ApkDownloadProgress.Downloading ||
                            _uiOverlay.value.updateDownloadState is ApkDownloadProgress.Verifying ->
                            _uiOverlay.value.updateDownloadState
                        cachedReady != null && appUpdateManager.canInstallPackages() ->
                            ApkDownloadProgress.ReadyToInstall(cachedReady.absolutePath, evaluation.release.versionCode)
                        cachedReady != null ->
                            ApkDownloadProgress.NeedsInstallPermission(cachedReady.absolutePath, evaluation.release.versionCode)
                        else -> ApkDownloadProgress.Idle
                    }
                    _uiOverlay.update {
                        it.copy(
                            availableUpdate = evaluation,
                            isUpdateDialogDismissedForSession = false,
                            updateDownloadState = initialProgress
                        )
                    }
                } else {
                    _uiOverlay.update {
                        it.copy(
                            availableUpdate = null,
                            isUpdateDialogDismissedForSession = false,
                            updateDownloadState = ApkDownloadProgress.Idle
                        )
                    }
                    if (manualTrigger) {
                        emitLocalized(
                            "আপনি সর্বশেষ ভার্সন (v${BuildConfig.VERSION_NAME}) ব্যবহার করছেন ✓",
                            "You are already on the latest version (v${BuildConfig.VERSION_NAME}) ✓"
                        )
                    }
                }
            }.onFailure {
                if (manualTrigger) {
                    emitLocalized(
                        "আপডেট চেক করা যায়নি। ইন্টারনেট সংযোগ যাচাই করুন।",
                        "Could not check for updates. Please check your internet connection."
                    )
                }
            }
        }
    }

    fun dismissUpdateForSession() {
        val current = _uiOverlay.value.availableUpdate ?: return
        if (current.isMandatory) return
        updateDownloadJob?.cancel()
        updateDownloadJob = null
        _uiOverlay.update {
            it.copy(
                isUpdateDialogDismissedForSession = true,
                updateDownloadState = if (it.updateDownloadState is ApkDownloadProgress.Downloading ||
                    it.updateDownloadState is ApkDownloadProgress.Verifying
                ) {
                    ApkDownloadProgress.Idle
                } else {
                    it.updateDownloadState
                }
            )
        }
    }

    fun startUpdateDownload() {
        val evaluation = _uiOverlay.value.availableUpdate ?: return
        val manager = appUpdateManager ?: return
        if (updateDownloadJob?.isActive == true) return
        updateDownloadJob = viewModelScope.launch {
            manager.downloadAndVerifyApk(evaluation.release) { progress ->
                _uiOverlay.update { it.copy(updateDownloadState = progress) }
            }
        }
    }

    fun cancelUpdateDownload() {
        updateDownloadJob?.cancel()
        updateDownloadJob = null
        _uiOverlay.update { it.copy(updateDownloadState = ApkDownloadProgress.Idle) }
    }

    fun onResumeAfterInstallPermission() {
        val state = _uiOverlay.value.updateDownloadState
        if (state is ApkDownloadProgress.NeedsInstallPermission && appUpdateManager?.canInstallPackages() == true) {
            _uiOverlay.update {
                it.copy(updateDownloadState = ApkDownloadProgress.ReadyToInstall(state.apkFilePath, state.versionCode))
            }
        }
    }

    fun publishAppRelease(
        versionCode: Int,
        versionName: String,
        downloadUrl: String,
        changelogBn: String,
        changelogEn: String,
        fileSizeMb: Double?,
        sha256Checksum: String?,
        isMandatory: Boolean,
        minSupportedVersionCode: Int
    ) {
        viewModelScope.launch {
            if (versionCode < 1) {
                emitLocalized("সঠিক Version Code লিখুন (১ বা তার বেশি)", "Enter a valid Version Code (1 or higher)")
                return@launch
            }
            if (versionName.trim().isBlank()) {
                emitLocalized("Version Name লিখুন (যেমন: 1.1.0)", "Enter a Version Name (e.g. 1.1.0)")
                return@launch
            }
            if (!AppUpdateUrlHelper.isSafeHttpsDownloadUrl(downloadUrl)) {
                emitLocalized(
                    "বৈধ HTTPS ডাউনলোড লিঙ্ক দিন (Google Drive বা ডাইরেক্ট APK লিঙ্ক)",
                    "Enter a valid HTTPS download link (Google Drive or direct APK URL)"
                )
                return@launch
            }
            if (!AppUpdateUrlHelper.isValidSha256Hex(sha256Checksum)) {
                emitLocalized(
                    "SHA-256 চেকসাম ৬৪ অক্ষরের হেক্স হতে হবে অথবা খালি রাখুন",
                    "SHA-256 checksum must be 64 hex characters or left blank"
                )
                return@launch
            }
            val release = AppReleaseInfo(
                versionCode = versionCode,
                versionName = versionName.trim(),
                changelogBn = changelogBn.trim(),
                changelogEn = changelogEn.trim(),
                downloadUrl = downloadUrl.trim(),
                fileSizeMb = fileSizeMb?.takeIf { it > 0.0 },
                sha256Checksum = AppUpdateUrlHelper.normalizeSha256(sha256Checksum),
                isMandatory = isMandatory,
                minSupportedVersionCode = minSupportedVersionCode.coerceAtLeast(1)
            )
            repository.publishAppRelease(release)
                .onSuccess {
                    emitLocalized(
                        "নতুন আপডেট v${release.versionName} পাবলিশ হয়েছে ✓",
                        "Update v${release.versionName} published ✓"
                    )
                }
                .onFailure { _snackbarEvents.emit(friendlyError(it, "আপডেট পাবলিশ ব্যর্থ")) }
        }
    }
}
