package com.accountabilityos.app.presentation

import com.accountabilityos.domain.model.*
import com.accountabilityos.domain.repository.AccountabilityRepository
import com.accountabilityos.domain.usecase.CalculateGoalHierarchyRollupUseCase
import com.accountabilityos.domain.usecase.CalculateMonthlyFundSettlementUseCase
import com.accountabilityos.domain.usecase.EvaluateCompletionScoreUseCase
import com.accountabilityos.domain.usecase.EvaluateFeatureAccessUseCase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.*
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class AccountabilityViewModelTest {

    private val testDispatcher = UnconfinedTestDispatcher()
    private lateinit var fakeRepo: FakeAccountabilityRepository
    private lateinit var viewModel: AccountabilityViewModel

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        fakeRepo = FakeAccountabilityRepository()
        viewModel = AccountabilityViewModel(
            repository = fakeRepo,
            evaluateScore = EvaluateCompletionScoreUseCase(),
            evaluateFeatureAccess = EvaluateFeatureAccessUseCase(),
            calculateFundSettlement = CalculateMonthlyFundSettlementUseCase()
        )
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `toggling daily tasks updates live monthly score and 80 percent Personal Fund safety`() = runTest {
        val collector = backgroundScope.launch(testDispatcher) { viewModel.uiState.collect {} }

        // Initial fake has 3 of 5 tasks completed (60% -> unsafe)
        assertEquals(60, viewModel.uiState.value.scoreSummary.completionPercentage)
        assertFalse(viewModel.uiState.value.scoreSummary.isPersonalFundSafe)

        // Complete 4th task -> 4 of 5 = 80% -> Personal Fund Safe!
        viewModel.toggleDailyTask("t4")
        assertEquals(80, viewModel.uiState.value.scoreSummary.completionPercentage)
        assertTrue(viewModel.uiState.value.scoreSummary.isPersonalFundSafe)

        collector.cancel()
    }

    @Test
    fun `language toggle switches between Bangla default and English`() = runTest {
        val collector = backgroundScope.launch(testDispatcher) { viewModel.uiState.collect {} }

        assertEquals(AppLanguage.BANGLA, viewModel.uiState.value.user.preferredLanguage)

        viewModel.toggleLanguage()
        assertEquals(AppLanguage.ENGLISH, viewModel.uiState.value.user.preferredLanguage)

        collector.cancel()
    }

    @Test
    fun `manager group feature toggle and per-member override update state immutably`() = runTest {
        val collector = backgroundScope.launch(testDispatcher) { viewModel.uiState.collect {} }

        // Switch current user to regular member u_sadia so feature gates apply
        fakeRepo.setCurrentUserId("u_sadia")
        assertFalse(UnlockableFeature.PEER_EVIDENCE_UPLOAD in viewModel.uiState.value.unlockedFeatures)

        // Manager unlocks PEER_EVIDENCE_UPLOAD specifically for member m_sadia
        viewModel.setMemberFeatureOverride("m_sadia", UnlockableFeature.PEER_EVIDENCE_UPLOAD, true)
        assertTrue(UnlockableFeature.PEER_EVIDENCE_UPLOAD in viewModel.uiState.value.unlockedFeatures)

        collector.cancel()
    }

    @Test
    fun `deleting default task removes only default item while preserving user-created task`() = runTest {
        val collector = backgroundScope.launch(testDispatcher) { viewModel.uiState.collect {} }

        // t1 is default seed, t5 is user-created
        viewModel.deleteDefaultDailyTask("t1")
        assertFalse(viewModel.uiState.value.dailyTasks.any { it.id == "t1" })

        viewModel.deleteDefaultDailyTask("t5")
        assertTrue(viewModel.uiState.value.dailyTasks.any { it.id == "t5" })

        collector.cancel()
    }

    @Test
    fun `updating monthly income to 10000 BDT dynamically updates fund summary to 1000 and 500`() = runTest {
        val collector = backgroundScope.launch(testDispatcher) { viewModel.uiState.collect {} }

        fakeRepo.emitFundEntries(
            listOf(
                MonthlyFundEntry("f1", "g1", "m_mgr", "2026-01", "Jan", 1, true, 92, 10, 3_000L, FundDestination.PERSONAL_FUND),
                MonthlyFundEntry("f2", "g1", "m_mgr", "2026-02", "Feb", 2, false, 86, 5, 1_500L, FundDestination.PERSONAL_FUND),
                MonthlyFundEntry("f5", "g1", "m_mgr", "2026-05", "May", 5, false, 74, 10, 3_000L, FundDestination.SADAQAH_FUND)
            )
        )

        viewModel.updateMonthlyIncome(10_000L)

        // 10% of 10,000 (1,000) + 5% of 10,000 (500) = 1,500 Personal Vault; 10% failed May = 1,000 Sadaqah
        assertEquals(1_500L, viewModel.uiState.value.fundSummary.personalVaultBalanceBdt)
        assertEquals(1_000L, viewModel.uiState.value.fundSummary.forfeitedToSadaqahBdt)

        collector.cancel()
    }

    @Test
    fun `logging daily routine slot progress automatically updates locked weekly and monthly goals`() = runTest {
        val collector = backgroundScope.launch(testDispatcher) { viewModel.uiState.collect {} }

        val monthlyGoal = SmartGoal(
            id = "gm1", userId = "u_mgr", groupId = "g1", parentGoalId = null,
            horizon = GoalHorizon.MONTHLY, lifePriority = LifePriority.ACADEMIC_SKILL_CAREER,
            priorityRank = GoalPriorityRank.PRIMARY_MUST_DO, periodLabel = "Month 1",
            title = "Complete 3 Coaching Chapters", measurableMetric = "3 chapters",
            targetValue = 3, currentValue = 0, unit = "চ্যাপ্টার"
        )
        val weeklyGoal = SmartGoal(
            id = "gw1", userId = "u_mgr", groupId = "g1", parentGoalId = "gm1",
            horizon = GoalHorizon.WEEKLY, lifePriority = LifePriority.ACADEMIC_SKILL_CAREER,
            priorityRank = GoalPriorityRank.PRIMARY_MUST_DO, periodLabel = "Week 1",
            title = "Coaching 3 Chapters", measurableMetric = "3 chapters",
            targetValue = 3, currentValue = 0, unit = "চ্যাপ্টার"
        )
        fakeRepo.createSmartGoal(monthlyGoal)
        fakeRepo.createSmartGoal(weeklyGoal)

        val coachingSlot = WeeklyScheduleSlot(
            id = "s1", userId = "u_mgr", groupId = "g1", weeklyGoalId = "gw1",
            weeklyGoalTitle = "Week 1", title = "Coaching",
            slotType = ScheduleSlotType.FIXED_TIME, timeLabel = "8am-9am",
            daysOfWeek = setOf(RoutineDay.SATURDAY, RoutineDay.MONDAY, RoutineDay.WEDNESDAY),
            priorityRank = GoalPriorityRank.PRIMARY_MUST_DO
        )

        viewModel.logDailySlotProgress(coachingSlot, 1, "চ্যাপ্টার", "Sat Ch 1", null)
        viewModel.logDailySlotProgress(coachingSlot, 2, "চ্যাপ্টার", "Mon+Wed Ch 2 & 3", null)

        val updatedGoals = viewModel.uiState.value.goals.associateBy { it.id }
        assertEquals(100, updatedGoals.getValue("gw1").progressPercent)
        assertEquals(100, updatedGoals.getValue("gm1").progressPercent)

        collector.cancel()
    }

    @Test
    fun `creating unified 4-level LinkedIn cascade sets distinct targets and rolls up weekly input across all 4 horizons`() = runTest {
        val collector = backgroundScope.launch(testDispatcher) { viewModel.uiState.collect {} }

        viewModel.addGoalCascade(
            title = "LinkedIn Followers",
            unit = "টি",
            sixMonthTarget = 10_000,
            quarterTarget = 2_500,
            monthlyTarget = 800,
            weeklyTarget = 200,
            lifePriority = LifePriority.ACADEMIC_SKILL_CAREER,
            priorityRank = GoalPriorityRank.PRIMARY_MUST_DO
        )

        val created = viewModel.uiState.value.goals.filter { it.title == "LinkedIn Followers" }
        assertEquals(4, created.size)

        val weeklyGoal = created.first { it.horizon == GoalHorizon.WEEKLY }
        viewModel.logWeeklyGoalProgress(weeklyGoal, 100, "First 100 followers")

        val byHorizon = viewModel.uiState.value.goals
            .filter { it.title == "LinkedIn Followers" }
            .associateBy { it.horizon }

        assertEquals(100, byHorizon.getValue(GoalHorizon.WEEKLY).currentValue)
        assertEquals(200, byHorizon.getValue(GoalHorizon.WEEKLY).targetValue)
        assertEquals(100, byHorizon.getValue(GoalHorizon.MONTHLY).currentValue)
        assertEquals(800, byHorizon.getValue(GoalHorizon.MONTHLY).targetValue)
        assertEquals(100, byHorizon.getValue(GoalHorizon.QUARTERLY).currentValue)
        assertEquals(2_500, byHorizon.getValue(GoalHorizon.QUARTERLY).targetValue)
        assertEquals(100, byHorizon.getValue(GoalHorizon.SIX_MONTH).currentValue)
        assertEquals(10_000, byHorizon.getValue(GoalHorizon.SIX_MONTH).targetValue)

        collector.cancel()
    }
}

