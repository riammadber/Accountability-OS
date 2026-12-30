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
            calculateFundSettlement = CalculateMonthlyFundSettlementUseCase(),
            computationDispatcher = testDispatcher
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
    fun `updating monthly income to 10000 BDT dynamically updates demo and active fund entries while preserving settled history`() = runTest {
        val collector = backgroundScope.launch(testDispatcher) { viewModel.uiState.collect {} }

        fakeRepo.emitFundEntries(
            listOf(
                MonthlyFundEntry("f1", "g1", "m_mgr", "2026-01", "Jan", 1, true, 92, 10, 3_000L, FundDestination.PERSONAL_FUND, isDefaultSeed = true),
                MonthlyFundEntry("f2", "g1", "m_mgr", "2026-02", "Feb", 2, false, 86, 5, 1_500L, FundDestination.PERSONAL_FUND, isDefaultSeed = true),
                MonthlyFundEntry("f5", "g1", "m_mgr", "2026-05", "May", 5, false, 74, 10, 3_000L, FundDestination.SADAQAH_FUND, isDefaultSeed = true)
            )
        )

        viewModel.updateMonthlyIncome(10_000L)

        // 10% of 10,000 (1,000) + 5% of 10,000 (500) = 1,500 Personal Vault; 10% failed May = 1,000 Sadaqah
        assertEquals(1_500L, viewModel.uiState.value.fundSummary.personalVaultBalanceBdt)
        assertEquals(1_000L, viewModel.uiState.value.fundSummary.forfeitedToSadaqahBdt)

        // Settled real (non-default, non-active) entries must NOT be mutated retroactively when income changes again
        fakeRepo.emitFundEntries(
            listOf(
                MonthlyFundEntry("f_real_settled", "g1", "m_mgr", "2026-01", "Jan Real", 1, true, 92, 10, 1_000L, FundDestination.PERSONAL_FUND, isCurrentActiveMonth = false, isDefaultSeed = false),
                MonthlyFundEntry("f_real_active", "g1", "m_mgr", "2026-02", "Feb Active", 2, false, 0, 5, 500L, FundDestination.PERSONAL_FUND, isCurrentActiveMonth = true, isDefaultSeed = false)
            )
        )
        viewModel.updateMonthlyIncome(20_000L)
        val entriesById = viewModel.uiState.value.fundSummary.entries.associateBy { it.id }
        assertEquals(1_000L, entriesById["f_real_settled"]?.amountBdt)
        assertEquals(1_000L, entriesById["f_real_active"]?.amountBdt) // 5% of 20,000

        collector.cancel()
    }

    @Test
    fun `logging daily routine slot progress automatically updates locked weekly and monthly goals`() = runTest {
        val collector = backgroundScope.launch(testDispatcher) { viewModel.uiState.collect {} }

        val monthlyGoal = SmartGoal(
            id = "gm1", userId = "u_mgr", groupId = "g1", parentGoalId = null,
            horizon = GoalHorizon.MONTHLY, lifePriority = LifePriority.CAREER_PROFESSIONAL,
            priorityRank = GoalPriorityRank.PRIMARY_MUST_DO, periodLabel = "Month 1",
            title = "Complete 3 Coaching Chapters", measurableMetric = "3 chapters",
            targetValue = 3.0, currentValue = 0.0, unit = "চ্যাপ্টার"
        )
        val weeklyGoal = SmartGoal(
            id = "gw1", userId = "u_mgr", groupId = "g1", parentGoalId = "gm1",
            horizon = GoalHorizon.WEEKLY, lifePriority = LifePriority.CAREER_PROFESSIONAL,
            priorityRank = GoalPriorityRank.PRIMARY_MUST_DO, periodLabel = "Week 1",
            title = "Coaching 3 Chapters", measurableMetric = "3 chapters",
            targetValue = 3.0, currentValue = 0.0, unit = "চ্যাপ্টার"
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

        viewModel.logDailySlotProgress(coachingSlot, 1.0, "চ্যাপ্টার", "Sat Ch 1", null)
        viewModel.logDailySlotProgress(coachingSlot, 2.0, "চ্যাপ্টার", "Mon+Wed Ch 2 & 3", null)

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
            sixMonthTarget = 10_000.0,
            quarterTarget = 2_500.0,
            monthlyTarget = 800.0,
            weeklyTarget = 200.0,
            lifePriority = LifePriority.CAREER_PROFESSIONAL,
            priorityRank = GoalPriorityRank.PRIMARY_MUST_DO
        )

        val created = viewModel.uiState.value.goals.filter { it.title == "LinkedIn Followers" }
        assertEquals(4, created.size)

        val weeklyGoal = created.first { it.horizon == GoalHorizon.WEEKLY }
        viewModel.logWeeklyGoalProgress(weeklyGoal, 100.0, "First 100 followers")

        val byHorizon = viewModel.uiState.value.goals
            .filter { it.title == "LinkedIn Followers" }
            .associateBy { it.horizon }

        assertEquals(100.0, byHorizon.getValue(GoalHorizon.WEEKLY).currentValue, 0.001)
        assertEquals(200.0, byHorizon.getValue(GoalHorizon.WEEKLY).targetValue, 0.001)
        assertEquals(100.0, byHorizon.getValue(GoalHorizon.MONTHLY).currentValue, 0.001)
        assertEquals(800.0, byHorizon.getValue(GoalHorizon.MONTHLY).targetValue, 0.001)
        assertEquals(100.0, byHorizon.getValue(GoalHorizon.QUARTERLY).currentValue, 0.001)
        assertEquals(2_500.0, byHorizon.getValue(GoalHorizon.QUARTERLY).targetValue, 0.001)
        assertEquals(100.0, byHorizon.getValue(GoalHorizon.SIX_MONTH).currentValue, 0.001)
        assertEquals(10_000.0, byHorizon.getValue(GoalHorizon.SIX_MONTH).targetValue, 0.001)

        // Verify startDateIso (today) and distinct horizon dueDateIso values are saved in the system
        assertTrue(byHorizon.getValue(GoalHorizon.WEEKLY).startDateIso.isNotBlank())
        assertTrue(byHorizon.getValue(GoalHorizon.WEEKLY).dueDateIso.isNotBlank())
        assertTrue(byHorizon.getValue(GoalHorizon.MONTHLY).dueDateIso.isNotBlank())
        assertTrue(byHorizon.getValue(GoalHorizon.QUARTERLY).dueDateIso.isNotBlank())
        assertTrue(byHorizon.getValue(GoalHorizon.SIX_MONTH).dueDateIso.isNotBlank())
        assertNotEquals(
            byHorizon.getValue(GoalHorizon.WEEKLY).dueDateIso,
            byHorizon.getValue(GoalHorizon.SIX_MONTH).dueDateIso
        )

        // Attempting to input 50,000 when weekly target is 200 MUST be blocked so 6M quota stays safe!
        viewModel.logWeeklyGoalProgress(weeklyGoal, 50_000.0, "Accidental huge input")
        val afterOverflowAttempt = viewModel.uiState.value.goals
            .filter { it.title == "LinkedIn Followers" }
            .associateBy { it.horizon }
        assertEquals(100.0, afterOverflowAttempt.getValue(GoalHorizon.WEEKLY).currentValue, 0.001)
        assertEquals(100.0, afterOverflowAttempt.getValue(GoalHorizon.SIX_MONTH).currentValue, 0.001)

        collector.cancel()
    }

    @Test
    fun `logging decimal hours 1_2 and 1_5 toward 5 hour weekly goal updates progress cleanly without overflow`() = runTest {
        val collector = backgroundScope.launch(testDispatcher) { viewModel.uiState.collect {} }

        viewModel.addGoalCascade(
            title = "Deep Study Hours",
            unit = "ঘণ্টা",
            sixMonthTarget = 120.0,
            quarterTarget = 60.0,
            monthlyTarget = 20.0,
            weeklyTarget = 5.0,
            lifePriority = LifePriority.ACADEMIC_JOB,
            priorityRank = GoalPriorityRank.PRIMARY_MUST_DO
        )

        val weeklyGoal = viewModel.uiState.value.goals.first {
            it.title == "Deep Study Hours" && it.horizon == GoalHorizon.WEEKLY
        }

        // Day 1: 1.2 hours, Day 2: 1.5 hours -> total 2.7 / 5 (54%)
        viewModel.updateWeeklyGoalDayProgress(weeklyGoal, java.time.LocalDate.now().toString(), 1.2, "Morning")
        viewModel.logWeeklyGoalProgress(weeklyGoal, 1.5, "Evening")

        val updated = viewModel.uiState.value.goals
            .filter { it.title == "Deep Study Hours" }
            .associateBy { it.horizon }

        assertEquals(2.7, updated.getValue(GoalHorizon.WEEKLY).currentValue, 0.001)
        assertEquals(54, updated.getValue(GoalHorizon.WEEKLY).progressPercent)
        assertEquals(2.7, updated.getValue(GoalHorizon.MONTHLY).currentValue, 0.001)
        assertEquals(2.7, updated.getValue(GoalHorizon.SIX_MONTH).currentValue, 0.001)

        // Attempting to add 2.4 more (2.7 + 2.4 = 5.1 > 5.0) is blocked cleanly!
        viewModel.logWeeklyGoalProgress(updated.getValue(GoalHorizon.WEEKLY), 2.4, "Too much")
        val afterBlocked = viewModel.uiState.value.goals.first {
            it.title == "Deep Study Hours" && it.horizon == GoalHorizon.WEEKLY
        }
        assertEquals(2.7, afterBlocked.currentValue, 0.001)

        collector.cancel()
    }

    @Test
    fun `saving daily time log updates separate time percentage and enforces 80 percent target threshold`() = runTest {
        val collector = backgroundScope.launch(testDispatcher) { viewModel.uiState.collect {} }

        // 2 hours (120m) planned, 1 hour 35 mins (95m) worked = 79.2% (Below Target -> Red)
        viewModel.saveDailyTimeTracking(plannedMinutes = 120, actualMinutes = 95, note = "Study")
        val timeSummary = viewModel.uiState.value.goalFlowSummary.timeSummary
        assertEquals(120, timeSummary.plannedMinutes)
        assertEquals(95, timeSummary.actualMinutes)
        assertEquals(79.2, timeSummary.completionPercent, 0.01)
        assertFalse(timeSummary.isOnTarget)

        // Add 5 more minutes (100m / 120m = 83.3% -> On Target -> Green)
        viewModel.saveDailyTimeTracking(plannedMinutes = 120, actualMinutes = 100, note = "Completed")
        val updatedTime = viewModel.uiState.value.goalFlowSummary.timeSummary
        assertEquals(83.3, updatedTime.completionPercent, 0.01)
        assertTrue(updatedTime.isOnTarget)

        collector.cancel()
    }

    @Test
    fun `adding habit with specific scheduled weekdays stores exact RoutineDays and updates target count`() = runTest {
        val collector = backgroundScope.launch(testDispatcher) { viewModel.uiState.collect {} }

        val pickedDays = setOf(
            RoutineDay.SATURDAY,
            RoutineDay.MONDAY,
            RoutineDay.WEDNESDAY,
            RoutineDay.FRIDAY
        )
        viewModel.addHabit(
            title = "সকালে হাঁটা",
            tier = HabitTier.FIRST_MUST_DO,
            lifePriority = LifePriority.HEALTH,
            scheduledDays = pickedDays
        )

        val saved = viewModel.uiState.value.habits.first { it.title == "সকালে হাঁটা" }
        assertEquals(pickedDays, saved.scheduledDays)
        assertEquals(4, saved.targetDaysPerWeek)
        assertEquals(4, saved.effectiveTargetDaysPerWeek)

        collector.cancel()
    }

    @Test
    fun `toggling todo and habit blocks expired dates past next-day midnight while allowing today and yesterday`() = runTest {
        val collector = backgroundScope.launch(testDispatcher) { viewModel.uiState.collect {} }

        val todayIso = java.time.LocalDate.now().toString()
        val yesterdayIso = java.time.LocalDate.now().minusDays(1).toString()
        val expiredIso = java.time.LocalDate.now().minusDays(2).toString()

        fakeRepo.emitTasksForDates(
            listOf(
                DailyTask("task_today", "u_mgr", "g1", "gw1", "Goal", LifePriority.CAREER_PROFESSIONAL, GoalPriorityRank.PRIMARY_MUST_DO, todayIso, "Today task", false),
                DailyTask("task_yest", "u_mgr", "g1", "gw1", "Goal", LifePriority.CAREER_PROFESSIONAL, GoalPriorityRank.PRIMARY_MUST_DO, yesterdayIso, "Yesterday task", false),
                DailyTask("task_old", "u_mgr", "g1", "gw1", "Goal", LifePriority.CAREER_PROFESSIONAL, GoalPriorityRank.PRIMARY_MUST_DO, expiredIso, "Expired task", false)
            )
        )

        viewModel.toggleDailyTask("task_today")
        viewModel.toggleDailyTask("task_yest")
        viewModel.toggleDailyTask("task_old")

        val tasksById = viewModel.uiState.value.dailyTasks.associateBy { it.id }
        assertTrue(tasksById.getValue("task_today").isCompleted)
        assertTrue(tasksById.getValue("task_yest").isCompleted)
        assertFalse(tasksById.getValue("task_old").isCompleted) // Locked past next-day midnight!

        viewModel.addHabit(
            title = "Daily Walk",
            tier = HabitTier.FIRST_MUST_DO,
            lifePriority = LifePriority.HEALTH,
            scheduledDays = RoutineDay.entries.toSet()
        )
        val habitId = viewModel.uiState.value.habits.first { it.title == "Daily Walk" }.id

        viewModel.toggleHabitDate(habitId, todayIso)
        viewModel.toggleHabitDate(habitId, yesterdayIso)
        viewModel.toggleHabitDate(habitId, expiredIso)

        val updatedHabit = viewModel.uiState.value.habits.first { it.id == habitId }
        assertTrue(todayIso in updatedHabit.completedDates)
        assertTrue(yesterdayIso in updatedHabit.completedDates)
        assertFalse(expiredIso in updatedHabit.completedDates) // Locked past next-day midnight!

        collector.cancel()
    }

    @Test
    fun `creating weekly-only, monthly-only, and auto-cascaded custom unit goals follows 6-slot quota`() = runTest {
        val collector = backgroundScope.launch(testDispatcher) { viewModel.uiState.collect {} }

        // 1. Auto-cascade from Weekly = 5 with custom unit "পাতা" -> 5 / 20 / 60 / 120
        viewModel.addScopedGoal(
            title = "Custom Unit Reading",
            unit = "পাতা",
            creationScope = GoalCreationScope.FULL_CASCADE,
            sixMonthTarget = null,
            quarterTarget = null,
            monthlyTarget = null,
            weeklyTarget = 5.0,
            lifePriority = LifePriority.SELF_GROWTH,
            priorityRank = GoalPriorityRank.PRIMARY_MUST_DO
        )
        val cascaded = viewModel.uiState.value.goals.filter { it.title == "Custom Unit Reading" }.associateBy { it.horizon }
        assertEquals(4, cascaded.size)
        assertEquals("পাতা", cascaded.getValue(GoalHorizon.WEEKLY).unit)
        assertEquals(5.0, cascaded.getValue(GoalHorizon.WEEKLY).targetValue, 0.001)
        assertEquals(20.0, cascaded.getValue(GoalHorizon.MONTHLY).targetValue, 0.001)
        assertEquals(60.0, cascaded.getValue(GoalHorizon.QUARTERLY).targetValue, 0.001)
        assertEquals(120.0, cascaded.getValue(GoalHorizon.SIX_MONTH).targetValue, 0.001)

        // 2. Weekly-Only lock creates ONLY 1 Weekly goal (no Monthly/Quarter/6M)
        viewModel.addScopedGoal(
            title = "Sprint Only",
            unit = "মাইল",
            creationScope = GoalCreationScope.WEEKLY_ONLY,
            sixMonthTarget = null,
            quarterTarget = null,
            monthlyTarget = null,
            weeklyTarget = 10.0,
            lifePriority = LifePriority.HEALTH,
            priorityRank = GoalPriorityRank.SECONDARY_IMPORTANT
        )
        val sprintGoals = viewModel.uiState.value.goals.filter { it.title == "Sprint Only" }
        assertEquals(1, sprintGoals.size)
        assertEquals(GoalHorizon.WEEKLY, sprintGoals.single().horizon)
        assertNull(sprintGoals.single().parentGoalId)

        // 3. Monthly-Only lock creates ONLY 1 Monthly goal
        viewModel.addScopedGoal(
            title = "Monthly Budget Target",
            unit = "হাজার",
            creationScope = GoalCreationScope.MONTHLY_ONLY,
            sixMonthTarget = null,
            quarterTarget = null,
            monthlyTarget = 40.0,
            weeklyTarget = null,
            lifePriority = LifePriority.FINANCIAL,
            priorityRank = GoalPriorityRank.PRIMARY_MUST_DO
        )
        val monthlyGoals = viewModel.uiState.value.goals.filter { it.title == "Monthly Budget Target" }
        assertEquals(1, monthlyGoals.size)
        assertEquals(GoalHorizon.MONTHLY, monthlyGoals.single().horizon)
        assertNull(monthlyGoals.single().parentGoalId)

        collector.cancel()
    }

    @Test
    fun `user can directly delete own To-Do while Goal and Habit deletion require Manager approval`() = runTest {
        val collector = backgroundScope.launch(testDispatcher) { viewModel.uiState.collect {} }

        // 1. User can directly delete user-created To-Do (t5 has isDefaultSeed = false)
        assertTrue(viewModel.uiState.value.dailyTasks.any { it.id == "t5" })
        viewModel.deleteDailyTask("t5")
        assertFalse(viewModel.uiState.value.dailyTasks.any { it.id == "t5" })

        // 2. Member Sadia creates a user Goal cascade & Habit and requests deletion
        fakeRepo.setCurrentUserId("u_sadia")
        viewModel.addScopedGoal(
            title = "Arabic Grammar",
            unit = "অধ্যায়",
            creationScope = GoalCreationScope.FULL_CASCADE,
            sixMonthTarget = null,
            quarterTarget = null,
            monthlyTarget = null,
            weeklyTarget = 2.0,
            lifePriority = LifePriority.SPIRITUAL,
            priorityRank = GoalPriorityRank.PRIMARY_MUST_DO
        )
        val weeklyGoal = viewModel.uiState.value.goals.first {
            it.title == "Arabic Grammar" && it.horizon == GoalHorizon.WEEKLY
        }
        viewModel.addHabit(
            title = "Tahajjud",
            tier = HabitTier.FIRST_MUST_DO,
            lifePriority = LifePriority.SPIRITUAL,
            scheduledDays = setOf(RoutineDay.SATURDAY, RoutineDay.MONDAY)
        )
        val habit = viewModel.uiState.value.habits.first { it.title == "Tahajjud" }

        // 3. Sadia requests deletion -> items STAY alive, requests appear in pendingDeletionRequests
        viewModel.requestGoalDeletion(weeklyGoal.id, "Scope changed")
        viewModel.requestHabitDeletion(habit.id, "Rescheduling")
        assertEquals(2, viewModel.uiState.value.pendingDeletionRequests.size)
        assertEquals(4, viewModel.uiState.value.goals.count { it.title == "Arabic Grammar" })
        assertTrue(viewModel.uiState.value.habits.any { it.id == habit.id })

        // 4. Switch to Manager (u_mgr): Manager rejects Habit request -> Habit stays alive
        fakeRepo.setCurrentUserId("u_mgr")
        val habitReq = viewModel.uiState.value.pendingDeletionRequests.first { it.targetType == DeletionTargetType.HABIT }
        viewModel.rejectDeletionRequest(habitReq.id)
        assertTrue(viewModel.uiState.value.habits.any { it.id == habit.id })
        assertEquals(1, viewModel.uiState.value.pendingDeletionRequests.size)

        // 5. Manager approves Sadia's Goal request -> entire 4-level Goal cascade is deleted!
        val goalReq = viewModel.uiState.value.pendingDeletionRequests.first { it.targetType == DeletionTargetType.GOAL }
        viewModel.approveDeletionRequest(goalReq.id)
        assertEquals(0, viewModel.uiState.value.goals.count { it.title == "Arabic Grammar" })
        assertTrue(viewModel.uiState.value.pendingDeletionRequests.isEmpty())

        // 6. Peer-Manager Rule: Manager 1 (u_mgr) requests deletion of OWN goal -> Manager 1 CANNOT self-approve,
        //    but Co-Manager 2 (u_comgr) CAN approve it!
        viewModel.addScopedGoal(
            title = "Manager Own Goal",
            unit = "টি",
            creationScope = GoalCreationScope.WEEKLY_ONLY,
            sixMonthTarget = null,
            quarterTarget = null,
            monthlyTarget = null,
            weeklyTarget = 3.0,
            lifePriority = LifePriority.CAREER_PROFESSIONAL,
            priorityRank = GoalPriorityRank.PRIMARY_MUST_DO
        )
        val mgrGoal = viewModel.uiState.value.goals.first { it.title == "Manager Own Goal" }
        viewModel.requestGoalDeletion(mgrGoal.id, "Typo")
        val mgrReq = viewModel.uiState.value.pendingDeletionRequests.single()

        // Manager 1 tries to approve own request -> blocked! Goal remains!
        viewModel.approveDeletionRequest(mgrReq.id)
        assertTrue(viewModel.uiState.value.goals.any { it.id == mgrGoal.id })
        assertEquals(1, viewModel.uiState.value.pendingDeletionRequests.size)

        // Promote Sadia to Co-Manager and switch to Sadia -> Co-Manager approves Manager 1's request!
        viewModel.setMemberManagerRole("m_sadia", makeManager = true)
        fakeRepo.setCurrentUserId("u_sadia")
        viewModel.approveDeletionRequest(mgrReq.id)
        assertFalse(viewModel.uiState.value.goals.any { it.id == mgrGoal.id })
        assertTrue(viewModel.uiState.value.pendingDeletionRequests.isEmpty())

        collector.cancel()
    }

    @Test
    fun `clearing default items preserves real non-default fund entries and hides demo banner`() = runTest {
        val collector = backgroundScope.launch(testDispatcher) { viewModel.uiState.collect {} }

        fakeRepo.emitFundEntries(
            listOf(
                MonthlyFundEntry("f_demo", "g1", "m_mgr", "2026-01", "Jan Demo", 1, true, 90, 10, 3_000L, FundDestination.PERSONAL_FUND, isDefaultSeed = true),
                MonthlyFundEntry("f_real_1", "g1", "m_mgr", "2026-11", "Nov Real", 1, true, 92, 10, 3_000L, FundDestination.PERSONAL_FUND, isDefaultSeed = false),
                MonthlyFundEntry("f_real_2", "g1", "m_mgr", "2026-12", "Dec Real", 2, false, 88, 5, 1_500L, FundDestination.PERSONAL_FUND, isDefaultSeed = false)
            )
        )
        assertTrue(viewModel.uiState.value.hasDefaultFundData)

        viewModel.clearAllDefaultItems()

        assertFalse(viewModel.uiState.value.hasDefaultFundData)
        assertEquals(2, viewModel.uiState.value.fundSummary.entries.size)
        assertTrue(viewModel.uiState.value.fundSummary.entries.all { !it.isDefaultSeed })

        collector.cancel()
    }

    @Test
    fun `weekly review submission uses unified GoalFlow overall score even when no daily To-Dos exist`() = runTest {
        val collector = backgroundScope.launch(testDispatcher) { viewModel.uiState.collect {} }

        // Clear all To-Dos (0 tasks -> old scoreSummary would be 0%)
        fakeRepo.emitTasksForDates(emptyList())

        // Create 1 Weekly Goal & complete 100% of it (with 0 habits defined, B-08 caps Overall at 70%)
        viewModel.addScopedGoal(
            title = "Ship Feature",
            unit = "টি",
            creationScope = GoalCreationScope.WEEKLY_ONLY,
            sixMonthTarget = null,
            quarterTarget = null,
            monthlyTarget = null,
            weeklyTarget = 4.0,
            lifePriority = LifePriority.CAREER_PROFESSIONAL,
            priorityRank = GoalPriorityRank.PRIMARY_MUST_DO
        )
        val wg = viewModel.uiState.value.goals.single()
        val today = java.time.LocalDate.now()
        viewModel.updateWeeklyGoalDayProgress(wg, today.toString(), 4.0, "Done")

        // Without any habits defined, Overall = 70% (Goal 100% * 0.70 + Habit 0% * 0.30)
        viewModel.submitWeeklyReview(
            weekLabel = "Week 1 (Goals Only)",
            weeklyTarget = "Ship Feature",
            completedSummary = "4/4 completed",
            whyNotMet = "",
            nextWeekImprovement = "Add daily habits"
        )
        val firstSubmitted = viewModel.uiState.value.weeklySubmissions.first()
        assertEquals(70, firstSubmitted.completionPercentage)
        assertFalse(firstSubmitted.isTargetMet)

        // Now add 1 Primary Habit scheduled today & complete it -> Overall reaches 100%
        val todayRoutineDay = RoutineDay.fromIsoDayOfWeek(today.dayOfWeek.value)
        viewModel.addHabit(
            title = "Morning Reading",
            tier = HabitTier.FIRST_MUST_DO,
            lifePriority = LifePriority.SELF_GROWTH,
            scheduledDays = setOf(todayRoutineDay)
        )
        val addedHabit = viewModel.uiState.value.habits.first { it.title == "Morning Reading" }
        viewModel.toggleHabitDate(addedHabit.id, today.toString())

        viewModel.submitWeeklyReview(
            weekLabel = "Week 1",
            weeklyTarget = "Ship Feature",
            completedSummary = "4/4 completed + habit done",
            whyNotMet = "",
            nextWeekImprovement = "Keep going"
        )

        val submitted = viewModel.uiState.value.weeklySubmissions.first()
        assertEquals(100, submitted.completionPercentage)
        assertTrue(submitted.isTargetMet)

        // B-12: Encouraging the same submission twice in a session only increments once
        val subId = submitted.id
        val initialEncourageCount = submitted.encouragementsCount
        viewModel.encourageSubmission(subId)
        viewModel.encourageSubmission(subId)
        val afterEncourage = viewModel.uiState.value.weeklySubmissions.first { it.id == subId }
        assertEquals(initialEncourageCount + 1, afterEncourage.encouragementsCount)
        assertTrue(subId in viewModel.uiState.value.encouragedSubmissionIds)

        collector.cancel()
    }

    @Test
    fun `adding progressive next-week goal under monthly parent preserves 6-goal quota`() = runTest {
        val collector = backgroundScope.launch(testDispatcher) { viewModel.uiState.collect {} }

        viewModel.addScopedGoal(
            title = "Write Articles",
            unit = "টি",
            creationScope = GoalCreationScope.FULL_CASCADE,
            sixMonthTarget = 120.0,
            quarterTarget = 60.0,
            monthlyTarget = 20.0,
            weeklyTarget = 5.0,
            lifePriority = LifePriority.CAREER_PROFESSIONAL,
            priorityRank = GoalPriorityRank.PRIMARY_MUST_DO
        )
        assertEquals(1, viewModel.uiState.value.goalQuotaStatus.primaryCascadeCount)

        val monthly = viewModel.uiState.value.goals.first { it.horizon == GoalHorizon.MONTHLY }
        val nextWeekTimeline = com.accountabilityos.domain.usecase.GoalTimelineCalculator()
            .computeActiveWeekTimeline("2026-12-01", todayIso = "2026-12-08")
        val prompt = com.accountabilityos.domain.usecase.NextWeekGoalPrompt(
            monthlyGoal = monthly,
            previousWeeklyGoal = viewModel.uiState.value.goals.first { it.horizon == GoalHorizon.WEEKLY },
            timeline = nextWeekTimeline,
            monthlyCompletedSoFar = 4.0,
            remainingMonthlyTarget = 16.0,
            remainingWeeksInMonth = 3,
            suggestedWeeklyTarget = 5.33
        )

        viewModel.addNextWeekGoal(prompt, customTitle = "Write Articles — W2", weeklyTarget = 6.0)

        // Two Weekly goals exist under the same Monthly parent, yet quota remains 1 initiative!
        val weeklies = viewModel.uiState.value.goals.filter { it.horizon == GoalHorizon.WEEKLY && it.parentGoalId == monthly.id }
        assertEquals(2, weeklies.size)
        assertEquals(1, viewModel.uiState.value.goalQuotaStatus.primaryCascadeCount)
        assertEquals(1, viewModel.uiState.value.goalQuotaStatus.totalActiveInitiatives)

        collector.cancel()
    }

    @Test
    fun `syncAndSignOut cancels logout and keeps data safe when cloud sync fails`() = runTest {
        val collector = backgroundScope.launch(testDispatcher) { viewModel.uiState.collect {} }
        val snackbars = mutableListOf<String>()
        val snackJob = backgroundScope.launch(testDispatcher) {
            viewModel.snackbarEvents.collect { snackbars += it }
        }

        fakeRepo.liveSupabaseConfigured = true
        fakeRepo.pendingOutboxFlow.value = 3
        fakeRepo.nextSyncResult = Result.failure(
            IllegalStateException("Unable to resolve host\nURL: https://x.supabase.co\nHeaders: [apikey=[SECRET_KEY]]")
        )

        viewModel.syncAndSignOut()

        assertEquals(0, fakeRepo.signOutCalls)
        assertEquals(1, snackbars.size)
        assertFalse(snackbars.first().contains("SECRET_KEY"))
        assertFalse(snackbars.first().contains("URL:"))

        snackJob.cancel()
        collector.cancel()
    }

    @Test
    fun `syncAndSignOut cancels logout when outbox items remain pending after sync`() = runTest {
        val collector = backgroundScope.launch(testDispatcher) { viewModel.uiState.collect {} }
        val snackbars = mutableListOf<String>()
        val snackJob = backgroundScope.launch(testDispatcher) {
            viewModel.snackbarEvents.collect { snackbars += it }
        }

        fakeRepo.liveSupabaseConfigured = true
        fakeRepo.pendingOutboxFlow.value = 2
        fakeRepo.clearOutboxOnSyncSuccess = false
        fakeRepo.nextSyncResult = Result.success(1)

        viewModel.syncAndSignOut()

        assertEquals(0, fakeRepo.signOutCalls)
        assertEquals(1, snackbars.size)
        assertTrue(snackbars.first().contains("2"))

        snackJob.cancel()
        collector.cancel()
    }

    @Test
    fun `syncAndSignOut signs out cleanly once all pending outbox items sync`() = runTest {
        val collector = backgroundScope.launch(testDispatcher) { viewModel.uiState.collect {} }

        fakeRepo.liveSupabaseConfigured = true
        fakeRepo.pendingOutboxFlow.value = 2
        fakeRepo.clearOutboxOnSyncSuccess = true
        fakeRepo.nextSyncResult = Result.success(2)

        viewModel.syncAndSignOut()

        assertEquals(1, fakeRepo.signOutCalls)

        collector.cancel()
    }

    @Test
    fun `BUG-10 super admin auto refreshes all groups after resolving join request`() = runTest {
        val collector = backgroundScope.launch(testDispatcher) { viewModel.uiState.collect {} }

        fakeRepo.setSuperAdmin(true)
        fakeRepo.superAdminGroupsResult = listOf(
            AccountabilityGroup(
                id = "g_other",
                name = "Other Group",
                description = "",
                inviteCode = "AOS-999",
                managerUserId = "u_other",
                enabledFeatures = emptySet(),
                members = emptyList()
            )
        )

        viewModel.resolveGroupJoinRequest("m_pending", approve = true)

        assertEquals(1, fakeRepo.fetchAllGroupsCalls)
        assertEquals(1, viewModel.uiState.value.superAdminAllGroups.size)
        assertEquals("g_other", viewModel.uiState.value.superAdminAllGroups.first().id)

        collector.cancel()
    }

    @Test
    fun `resend verification enforces 60s cooldown and unverified login exposes inline resend email`() = runTest {
        val collector = backgroundScope.launch(testDispatcher) { viewModel.uiState.collect {} }

        // 1. Login failure with Email not confirmed sets unverifiedLoginEmail
        fakeRepo.nextLoginResult = Result.failure(IllegalStateException("Email not confirmed"))
        viewModel.loginWithPassword("test@example.com", "secret123")
        assertEquals("test@example.com", viewModel.uiState.value.unverifiedLoginEmail)

        // 2. First resend succeeds & activates cooldown; immediate second call is blocked
        viewModel.resendSignUpVerificationLink("test@example.com")
        assertEquals(1, fakeRepo.resendVerificationCalls)
        assertTrue(viewModel.uiState.value.resendCooldownUntilEpochMs > System.currentTimeMillis())

        viewModel.resendSignUpVerificationLink("test@example.com")
        assertEquals(1, fakeRepo.resendVerificationCalls)

        // 3. Expired deep-link event populates banner and dismiss clears it
        fakeRepo.reportAuthDeepLinkError("otp_expired", "Email link is invalid or has expired", true, false)
        assertNotNull(viewModel.uiState.value.authDeepLinkBannerMessage)
        assertFalse(viewModel.uiState.value.authDeepLinkErrorIsRecovery)

        viewModel.dismissAuthDeepLinkError()
        assertNull(viewModel.uiState.value.authDeepLinkBannerMessage)

        collector.cancel()
    }

    @Test
    fun `inviteOrAddMemberByEmail handles direct add, invitation sent for grouped user, already in group, and user not found`() = runTest {
        val collector = backgroundScope.launch(testDispatcher) { viewModel.uiState.collect {} }
        val snackbars = mutableListOf<String>()
        val snackJob = backgroundScope.launch(testDispatcher) {
            viewModel.snackbarEvents.collect { snackbars += it }
        }

        // 1. Solo user -> Added directly
        fakeRepo.nextEmailInviteResult = Result.success(
            EmailMemberInviteResult(EmailMemberInviteOutcome.ADDED_DIRECTLY, "Sadia", "sadia@test.com")
        )
        viewModel.inviteOrAddMemberByEmail("sadia@test.com", "t1")
        assertTrue(snackbars.last().contains("সরাসরি"))

        // 2. User already in another group -> Invitation request sent
        fakeRepo.nextEmailInviteResult = Result.success(
            EmailMemberInviteResult(EmailMemberInviteOutcome.INVITATION_SENT, "Nirob", "nirob@test.com")
        )
        viewModel.inviteOrAddMemberByEmail("nirob@test.com", "t1")
        assertTrue(snackbars.last().contains("অন্য গ্রুপে") && snackbars.last().contains("রিকোয়েস্ট"))

        // 3. User not found -> Helpful sign-up / code notice
        fakeRepo.nextEmailInviteResult = Result.success(
            EmailMemberInviteResult(EmailMemberInviteOutcome.USER_NOT_FOUND, "", "missing@test.com")
        )
        viewModel.inviteOrAddMemberByEmail("missing@test.com", "t1")
        assertTrue(snackbars.last().contains("পাওয়া যায়নি"))

        // 4. Invited user responds to incoming invitation (accept)
        fakeRepo.incomingInvitationsFlow.value = listOf(
            GroupInvitation("inv1", "g2", "Cohort 3", null, "u_mgr", "t@t.com", "Tariq", "u2", "Admin", "PENDING", true)
        )
        assertEquals(1, viewModel.uiState.value.incomingGroupInvitations.size)
        viewModel.respondToGroupInvitation("inv1", accept = true)
        assertEquals(1, fakeRepo.respondInvitationCalls)
        assertTrue(snackbars.last().contains("Cohort 3"))

        snackJob.cancel()
        collector.cancel()
    }

    @Test
    fun `addScopedGoal applies custom future startDateIso across all 4 scopes and aligns 6M schedule`() = runTest {
        val collector = backgroundScope.launch(testDispatcher) { viewModel.uiState.collect {} }
        val today = viewModel.uiState.value.todayDate
        val futureNextMonthStart = today.plusMonths(1).withDayOfMonth(1).toString()
        val futureNextWeekStart = today.plusDays(7).toString()
        val expectedNextMonthCalc = com.accountabilityos.domain.usecase.GoalTimelineCalculator()
            .computeCascadeDates(futureNextMonthStart)
        val expectedNextWeekCalc = com.accountabilityos.domain.usecase.GoalTimelineCalculator()
            .computeCascadeDates(futureNextWeekStart)

        // 1. FULL_CASCADE starting next month sets exact dates on all 4 horizons + aligns programStartDateIso
        viewModel.addScopedGoal(
            title = "Next Month Quran",
            unit = "পৃষ্ঠা",
            creationScope = GoalCreationScope.FULL_CASCADE,
            sixMonthTarget = 600.0,
            quarterTarget = 300.0,
            monthlyTarget = 100.0,
            weeklyTarget = 25.0,
            lifePriority = LifePriority.SPIRITUAL,
            priorityRank = GoalPriorityRank.PRIMARY_MUST_DO,
            startDateIso = futureNextMonthStart
        )
        val fullGoals = viewModel.uiState.value.goals.filter { it.title == "Next Month Quran" }.associateBy { it.horizon }
        assertEquals(4, fullGoals.size)
        assertEquals(futureNextMonthStart, fullGoals.getValue(GoalHorizon.SIX_MONTH).startDateIso)
        assertEquals(expectedNextMonthCalc.sixMonthDueDateIso, fullGoals.getValue(GoalHorizon.SIX_MONTH).dueDateIso)
        assertEquals(futureNextMonthStart, fullGoals.getValue(GoalHorizon.WEEKLY).startDateIso)
        assertEquals(expectedNextMonthCalc.weeklyDueDateIso, fullGoals.getValue(GoalHorizon.WEEKLY).dueDateIso)
        assertEquals(futureNextMonthStart, viewModel.uiState.value.user.programStartDateIso)

        // 2. QUARTERLY_ONLY starting next week
        viewModel.addScopedGoal(
            title = "Quarterly Coding",
            unit = "ঘণ্টা",
            creationScope = GoalCreationScope.QUARTERLY_ONLY,
            sixMonthTarget = null,
            quarterTarget = 120.0,
            monthlyTarget = 40.0,
            weeklyTarget = 10.0,
            lifePriority = LifePriority.CAREER_PROFESSIONAL,
            priorityRank = GoalPriorityRank.SECONDARY_IMPORTANT,
            startDateIso = futureNextWeekStart
        )
        val qGoals = viewModel.uiState.value.goals.filter { it.title == "Quarterly Coding" }.associateBy { it.horizon }
        assertEquals(3, qGoals.size)
        assertEquals(futureNextWeekStart, qGoals.getValue(GoalHorizon.QUARTERLY).startDateIso)
        assertEquals(expectedNextWeekCalc.quarterlyDueDateIso, qGoals.getValue(GoalHorizon.QUARTERLY).dueDateIso)
        assertEquals(futureNextWeekStart, qGoals.getValue(GoalHorizon.WEEKLY).startDateIso)

        // 3. WEEKLY_ONLY starting next week appears in upcomingWeeklyGoals (not prematurely active)
        viewModel.addScopedGoal(
            title = "Future Sprint",
            unit = "টি",
            creationScope = GoalCreationScope.WEEKLY_ONLY,
            sixMonthTarget = null,
            quarterTarget = null,
            monthlyTarget = null,
            weeklyTarget = 7.0,
            lifePriority = LifePriority.HEALTH,
            priorityRank = GoalPriorityRank.SECONDARY_IMPORTANT,
            startDateIso = futureNextWeekStart
        )
        val upcoming = viewModel.uiState.value.weeklyPlanResolution.upcomingWeeklyGoals
        assertTrue(upcoming.any { it.title == "Future Sprint" && it.startDateIso == futureNextWeekStart })
        assertFalse(viewModel.uiState.value.weeklyPlanResolution.activeWeeklyGoals.any { it.title == "Future Sprint" })

        // 4. Custom 15-day Trial ON & OFF preserves programStartDateIso
        val trialEnd = com.accountabilityos.domain.usecase.GoalTimelineCalculator()
            .computeTrialEndDateIso(today.toString(), 15)
        viewModel.updateProgramSchedule(today.toString(), trialEnd, viewModel.uiState.value.user.programStartDateIso)
        assertTrue(viewModel.uiState.value.user.isInTrialPeriod(today))
        assertEquals(futureNextMonthStart, viewModel.uiState.value.user.programStartDateIso)

        viewModel.updateProgramSchedule(null, null, viewModel.uiState.value.user.programStartDateIso)
        assertFalse(viewModel.uiState.value.user.isInTrialPeriod(today))
        assertEquals(futureNextMonthStart, viewModel.uiState.value.user.programStartDateIso)

        collector.cancel()
    }

    @Test
    fun `in-app update supports session-only later dismiss, mandatory enforcement, and silent offline check`() = runTest {
        val collector = backgroundScope.launch(testDispatcher) { viewModel.uiState.collect {} }
        val snackbars = mutableListOf<String>()
        val snackJob = backgroundScope.launch(testDispatcher) {
            viewModel.snackbarEvents.collect { snackbars += it }
        }

        // 1. Offline automatic check is completely silent (no popup, no snackbar)
        fakeRepo.nextAppReleaseResult = Result.failure(RuntimeException("offline"))
        viewModel.checkForAppUpdate(manualTrigger = false)
        assertFalse(viewModel.uiState.value.shouldShowUpdateDialog)
        assertTrue(snackbars.isEmpty())

        // 2. Manual check while offline informs user politely
        viewModel.checkForAppUpdate(manualTrigger = true)
        assertEquals(1, snackbars.size)

        // 3. Optional update appears, dismiss hides for current session, next app launch re-prompts!
        val baseCode = com.accountabilityos.app.BuildConfig.VERSION_CODE
        val optionalRelease = AppReleaseInfo(
            versionCode = baseCode + 1,
            versionName = "1.1.0",
            changelogBn = "বাগ ফিক্স",
            changelogEn = "Bug fixes",
            downloadUrl = "https://drive.google.com/file/d/1AbCdEfGhIjKlMnOpQrStUvWxYz123456/view?usp=sharing",
            isMandatory = false,
            minSupportedVersionCode = 1
        )
        fakeRepo.nextAppReleaseResult = Result.success(optionalRelease)
        viewModel.checkForAppUpdate(manualTrigger = false)
        assertTrue(viewModel.uiState.value.shouldShowUpdateDialog)
        viewModel.dismissUpdateForSession()
        assertFalse(viewModel.uiState.value.shouldShowUpdateDialog)

        // Re-check simulates reopening app / logging in again -> reminds user until updated!
        viewModel.checkForAppUpdate(manualTrigger = false)
        assertTrue(viewModel.uiState.value.shouldShowUpdateDialog)

        // 4. Mandatory update cannot be dismissed via Later button
        val mandatoryRelease = optionalRelease.copy(versionCode = baseCode + 2, isMandatory = true)
        fakeRepo.nextAppReleaseResult = Result.success(mandatoryRelease)
        viewModel.checkForAppUpdate(manualTrigger = false)
        assertTrue(viewModel.uiState.value.availableUpdate?.isMandatory == true)
        viewModel.dismissUpdateForSession()
        assertTrue(viewModel.uiState.value.shouldShowUpdateDialog)

        // 5. Super Admin publishAppRelease validates & saves
        viewModel.publishAppRelease(
            versionCode = baseCode + 3,
            versionName = "1.3.0",
            downloadUrl = "https://drive.google.com/file/d/1AbCdEfGhIjKlMnOpQrStUvWxYz123456/view",
            changelogBn = "নতুন ফিচার",
            changelogEn = "New feature",
            fileSizeMb = 3.2,
            sha256Checksum = null,
            isMandatory = false,
            minSupportedVersionCode = 1
        )
        assertEquals(baseCode + 3, fakeRepo.lastPublishedRelease?.versionCode)

        snackJob.cancel()
        collector.cancel()
    }

    @Test
    fun `member progress inspection loads snapshot clears loading flag dismisses cleanly and notifies when locked`() = runTest(testDispatcher) {
        val fakeRepo = FakeAccountabilityRepository()
        val viewModel = AccountabilityViewModel(
            repository = fakeRepo,
            evaluateScore = EvaluateCompletionScoreUseCase(),
            evaluateFeatureAccess = EvaluateFeatureAccessUseCase(),
            calculateFundSettlement = CalculateMonthlyFundSettlementUseCase(),
            computationDispatcher = testDispatcher
        )
        val collector = launch(UnconfinedTestDispatcher(testScheduler)) {
            viewModel.uiState.collect {}
        }
        val snackbars = mutableListOf<String>()
        val snackJob = launch(UnconfinedTestDispatcher(testScheduler)) {
            viewModel.snackbarEvents.collect { snackbars.add(it) }
        }
        advanceUntilIdle()

        val peer = GroupMember(
            id = "m_sadia",
            groupId = "g1",
            subTeamId = "t1",
            userId = "u_sadia",
            fullName = "Sadia",
            avatarInitials = "SK",
            role = MemberRole.MEMBER,
            weeklyCompletionPercent = 78,
            currentMonthCompletionPercent = 82,
            goalCompletionPercent = 75,
            habitCompletionPercent = 85
        )
        val expectedGoal = SmartGoal(
            id = "g_sadia_1",
            userId = "u_sadia",
            groupId = "g1",
            parentGoalId = null,
            horizon = GoalHorizon.WEEKLY,
            lifePriority = LifePriority.SPIRITUAL,
            priorityRank = GoalPriorityRank.PRIMARY_MUST_DO,
            periodLabel = "W1",
            title = "Daily Quran",
            measurableMetric = "14 পৃষ্ঠা",
            targetValue = 14.0,
            currentValue = 10.0,
            unit = "পৃষ্ঠা",
            startDateIso = "2026-12-20",
            dueDateIso = "2026-12-26"
        )
        fakeRepo.nextInspectionResult = Result.success(
            MemberInspectionSnapshot(
                member = peer,
                goals = listOf(expectedGoal),
                habits = emptyList(),
                isReadOnly = true
            )
        )

        viewModel.inspectMemberForManager(peer)
        advanceUntilIdle()

        val snap = viewModel.uiState.value.inspectedMemberSnapshot
        assertNotNull(snap)
        assertEquals("Sadia", snap?.member?.fullName)
        assertEquals(75, snap?.member?.goalCompletionPercent)
        assertEquals(85, snap?.member?.habitCompletionPercent)
        assertEquals(1, snap?.goals?.size)
        assertTrue(snap?.isReadOnly == true)
        assertFalse(viewModel.uiState.value.isInspectingMember)

        viewModel.dismissMemberInspection()
        advanceUntilIdle()
        assertNull(viewModel.uiState.value.inspectedMemberSnapshot)

        viewModel.notifyPeerProgressLocked()
        advanceUntilIdle()
        assertEquals(1, snackbars.size)
        assertTrue(snackbars.first().contains("বন্ধ (OFF)"))

        snackJob.cancel()
        collector.cancel()
    }

    @Test
    fun `goal restore request accept decline and cancel flows update UI state cleanly`() = runTest(testDispatcher) {
        val fakeRepo = FakeAccountabilityRepository()
        val viewModel = AccountabilityViewModel(
            repository = fakeRepo,
            evaluateScore = EvaluateCompletionScoreUseCase(),
            evaluateFeatureAccess = EvaluateFeatureAccessUseCase(),
            calculateFundSettlement = CalculateMonthlyFundSettlementUseCase(),
            computationDispatcher = testDispatcher
        )
        val collector = launch(UnconfinedTestDispatcher(testScheduler)) {
            viewModel.uiState.collect {}
        }
        val snackbars = mutableListOf<String>()
        val snackJob = launch(UnconfinedTestDispatcher(testScheduler)) {
            viewModel.snackbarEvents.collect { snackbars.add(it) }
        }
        advanceUntilIdle()

        val peer = GroupMember(
            id = "m_sadia",
            groupId = "g1",
            subTeamId = "t1",
            userId = "u_sadia",
            fullName = "Sadia",
            avatarInitials = "SK",
            role = MemberRole.MEMBER,
            visibleMonthlyIncomeBdt = 35_000L
        )
        val archived = SmartGoal(
            id = "g_old",
            userId = "u_sadia",
            groupId = "g1",
            parentGoalId = null,
            horizon = GoalHorizon.WEEKLY,
            lifePriority = LifePriority.SPIRITUAL,
            priorityRank = GoalPriorityRank.PRIMARY_MUST_DO,
            periodLabel = "W1",
            title = "Old Quran Goal",
            measurableMetric = "10 পৃষ্ঠা",
            targetValue = 10.0,
            currentValue = 4.0,
            unit = "পৃষ্ঠা",
            deletedAtIso = "2026-12-28T10:00:00Z"
        )
        fakeRepo.nextInspectionResult = Result.success(
            MemberInspectionSnapshot(
                member = peer,
                goals = emptyList(),
                habits = emptyList(),
                archivedGoals = listOf(archived),
                canViewHistory = true,
                canRequestUndo = true,
                visibleMonthlyIncomeBdt = 35_000L
            )
        )

        viewModel.inspectMemberForManager(peer)
        advanceUntilIdle()
        assertEquals(listOf(archived), viewModel.uiState.value.inspectedMemberSnapshot?.archivedGoals)
        assertEquals(35_000L, viewModel.uiState.value.inspectedMemberSnapshot?.visibleMonthlyIncomeBdt)

        viewModel.requestGoalRestore("g_old", "u_sadia", "Keep trying")
        advanceUntilIdle()
        assertTrue("g_old" in viewModel.uiState.value.inspectedMemberSnapshot?.pendingRestoreGoalIds.orEmpty())
        assertEquals(1, fakeRepo.restoreRequestCalls)

        viewModel.cancelGoalRestoreRequest("req_1", "g_old")
        advanceUntilIdle()
        assertFalse("g_old" in viewModel.uiState.value.inspectedMemberSnapshot?.pendingRestoreGoalIds.orEmpty())

        fakeRepo.incomingRestoreRequestsFlow.value = listOf(
            GoalRestoreRequest(
                id = "req_2",
                groupId = "g1",
                goalId = "g_old",
                goalTitle = "Old Quran Goal",
                goalHorizon = GoalHorizon.WEEKLY,
                targetUserId = "u_mgr",
                requestedByUserId = "u_other_mgr",
                requestedByName = "Co-Manager",
                reason = "Try again"
            )
        )
        advanceUntilIdle()
        assertEquals(1, viewModel.uiState.value.incomingGoalRestoreRequests.size)

        viewModel.respondToGoalRestoreRequest("req_2", accept = true)
        advanceUntilIdle()
        assertTrue(viewModel.uiState.value.incomingGoalRestoreRequests.isEmpty())
        assertTrue(snackbars.last().contains("পুনরায় যোগ"))

        snackJob.cancel()
        collector.cancel()
    }
}

