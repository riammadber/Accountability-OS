package com.accountabilityos.app.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.accountabilityos.domain.model.*
import com.accountabilityos.domain.repository.AccountabilityRepository
import com.accountabilityos.domain.usecase.CalculateMonthlyFundSettlementUseCase
import com.accountabilityos.domain.usecase.EvaluateCompletionScoreUseCase
import com.accountabilityos.domain.usecase.EvaluateFeatureAccessUseCase
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.YearMonth
import java.util.UUID

data class AccountabilityUiState(
    val isInitializing: Boolean = true,
    val user: UserProfile = UserProfile(
        id = "user_tariq",
        fullName = "তারিক ইসলাম",
        email = "tariq@accountability.os",
        avatarInitials = "TI"
    ),
    val group: AccountabilityGroup = AccountabilityGroup(
        id = "group_barakah",
        name = "Accountability OS Cohort",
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
    val fundSummary: FundCycleSummary = FundCycleSummary(0L, 0L, 0L, false, emptyList()),
    val sadaqahDisbursements: List<SadaqahDisbursement> = emptyList(),
    val unlockedFeatures: Set<UnlockableFeature> = UnlockableFeature.entries.toSet(),
    val isLiveSupabaseSync: Boolean = false
) {
    val hasDefaultGoals: Boolean get() = goals.any { it.isDefaultSeed }
    val hasDefaultTasks: Boolean get() =
        dailyTasks.any { it.isDefaultSeed } || scheduleSlots.any { it.isDefaultSeed }
    val hasDefaultHabits: Boolean get() = habits.any { it.isDefaultSeed }
}

class AccountabilityViewModel(
    private val repository: AccountabilityRepository,
    private val evaluateScore: EvaluateCompletionScoreUseCase,
    private val evaluateFeatureAccess: EvaluateFeatureAccessUseCase,
    private val calculateFundSettlement: CalculateMonthlyFundSettlementUseCase
) : ViewModel() {

    private val _snackbarEvents = MutableSharedFlow<String>()
    val snackbarEvents: SharedFlow<String> = _snackbarEvents.asSharedFlow()

    private val coreStream = combine(
        repository.observeCurrentUser(),
        repository.observeActiveGroup(),
        repository.observeGoals(),
        repository.observeDailyTasks(),
        repository.observeHabits()
    ) { user, group, goals, tasks, habits ->
        CoreBundle(user, group, goals, tasks, habits)
    }

    private val scheduleStream = combine(
        repository.observeScheduleSlots(),
        repository.observeDailyProgressLogs()
    ) { slots, logs ->
        slots to logs
    }

    val uiState: StateFlow<AccountabilityUiState> = combine(
        coreStream,
        scheduleStream,
        repository.observeWeeklySubmissions(),
        repository.observeFundEntries(),
        repository.observeSadaqahDisbursements()
    ) { core, (slots, progressLogs), submissions, fundEntries, sadaqahList ->
        val meMember = core.group.members.firstOrNull { it.userId == core.user.id }
            ?: GroupMember(
                id = "member_tariq",
                groupId = core.group.id,
                subTeamId = "team_alfajr",
                userId = core.user.id,
                fullName = core.user.fullName,
                avatarInitials = core.user.avatarInitials,
                role = MemberRole.MANAGER
            )

        val ymPrefix = YearMonth.now().toString()
        val currentMonthTasks = core.tasks
            .filter { it.scheduledDateIso.startsWith(ymPrefix) }
            .ifEmpty { core.tasks }

        val dynamicFundEntries = calculateFundSettlement.rebindEntriesToIncome(
            entries = fundEntries,
            monthlyIncomeBdt = core.user.privateMonthlyIncomeBdt
        )

        AccountabilityUiState(
            isInitializing = false,
            user = core.user,
            group = core.group,
            goals = core.goals,
            scheduleSlots = slots,
            dailyProgressLogs = progressLogs,
            dailyTasks = core.tasks,
            habits = core.habits,
            weeklySubmissions = submissions,
            scoreSummary = evaluateScore(currentMonthTasks),
            fundSummary = calculateFundSettlement.summarizeSixMonthCycle(
                entries = dynamicFundEntries,
                memberStatus = meMember.status
            ),
            sadaqahDisbursements = sadaqahList,
            unlockedFeatures = evaluateFeatureAccess.unlockedFeaturesFor(core.group, meMember),
            isLiveSupabaseSync = repository.isLiveSupabaseConfigured()
        )
    }.stateIn(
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

    fun resetFundLedgerToFreshStart() {
        viewModelScope.launch {
            repository.resetFundLedgerToFreshCycle()
                .onSuccess { _snackbarEvents.emit("ডেমো ফান্ড মুছে ১ম মাস থেকে নতুন সাইকেল শুরু হয়েছে ✓") }
        }
    }

    fun toggleDailyTask(taskId: String) {
        viewModelScope.launch {
            repository.toggleDailyTask(taskId)
        }
    }

    fun deleteDefaultDailyTask(taskId: String) {
        viewModelScope.launch {
            repository.deleteDefaultDailyTask(taskId)
                .onSuccess { _snackbarEvents.emit("ডিফল্ট টাস্ক মুছে ফেলা হয়েছে ✓") }
                .onFailure { _snackbarEvents.emit(it.message ?: "ডিলিট করা যায়নি") }
        }
    }

    fun deleteDefaultGoal(goalId: String) {
        viewModelScope.launch {
            repository.deleteDefaultGoal(goalId)
                .onSuccess { _snackbarEvents.emit("ডিফল্ট গোল মুছে ফেলা হয়েছে ✓") }
                .onFailure { _snackbarEvents.emit(it.message ?: "ডিলিট করা যায়নি") }
        }
    }

    fun deleteDefaultHabit(habitId: String) {
        viewModelScope.launch {
            repository.deleteDefaultHabit(habitId)
                .onSuccess { _snackbarEvents.emit("ডিফল্ট অভ্যাস মুছে ফেলা হয়েছে ✓") }
                .onFailure { _snackbarEvents.emit(it.message ?: "ডিলিট করা যায়নি") }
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
        viewModelScope.launch {
            val task = DailyTask(
                id = UUID.randomUUID().toString(),
                userId = uiState.value.user.id,
                groupId = uiState.value.group.id,
                weeklyGoalId = weeklyGoal.id,
                weeklyGoalTitle = "${priorityRank.name.substringBefore('_')} • ${weeklyGoal.periodLabel}",
                lifePriority = weeklyGoal.lifePriority,
                priorityRank = priorityRank,
                scheduledDateIso = LocalDate.now().toString(),
                title = title.trim()
            )
            repository.createDailyTask(task)
                .onSuccess { _snackbarEvents.emit("নতুন Linked To-Do যুক্ত হয়েছে ✓") }
                .onFailure { _snackbarEvents.emit(it.message ?: "টাস্ক যোগ করা যায়নি") }
        }
    }

    fun addGoalCascade(
        title: String,
        unit: String,
        sixMonthTarget: Int,
        quarterTarget: Int,
        monthlyTarget: Int,
        weeklyTarget: Int,
        lifePriority: LifePriority,
        priorityRank: GoalPriorityRank
    ) {
        viewModelScope.launch {
            val cleanTitle = title.trim()
            val cleanUnit = unit.ifBlank { "টি" }
            if (cleanTitle.isBlank() ||
                sixMonthTarget <= 0 ||
                quarterTarget <= 0 ||
                monthlyTarget <= 0 ||
                weeklyTarget <= 0
            ) {
                _snackbarEvents.emit("গোলের নাম এবং চারটি স্তরের আলাদা লক্ষ্য সংখ্যা সঠিকভাবে লিখুন")
                return@launch
            }

            val userId = uiState.value.user.id
            val groupId = uiState.value.group.id

            val id6m = UUID.randomUUID().toString()
            val idQ = UUID.randomUUID().toString()
            val idM = UUID.randomUUID().toString()
            val idW = UUID.randomUUID().toString()

            val cascade = listOf(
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
                    measurableMetric = "$sixMonthTarget $cleanUnit",
                    targetValue = sixMonthTarget,
                    currentValue = 0,
                    unit = cleanUnit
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
                    measurableMetric = "$quarterTarget $cleanUnit",
                    targetValue = quarterTarget,
                    currentValue = 0,
                    unit = cleanUnit
                ),
                SmartGoal(
                    id = idM,
                    userId = userId,
                    groupId = groupId,
                    parentGoalId = idQ,
                    horizon = GoalHorizon.MONTHLY,
                    lifePriority = lifePriority,
                    priorityRank = priorityRank,
                    periodLabel = "চলতি মাস",
                    title = cleanTitle,
                    measurableMetric = "$monthlyTarget $cleanUnit",
                    targetValue = monthlyTarget,
                    currentValue = 0,
                    unit = cleanUnit
                ),
                SmartGoal(
                    id = idW,
                    userId = userId,
                    groupId = groupId,
                    parentGoalId = idM,
                    horizon = GoalHorizon.WEEKLY,
                    lifePriority = lifePriority,
                    priorityRank = priorityRank,
                    periodLabel = "চলতি সপ্তাহ",
                    title = cleanTitle,
                    measurableMetric = "$weeklyTarget $cleanUnit",
                    targetValue = weeklyTarget,
                    currentValue = 0,
                    unit = cleanUnit
                )
            )

            repository.createGoalCascade(cascade)
                .onSuccess {
                    _snackbarEvents.emit("৬ মাস, কোয়ার্টার, মাসিক ও সাপ্তাহিক লক্ষ্য একসাথে সেট হয়েছে ✓")
                }
                .onFailure {
                    _snackbarEvents.emit(it.message ?: "গোল সংরক্ষণ ব্যর্থ")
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
                .onFailure { _snackbarEvents.emit(it.message ?: "রুটিন যোগ ব্যর্থ") }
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
        completedUnits: Int,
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
                completedUnits = completedUnits,
                unitLabel = unitLabel,
                note = note.trim()
            )
            repository.logDailySlotProgress(log, todayIso)
                .onSuccess {
                    _snackbarEvents.emit("ডেইলি আপডেট সেভ হয়েছে → উইকলি ও মান্থলি প্রোগ্রেস অটো-আপডেটেড ✓")
                }
                .onFailure {
                    _snackbarEvents.emit(it.message ?: "আপডেট সেভ করা যায়নি")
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
        completedUnits: Int,
        note: String
    ) {
        viewModelScope.launch {
            val todayIso = LocalDate.now().toString()
            val log = DailyProgressLog(
                id = UUID.randomUUID().toString(),
                userId = uiState.value.user.id,
                groupId = uiState.value.group.id,
                scheduleSlotId = null,
                scheduleSlotTitle = weeklyGoal.periodLabel,
                weeklyGoalId = weeklyGoal.id,
                logDateIso = todayIso,
                makeupForDateIso = null,
                completedUnits = completedUnits,
                unitLabel = weeklyGoal.unit,
                note = note.trim()
            )
            repository.logDailySlotProgress(log, todayIso)
                .onSuccess {
                    _snackbarEvents.emit("সাপ্তাহিক আপডেট সেভ হয়েছে → মাসিক, কোয়ার্টার ও ৬-মাস অটো-আপডেটেড ✓")
                }
                .onFailure {
                    _snackbarEvents.emit(it.message ?: "আপডেট সেভ করা যায়নি")
                }
        }
    }

    fun addHabit(
        title: String,
        tier: HabitTier,
        lifePriority: LifePriority,
        targetDaysPerWeek: Int
    ) {
        viewModelScope.launch {
            val habit = Habit(
                id = UUID.randomUUID().toString(),
                userId = uiState.value.user.id,
                groupId = uiState.value.group.id,
                lifePriority = lifePriority,
                tier = tier,
                title = title.trim(),
                targetDaysPerWeek = targetDaysPerWeek,
                completedDaysThisWeek = List(7) { false },
                currentStreakDays = 0
            )
            repository.createHabit(habit)
                .onSuccess { _snackbarEvents.emit("নতুন অভ্যাস যুক্ত হয়েছে ✓") }
                .onFailure { _snackbarEvents.emit(it.message ?: "অভ্যাস যোগ করা যায়নি") }
        }
    }

    fun toggleHabitDay(habitId: String, dayIndex: Int) {
        viewModelScope.launch {
            repository.toggleHabitDay(habitId, dayIndex)
        }
    }

    fun shareTodayUpdate(note: String = "") {
        viewModelScope.launch {
            repository.shareTodayUpdateWithTeam(note)
                .onSuccess { _snackbarEvents.emit("আজকের To-Do আপডেট টিমে শেয়ার করা হয়েছে ✓") }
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
            val pct = state.scoreSummary.completionPercentage
            val submission = WeeklySubmission(
                id = UUID.randomUUID().toString(),
                groupId = state.group.id,
                subTeamId = meMember?.subTeamId ?: state.group.subTeams.firstOrNull()?.id,
                memberId = meMember?.id ?: state.user.id,
                memberName = state.user.fullName,
                memberInitials = state.user.avatarInitials,
                weekLabel = weekLabel.ifBlank { "সপ্তাহিক আপডেট" },
                weeklyTarget = weeklyTarget,
                completedSummary = completedSummary,
                completionPercentage = pct,
                isTargetMet = pct >= 80,
                whyNotMet = whyNotMet,
                nextWeekImprovement = nextWeekImprovement,
                encouragementsCount = 0,
                captainVerified = false,
                submittedTimeLabel = "এইমাত্র"
            )
            repository.submitWeeklyReview(submission)
                .onSuccess { _snackbarEvents.emit("সাপ্তাহিক আপডেট গ্রুপে জমা হয়েছে ✓") }
                .onFailure { _snackbarEvents.emit(it.message ?: "জমা দেওয়া যায়নি") }
        }
    }

    fun encourageSubmission(submissionId: String) {
        viewModelScope.launch {
            repository.encourageSubmission(submissionId)
        }
    }

    fun verifySubmissionAsCaptain(submissionId: String) {
        viewModelScope.launch {
            repository.verifySubmissionAsCaptain(submissionId)
        }
    }

    // Manager Actions
    fun addMember(fullName: String, subTeamId: String?) {
        viewModelScope.launch {
            repository.addGroupMember(fullName, subTeamId)
                .onSuccess { _snackbarEvents.emit("নতুন সদস্য গ্রুপে যুক্ত হয়েছেন ✓") }
                .onFailure { _snackbarEvents.emit(it.message ?: "সদস্য যোগ ব্যর্থ") }
        }
    }

    fun removeMember(memberId: String) {
        viewModelScope.launch {
            repository.removeGroupMember(memberId)
                .onSuccess { _snackbarEvents.emit("সদস্যকে গ্রুপ থেকে সরানো হয়েছে") }
                .onFailure { _snackbarEvents.emit(it.message ?: "সরানো যায়নি") }
        }
    }

    fun rotateCaptain(subTeamId: String) {
        viewModelScope.launch {
            repository.rotateSubTeamCaptain(subTeamId, "2026-06")
                .onSuccess { _snackbarEvents.emit("পরবর্তী মাসের নতুন ক্যাপ্টেন নির্বাচিত হয়েছেন ✓") }
                .onFailure { _snackbarEvents.emit(it.message ?: "ক্যাপ্টেন রোটেশন ব্যর্থ") }
        }
    }

    fun toggleGroupFeature(feature: UnlockableFeature, enabled: Boolean) {
        viewModelScope.launch {
            repository.toggleGroupFeature(feature, enabled)
        }
    }

    fun setMemberFeatureOverride(memberId: String, feature: UnlockableFeature, unlocked: Boolean?) {
        viewModelScope.launch {
            repository.setMemberFeatureOverride(memberId, feature, unlocked)
                .onSuccess { _snackbarEvents.emit("সদস্যের ফিচার পারমিশন আপডেট হয়েছে ✓") }
        }
    }

    fun publishMonthlyResults(welfareProjectTitle: String) {
        viewModelScope.launch {
            repository.publishMonthlyResults(
                monthKey = "2026-06",
                monthDisplayLabel = "জুন ফলাফল (১০ তারিখের মধ্যে প্রকাশিত)",
                welfareProjectTitle = welfareProjectTitle
            ).onSuccess {
                _snackbarEvents.emit("মাসিক ফলাফল ও সাদাকা তালিকা প্রকাশিত হয়েছে ✓")
            }
        }
    }
}