private class FakeAccountabilityRepository : AccountabilityRepository {
    private val userFlow = MutableStateFlow(
        UserProfile(
            id = "u_mgr",
            fullName = "তারিক ইসলাম",
            email = "tariq@test.com",
            avatarInitials = "TI",
            preferredLanguage = AppLanguage.BANGLA,
            covenantAccepted = true,
            privateMonthlyIncomeBdt = 30_000L
        )
    )

    private val groupFlow = MutableStateFlow(
        AccountabilityGroup(
            id = "g1",
            name = "Batch 1",
            description = "",
            inviteCode = "AOS-80P",
            managerUserId = "u_mgr",
            enabledFeatures = setOf(UnlockableFeature.FINANCIAL_VAULT_SADAQAH),
            members = listOf(
                GroupMember("m_mgr", "g1", "t1", "u_mgr", "Tariq", "TI", MemberRole.MANAGER),
                GroupMember("m_sadia", "g1", "t1", "u_sadia", "Sadia", "SK", MemberRole.MEMBER)
            )
        )
    )

    private val tasksFlow = MutableStateFlow(
        (1..5).map { idx ->
            DailyTask(
                id = "t$idx",
                userId = "u_mgr",
                groupId = "g1",
                weeklyGoalId = "wg1",
                weeklyGoalTitle = "Week 3",
                lifePriority = LifePriority.ACADEMIC_SKILL_CAREER,
                priorityRank = GoalPriorityRank.PRIMARY_MUST_DO,
                scheduledDateIso = "2026-11-24",
                title = "Task $idx",
                isCompleted = idx <= 3,
                isDefaultSeed = idx <= 4 // t1..t4 default, t5 user-created
            )
        }
    )