private class FakeAccountabilityRepository : AccountabilityRepository {
    var liveSupabaseConfigured: Boolean = false
    var nextSyncResult: Result<Int> = Result.success(0)
    var nextLoginResult: Result<Unit> = Result.success(Unit)
    var nextEmailInviteResult: Result<EmailMemberInviteResult> = Result.success(
        EmailMemberInviteResult(EmailMemberInviteOutcome.ADDED_DIRECTLY, "Member", "m@test.com")
    )
    var clearOutboxOnSyncSuccess: Boolean = true
    var signOutCalls: Int = 0
    var fetchAllGroupsCalls: Int = 0
    var resendVerificationCalls: Int = 0
    var respondInvitationCalls: Int = 0
    var superAdminGroupsResult: List<AccountabilityGroup> = emptyList()
    var nextAppReleaseResult: Result<AppReleaseInfo?> = Result.success(null)
    var lastPublishedRelease: AppReleaseInfo? = null
    var nextInspectionResult: Result<MemberInspectionSnapshot>? = null
    val pendingOutboxFlow = MutableStateFlow(0)
    val incomingInvitationsFlow = MutableStateFlow<List<GroupInvitation>>(emptyList())
    val sentInvitationsFlow = MutableStateFlow<List<GroupInvitation>>(emptyList())
    val incomingRestoreRequestsFlow = MutableStateFlow<List<GoalRestoreRequest>>(emptyList())
    val sentRestoreRequestsFlow = MutableStateFlow<List<GoalRestoreRequest>>(emptyList())
    var restoreRequestCalls: Int = 0
    private val deepLinkErrorFlow = MutableStateFlow<AuthDeepLinkErrorEvent?>(null)