    private val rollup = CalculateGoalHierarchyRollupUseCase()
    private val rawGoalsFlow = MutableStateFlow<List<SmartGoal>>(emptyList())
    private val scheduleSlotsFlow = MutableStateFlow<List<WeeklyScheduleSlot>>(emptyList())
    private val progressLogsFlow = MutableStateFlow<List<DailyProgressLog>>(emptyList())
    private val habitsFlow = MutableStateFlow<List<Habit>>(emptyList())
    private val submissionsFlow = MutableStateFlow<List<WeeklySubmission>>(emptyList())
    private val fundEntriesFlow = MutableStateFlow<List<MonthlyFundEntry>>(emptyList())
    private val sadaqahFlow = MutableStateFlow<List<SadaqahDisbursement>>(emptyList())

    fun setCurrentUserId(userId: String) {
        userFlow.value = userFlow.value.copy(id = userId)
    }

    fun emitFundEntries(entries: List<MonthlyFundEntry>) {
        fundEntriesFlow.value = entries
    }

    override fun observeCurrentUser(): Flow<UserProfile> = userFlow
    override fun observeActiveGroup(): Flow<AccountabilityGroup> = groupFlow
    override fun observeGoals(): Flow<List<SmartGoal>> =
        kotlinx.coroutines.flow.combine(rawGoalsFlow, progressLogsFlow) { g, l ->
            rollup.computeRolledUpGoals(g, l)
        }
    override fun observeScheduleSlots(): Flow<List<WeeklyScheduleSlot>> = scheduleSlotsFlow
    override fun observeDailyProgressLogs(): Flow<List<DailyProgressLog>> = progressLogsFlow
    override fun observeDailyTasks(): Flow<List<DailyTask>> = tasksFlow
    override fun observeHabits(): Flow<List<Habit>> = habitsFlow
    override fun observeWeeklySubmissions(): Flow<List<WeeklySubmission>> = submissionsFlow
    override fun observeFundEntries(): Flow<List<MonthlyFundEntry>> = fundEntriesFlow
    override fun observeSadaqahDisbursements(): Flow<List<SadaqahDisbursement>> = sadaqahFlow
    override fun isLiveSupabaseConfigured(): Boolean = false

    override suspend fun setLanguage(language: AppLanguage) {
        userFlow.value = userFlow.value.copy(preferredLanguage = language)
    }

    override suspend fun acceptCovenantAndSignIn(
        fullName: String,
        email: String,
        monthlyIncomeBdt: Long
    ) {
        userFlow.value = userFlow.value.copy(
            fullName = fullName,
            email = email,
            privateMonthlyIncomeBdt = monthlyIncomeBdt,
            covenantAccepted = true
        )
    }

    override suspend fun updatePrivateMonthlyIncome(monthlyIncomeBdt: Long): Result<Unit> {
        userFlow.value = userFlow.value.copy(privateMonthlyIncomeBdt = monthlyIncomeBdt)
        return Result.success(Unit)
    }

    override suspend fun resetFundLedgerToFreshCycle(): Result<Unit> {
        fundEntriesFlow.value = emptyList()
        sadaqahFlow.value = emptyList()
        return Result.success(Unit)
    }

    override suspend fun createSmartGoal(goal: SmartGoal): Result<Unit> {
        rawGoalsFlow.value = rawGoalsFlow.value + goal.copy(currentValue = 0)
        return Result.success(Unit)
    }

    override suspend fun createGoalCascade(goals: List<SmartGoal>): Result<Unit> {
        rawGoalsFlow.value = rawGoalsFlow.value + goals.map { it.copy(currentValue = 0) }
        return Result.success(Unit)
    }

    override suspend fun deleteDefaultGoal(goalId: String): Result<Unit> {
        val target = rawGoalsFlow.value.firstOrNull { it.id == goalId }
            ?: return Result.failure(IllegalArgumentException("Not found"))
        if (!target.isDefaultSeed) return Result.failure(IllegalStateException("Not default"))
        rawGoalsFlow.value = rawGoalsFlow.value.filterNot { it.id == goalId }
        return Result.success(Unit)
    }

    override suspend fun createScheduleSlot(slot: WeeklyScheduleSlot): Result<Unit> {
        scheduleSlotsFlow.value = scheduleSlotsFlow.value + slot
        return Result.success(Unit)
    }

    override suspend fun deleteDefaultScheduleSlot(slotId: String): Result<Unit> {
        scheduleSlotsFlow.value = scheduleSlotsFlow.value.filterNot { it.id == slotId && it.isDefaultSeed }
        return Result.success(Unit)
    }

    override suspend fun logDailySlotProgress(log: DailyProgressLog, todayIso: String): Result<Unit> {
        val check = rollup.validateDailyProgressLog(log.completedUnits, log.makeupForDateIso ?: log.logDateIso, todayIso)
        if (check.isFailure) return check
        progressLogsFlow.value = progressLogsFlow.value + log
        return Result.success(Unit)
    }

    override suspend fun deleteDefaultProgressLog(logId: String): Result<Unit> {
        progressLogsFlow.value = progressLogsFlow.value.filterNot { it.id == logId && it.isDefaultSeed }
        return Result.success(Unit)
    }