    override fun observeIncomingGoalRestoreRequests(): Flow<List<GoalRestoreRequest>> = incomingRestoreRequestsFlow
    override fun observeSentGoalRestoreRequests(): Flow<List<GoalRestoreRequest>> = sentRestoreRequestsFlow
    override suspend fun requestGoalRestore(goalId: String, targetUserId: String, reason: String): Result<Unit> {
        restoreRequestCalls++
        return Result.success(Unit)
    }
    override suspend fun respondToGoalRestoreRequest(requestId: String, accept: Boolean): Result<Unit> {
        incomingRestoreRequestsFlow.value = incomingRestoreRequestsFlow.value.filterNot { it.id == requestId }
        return Result.success(Unit)
    }
    override suspend fun cancelGoalRestoreRequest(requestId: String): Result<Unit> {
        sentRestoreRequestsFlow.value = sentRestoreRequestsFlow.value.filterNot { it.id == requestId }
        return Result.success(Unit)
    }

    override fun observeIncomingGroupInvitations(): Flow<List<GroupInvitation>> = incomingInvitationsFlow
    override fun observeSentGroupInvitations(): Flow<List<GroupInvitation>> = sentInvitationsFlow
    override suspend fun inviteOrAddMemberByEmail(
        email: String,
        subTeamId: String?
    ): Result<EmailMemberInviteResult> = nextEmailInviteResult
    override suspend fun respondToGroupInvitation(
        invitationId: String,
        accept: Boolean
    ): Result<String> {
        respondInvitationCalls++
        val name = incomingInvitationsFlow.value.firstOrNull { it.id == invitationId }?.groupName.orEmpty()
        incomingInvitationsFlow.value = incomingInvitationsFlow.value.filterNot { it.id == invitationId }
        return Result.success(name)
    }
    override suspend fun cancelGroupInvitation(invitationId: String): Result<Unit> {
        sentInvitationsFlow.value = sentInvitationsFlow.value.filterNot { it.id == invitationId }
        return Result.success(Unit)
    }