    override suspend fun createDailyTask(task: DailyTask): Result<Unit> {
        tasksFlow.value = tasksFlow.value + task
        return Result.success(Unit)
    }

    override suspend fun toggleDailyTask(taskId: String): Result<Unit> {
        tasksFlow.value = tasksFlow.value.map {
            if (it.id == taskId) it.copy(isCompleted = !it.isCompleted) else it
        }
        return Result.success(Unit)
    }

    override suspend fun deleteDefaultDailyTask(taskId: String): Result<Unit> {
        val target = tasksFlow.value.firstOrNull { it.id == taskId }
            ?: return Result.failure(IllegalArgumentException("Not found"))
        if (!target.isDefaultSeed) return Result.failure(IllegalStateException("Not default"))
        tasksFlow.value = tasksFlow.value.filterNot { it.id == taskId }
        return Result.success(Unit)
    }

    override suspend fun createHabit(habit: Habit): Result<Unit> = Result.success(Unit)
    override suspend fun toggleHabitDay(habitId: String, dayIndex: Int): Result<Unit> =
        Result.success(Unit)

    override suspend fun deleteDefaultHabit(habitId: String): Result<Unit> {
        val target = habitsFlow.value.firstOrNull { it.id == habitId }
            ?: return Result.failure(IllegalArgumentException("Not found"))
        if (!target.isDefaultSeed) return Result.failure(IllegalStateException("Not default"))
        habitsFlow.value = habitsFlow.value.filterNot { it.id == habitId }
        return Result.success(Unit)
    }

    override suspend fun clearAllDefaultSeedItems(): Result<Unit> {
        rawGoalsFlow.value = rawGoalsFlow.value.filterNot { it.isDefaultSeed }
        scheduleSlotsFlow.value = scheduleSlotsFlow.value.filterNot { it.isDefaultSeed }
        progressLogsFlow.value = progressLogsFlow.value.filterNot { it.isDefaultSeed }
        tasksFlow.value = tasksFlow.value.filterNot { it.isDefaultSeed }
        habitsFlow.value = habitsFlow.value.filterNot { it.isDefaultSeed }
        return Result.success(Unit)
    }
    override suspend fun shareTodayUpdateWithTeam(note: String): Result<Unit> = Result.success(Unit)
    override suspend fun submitWeeklyReview(submission: WeeklySubmission): Result<Unit> =
        Result.success(Unit)
    override suspend fun encourageSubmission(submissionId: String): Result<Unit> =
        Result.success(Unit)
    override suspend fun verifySubmissionAsCaptain(submissionId: String): Result<Unit> =
        Result.success(Unit)
    override suspend fun addGroupMember(
        fullName: String,
        subTeamId: String?,
        role: MemberRole
    ): Result<Unit> = Result.success(Unit)
    override suspend fun removeGroupMember(memberId: String): Result<Unit> = Result.success(Unit)
    override suspend fun rotateSubTeamCaptain(subTeamId: String, nextMonthKey: String): Result<Unit> =
        Result.success(Unit)

    override suspend fun toggleGroupFeature(
        feature: UnlockableFeature,
        enabled: Boolean
    ): Result<Unit> {
        val current = groupFlow.value.enabledFeatures
        groupFlow.value = groupFlow.value.copy(
            enabledFeatures = if (enabled) current + feature else current - feature
        )
        return Result.success(Unit)
    }

    override suspend fun setMemberFeatureOverride(
        memberId: String,
        feature: UnlockableFeature,
        unlocked: Boolean?
    ): Result<Unit> {
        groupFlow.value = groupFlow.value.copy(
            members = groupFlow.value.members.map { m ->
                if (m.id == memberId) {
                    val map = if (unlocked == null) m.featureOverrides - feature
                    else m.featureOverrides + (feature to unlocked)
                    m.copy(featureOverrides = map)
                } else m
            }
        )
        return Result.success(Unit)
    }

    override suspend fun publishMonthlyResults(
        monthKey: String,
        monthDisplayLabel: String,
        welfareProjectTitle: String
    ): Result<Unit> = Result.success(Unit)
}