    override fun observeAuthDeepLinkError(): Flow<AuthDeepLinkErrorEvent?> = deepLinkErrorFlow
    override fun reportAuthDeepLinkError(
        errorCode: String,
        description: String,
        isExpiredOrInvalid: Boolean,
        isRecovery: Boolean
    ) {
        deepLinkErrorFlow.value = AuthDeepLinkErrorEvent(errorCode, description, isExpiredOrInvalid, isRecovery)
    }
    override fun clearAuthDeepLinkError() {
        deepLinkErrorFlow.value = null
    }
    override suspend fun resendSignUpVerificationEmail(email: String): Result<Unit> {
        resendVerificationCalls++
        return Result.success(Unit)
    }
    override suspend fun signInWithEmailPassword(
        email: String,
        password: String,
        groupInviteCode: String
    ): Result<Unit> = nextLoginResult

    fun setSuperAdmin(value: Boolean) {
        userFlow.value = userFlow.value.copy(isSuperAdmin = value)
    }

    override suspend fun fetchAllGroupsForSuperAdmin(): Result<List<AccountabilityGroup>> {
        fetchAllGroupsCalls++
        return Result.success(superAdminGroupsResult)
    }

    override fun isLiveSupabaseConfigured(): Boolean = liveSupabaseConfigured
    override fun observePendingOutboxCount(): Flow<Int> = pendingOutboxFlow
    override suspend fun syncWithCloud(): Result<Int> {
        if (nextSyncResult.isSuccess && clearOutboxOnSyncSuccess) {
            pendingOutboxFlow.value = 0
        }
        return nextSyncResult
    }
    override suspend fun signOutAccount(): Result<Unit> {
        signOutCalls++
        return Result.success(Unit)
    }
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
                lifePriority = LifePriority.CAREER_PROFESSIONAL,
                priorityRank = GoalPriorityRank.PRIMARY_MUST_DO,
                scheduledDateIso = java.time.LocalDate.now().toString(),
                title = "Task $idx",
                isCompleted = idx <= 3,
                isDefaultSeed = idx <= 4 // t1..t4 default, t5 user-created
            )
        }
    )

    private val validator = com.accountabilityos.domain.usecase.ValidateGoalAndHabitRulesUseCase()
    private val rollup = CalculateGoalHierarchyRollupUseCase()
    private val rawGoalsFlow = MutableStateFlow<List<SmartGoal>>(emptyList())
    private val scheduleSlotsFlow = MutableStateFlow<List<WeeklyScheduleSlot>>(emptyList())
    private val progressLogsFlow = MutableStateFlow<List<DailyProgressLog>>(emptyList())
    private val habitsFlow = MutableStateFlow<List<Habit>>(emptyList())
    private val submissionsFlow = MutableStateFlow<List<WeeklySubmission>>(emptyList())
    private val fundEntriesFlow = MutableStateFlow<List<MonthlyFundEntry>>(emptyList())
    private val sadaqahFlow = MutableStateFlow<List<SadaqahDisbursement>>(emptyList())
    private val timeLogsFlow = MutableStateFlow<List<DailyTimeLog>>(emptyList())
    private val deletionRequestsFlow = MutableStateFlow<List<DeletionRequest>>(emptyList())

    fun emitTasksForDates(tasks: List<DailyTask>) {
        tasksFlow.value = tasks
    }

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
    override fun observeTimeLogs(): Flow<List<DailyTimeLog>> = timeLogsFlow
    override fun observeDeletionRequests(): Flow<List<DeletionRequest>> = deletionRequestsFlow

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

    override suspend fun updateProgramSchedule(
        trialStartDateIso: String?,
        trialEndDateIso: String?,
        programStartDateIso: String?
    ): Result<Unit> {
        userFlow.value = userFlow.value.copy(
            trialStartDateIso = trialStartDateIso?.trim()?.takeIf { it.isNotBlank() },
            trialEndDateIso = trialEndDateIso?.trim()?.takeIf { it.isNotBlank() },
            programStartDateIso = programStartDateIso?.trim()?.takeIf { it.isNotBlank() }
        )
        return Result.success(Unit)
    }

    override suspend fun resetFundLedgerToFreshCycle(): Result<Unit> {
        fundEntriesFlow.value = emptyList()
        sadaqahFlow.value = emptyList()
        return Result.success(Unit)
    }

    override suspend fun createSmartGoal(goal: SmartGoal): Result<Unit> {
        rawGoalsFlow.value = rawGoalsFlow.value + goal.copy(currentValue = 0.0)
        return Result.success(Unit)
    }

    override suspend fun createGoalCascade(goals: List<SmartGoal>): Result<Unit> {
        val byHorizon = goals.associateBy { it.horizon }
        val g6m = byHorizon[GoalHorizon.SIX_MONTH]
        val gQ = byHorizon[GoalHorizon.QUARTERLY]
        val gM = byHorizon[GoalHorizon.MONTHLY]
        val gW = byHorizon[GoalHorizon.WEEKLY]
        val check = when {
            g6m != null && gQ != null && gM != null && gW != null ->
                validator.validateGoalCreationWithQuota(gW.title, GoalCreationScope.FULL_CASCADE, gW.priorityRank, rawGoalsFlow.value)
            goals.size == 1 && gW != null && gW.parentGoalId == null ->
                validator.validateGoalCreationWithQuota(gW.title, GoalCreationScope.WEEKLY_ONLY, gW.priorityRank, rawGoalsFlow.value)
            goals.size == 1 && gM != null && gM.parentGoalId == null ->
                validator.validateGoalCreationWithQuota(gM.title, GoalCreationScope.MONTHLY_ONLY, gM.priorityRank, rawGoalsFlow.value)
            else -> Result.success(Unit)
        }
        if (check.isFailure) return check
        rawGoalsFlow.value = rawGoalsFlow.value + goals.map { it.copy(currentValue = 0.0) }
        return Result.success(Unit)
    }

    override suspend fun createNextWeekGoal(goal: SmartGoal): Result<Unit> {
        if (goal.title.isBlank() || goal.targetValue <= 0.0 || goal.parentGoalId.isNullOrBlank()) {
            return Result.failure(IllegalArgumentException("Invalid next week goal"))
        }
        rawGoalsFlow.value = rawGoalsFlow.value + goal.copy(currentValue = 0.0, isDefaultSeed = false)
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

    override suspend fun updateWeeklyGoalDayProgress(
        weeklyGoalId: String,
        dateIso: String,
        newTotalUnitsForDay: Double,
        unitLabel: String,
        note: String,
        todayIso: String
    ): Result<Boolean> {
        val wg = rawGoalsFlow.value.firstOrNull { it.id == weeklyGoalId }
            ?: return Result.failure(IllegalArgumentException("Goal not found"))
        val otherLogs = progressLogsFlow.value.filter {
            it.weeklyGoalId == weeklyGoalId &&
                !(it.scheduleSlotId == null && (it.makeupForDateIso ?: it.logDateIso) == dateIso)
        }
        val check = rollup.validateWeeklyGoalDayAllocation(
            weeklyTarget = wg.targetValue,
            otherDaysTotalInWeek = otherLogs.sumOf { it.completedUnits },
            newDayUnits = newTotalUnitsForDay,
            unitLabel = unitLabel
        )
        if (check.isFailure) return check

        val remaining = progressLogsFlow.value.filterNot {
            it.weeklyGoalId == weeklyGoalId &&
                it.scheduleSlotId == null &&
                (it.makeupForDateIso ?: it.logDateIso) == dateIso
        }
        progressLogsFlow.value = if (com.accountabilityos.domain.usecase.DecimalInputHelper.toScaled100(newTotalUnitsForDay) > 0L) {
            remaining + DailyProgressLog(
                id = "log_${weeklyGoalId}_$dateIso",
                userId = "u_mgr",
                groupId = "g1",
                scheduleSlotId = null,
                scheduleSlotTitle = wg.periodLabel,
                weeklyGoalId = weeklyGoalId,
                logDateIso = dateIso,
                completedUnits = com.accountabilityos.domain.usecase.DecimalInputHelper.roundTo2(newTotalUnitsForDay),
                unitLabel = unitLabel,
                note = note
            )
        } else {
            remaining
        }
        return check
    }

    override suspend fun deleteDefaultProgressLog(logId: String): Result<Unit> {
        progressLogsFlow.value = progressLogsFlow.value.filterNot { it.id == logId && it.isDefaultSeed }
        return Result.success(Unit)
    }

    override suspend fun createDailyTask(task: DailyTask): Result<Unit> {
        val check = validator.validateUpdateDeadline(task.scheduledDateIso)
        if (check.isFailure) return check
        tasksFlow.value = tasksFlow.value + task
        return Result.success(Unit)
    }

    override suspend fun toggleDailyTask(taskId: String): Result<Unit> {
        val existing = tasksFlow.value.firstOrNull { it.id == taskId }
            ?: return Result.failure(IllegalArgumentException("Not found"))
        val check = validator.validateUpdateDeadline(existing.scheduledDateIso)
        if (check.isFailure) return check
        tasksFlow.value = tasksFlow.value.map {
            if (it.id == taskId) it.copy(isCompleted = !it.isCompleted) else it
        }
        return Result.success(Unit)
    }

    override suspend fun deleteDailyTask(taskId: String): Result<Unit> {
        val target = tasksFlow.value.firstOrNull { it.id == taskId }
            ?: return Result.failure(IllegalArgumentException("Not found"))
        if (!target.isDefaultSeed) {
            val check = validator.validateUpdateDeadline(target.scheduledDateIso)
            if (check.isFailure) return check
        }
        tasksFlow.value = tasksFlow.value.filterNot { it.id == taskId }
        return Result.success(Unit)
    }

    override suspend fun deleteDefaultDailyTask(taskId: String): Result<Unit> {
        val target = tasksFlow.value.firstOrNull { it.id == taskId }
            ?: return Result.failure(IllegalArgumentException("Not found"))
        if (!target.isDefaultSeed) return Result.failure(IllegalStateException("Not default"))
        tasksFlow.value = tasksFlow.value.filterNot { it.id == taskId }
        return Result.success(Unit)
    }

    override suspend fun upsertDailyTimeLog(log: DailyTimeLog): Result<Unit> {
        timeLogsFlow.value = timeLogsFlow.value.filterNot { it.dateIso == log.dateIso } + log
        return Result.success(Unit)
    }

    override suspend fun createHabit(habit: Habit): Result<Unit> {
        habitsFlow.value = habitsFlow.value + habit
        return Result.success(Unit)
    }

    override suspend fun toggleHabitDay(habitId: String, dayIndex: Int): Result<Unit> {
        val dateIso = validator.weekDateForHabitIndex(dayIndex, java.time.LocalDate.now()).toString()
        return toggleHabitDate(habitId, dateIso)
    }

    override suspend fun toggleHabitDate(habitId: String, targetDateIso: String): Result<Unit> {
        val existing = habitsFlow.value.firstOrNull { it.id == habitId }
            ?: return Result.failure(IllegalArgumentException("Not found"))
        val check = validator.validateUpdateDeadline(targetDateIso)
        if (check.isFailure) return check
        val updatedDates = existing.completedDates.toMutableSet().apply {
            if (!add(targetDateIso)) remove(targetDateIso)
        }
        val today = java.time.LocalDate.now()
        val daysSinceSat = (today.dayOfWeek.value + 1) % 7
        val weekSat = today.minusDays(daysSinceSat.toLong())
        val updatedFlags = (0..6).map { weekSat.plusDays(it.toLong()).toString() in updatedDates }
        habitsFlow.value = habitsFlow.value.map {
            if (it.id == habitId) it.copy(completedDates = updatedDates, completedDaysThisWeek = updatedFlags)
            else it
        }
        return Result.success(Unit)
    }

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
        fundEntriesFlow.value = fundEntriesFlow.value.filterNot { it.isDefaultSeed }
        sadaqahFlow.value = sadaqahFlow.value.filterNot { it.isDefaultSeed }
        return Result.success(Unit)
    }

    override suspend fun requestItemDeletion(
        targetType: DeletionTargetType,
        targetId: String,
        reason: String
    ): Result<Unit> {
        val resolvedId = if (targetType == DeletionTargetType.GOAL) {
            findGoalRoot(targetId)
        } else {
            targetId
        }
        val title = if (targetType == DeletionTargetType.GOAL) {
            rawGoalsFlow.value.firstOrNull { it.id == targetId }?.title ?: "Goal"
        } else {
            habitsFlow.value.firstOrNull { it.id == targetId }?.title ?: "Habit"
        }
        val req = DeletionRequest(
            id = "req_${deletionRequestsFlow.value.size + 1}",
            groupId = groupFlow.value.id,
            requesterUserId = userFlow.value.id,
            requesterName = userFlow.value.fullName,
            targetType = targetType,
            targetId = resolvedId,
            targetTitle = title,
            reason = reason,
            status = DeletionRequestStatus.PENDING,
            createdDateIso = java.time.LocalDate.now().toString()
        )
        deletionRequestsFlow.value = deletionRequestsFlow.value + req
        return Result.success(Unit)
    }

    override suspend fun approveDeletionRequest(requestId: String): Result<Unit> {
        val req = deletionRequestsFlow.value.firstOrNull { it.id == requestId }
            ?: return Result.failure(IllegalArgumentException("Not found"))
        val actorId = userFlow.value.id
        val isMgr = groupFlow.value.isUserManager(actorId, userFlow.value.isSuperAdmin)
        val check = validator.validatePeerManagerDeletionApproval(
            request = req,
            approverUserId = actorId,
            isApproverGroupManager = isMgr,
            isApproverSuperAdmin = userFlow.value.isSuperAdmin
        )
        if (check.isFailure) return check
        when (req.targetType) {
            DeletionTargetType.GOAL -> removeGoalTree(req.targetId)
            DeletionTargetType.HABIT -> habitsFlow.value = habitsFlow.value.filterNot { it.id == req.targetId }
        }
        deletionRequestsFlow.value = deletionRequestsFlow.value.map {
            if (it.id == requestId) it.copy(status = DeletionRequestStatus.APPROVED) else it
        }
        return Result.success(Unit)
    }

    override suspend fun setMemberManagerRole(memberId: String, makeManager: Boolean): Result<Unit> {
        groupFlow.value = groupFlow.value.copy(
            members = groupFlow.value.members.map { m ->
                if (m.id == memberId) m.copy(role = if (makeManager) MemberRole.MANAGER else MemberRole.MEMBER)
                else m
            }
        )
        return Result.success(Unit)
    }

    override suspend fun rejectDeletionRequest(requestId: String): Result<Unit> {
        deletionRequestsFlow.value = deletionRequestsFlow.value.map {
            if (it.id == requestId) it.copy(status = DeletionRequestStatus.REJECTED) else it
        }
        return Result.success(Unit)
    }

    override suspend fun managerDirectDeleteGoal(goalId: String): Result<Unit> {
        removeGoalTree(findGoalRoot(goalId))
        return Result.success(Unit)
    }

    override suspend fun managerDirectDeleteHabit(habitId: String): Result<Unit> {
        habitsFlow.value = habitsFlow.value.filterNot { it.id == habitId }
        return Result.success(Unit)
    }

    private fun findGoalRoot(goalId: String): String {
        var cur = goalId
        val byId = rawGoalsFlow.value.associateBy { it.id }
        val seen = HashSet<String>()
        while (seen.add(cur)) {
            val p = byId[cur]?.parentGoalId
            if (p.isNullOrBlank() || p !in byId) break
            cur = p
        }
        return cur
    }

    private fun removeGoalTree(rootId: String) {
        val toRemove = HashSet<String>()
        fun collect(id: String) {
            if (!toRemove.add(id)) return
            rawGoalsFlow.value.filter { it.parentGoalId == id }.forEach { collect(it.id) }
        }
        collect(rootId)
        rawGoalsFlow.value = rawGoalsFlow.value.filterNot { it.id in toRemove }
        progressLogsFlow.value = progressLogsFlow.value.filterNot { it.weeklyGoalId in toRemove }
    }

    override suspend fun shareTodayUpdateWithTeam(note: String): Result<Unit> = Result.success(Unit)
    override suspend fun submitWeeklyReview(submission: WeeklySubmission): Result<Unit> {
        submissionsFlow.value = listOf(submission) + submissionsFlow.value
        return Result.success(Unit)
    }
    override suspend fun encourageSubmission(submissionId: String): Result<Unit> {
        submissionsFlow.value = submissionsFlow.value.map { sub ->
            if (sub.id == submissionId) sub.copy(encouragementsCount = sub.encouragementsCount + 1)
            else sub
        }
        return Result.success(Unit)
    }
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

    override suspend fun fetchLatestAppRelease(): Result<AppReleaseInfo?> = nextAppReleaseResult

    override suspend fun publishAppRelease(release: AppReleaseInfo): Result<Unit> {
        lastPublishedRelease = release
        return Result.success(Unit)
    }

    override suspend fun fetchMemberGoalsAndHabitsForManager(
        member: GroupMember
    ): Result<MemberInspectionSnapshot> = nextInspectionResult ?: Result.success(MemberInspectionSnapshot(member))
}
