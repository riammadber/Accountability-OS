package com.accountabilityos.domain.usecase

import com.accountabilityos.domain.model.*
import org.junit.Assert.*
import org.junit.Test

class AccountabilityDomainUseCasesTest {

    private val fundUseCase = CalculateMonthlyFundSettlementUseCase()
    private val scoreUseCase = EvaluateCompletionScoreUseCase()
    private val featureUseCase = EvaluateFeatureAccessUseCase()
    private val validationUseCase = ValidateGoalAndHabitRulesUseCase()
    private val rotateCaptainUseCase = RotateMonthlyCaptainUseCase()
    private val rollupUseCase = CalculateGoalHierarchyRollupUseCase()

    // ========================================================================
    // 1. Financial Pledge & Sadaqah Rules (PDF 1 & PDF 2)
    // ========================================================================

    @Test
    fun `month 1 opening deposit always pledges 10 percent to PERSONAL_FUND`() {
        val entry = fundUseCase.calculateMonthlyEntry(
            groupId = "g1",
            memberId = "m1",
            monthKey = "2026-01",
            monthDisplayLabel = "জানুয়ারি",
            monthNumberInCycle = 1,
            monthlyIncomeBdt = 50_000L,
            completionPercentage = 100
        )

        assertTrue(entry.isOpeningDeposit)
        assertEquals(10, entry.pledgeRatePercent)
        assertEquals(5_000L, entry.amountBdt)
        assertEquals(FundDestination.PERSONAL_FUND, entry.destination)
    }

    @Test
    fun `subsequent month with 80 percent or higher pledges 5 percent to PERSONAL_FUND`() {
        val entry = fundUseCase.calculateMonthlyEntry(
            groupId = "g1",
            memberId = "m1",
            monthKey = "2026-02",
            monthDisplayLabel = "ফেব্রুয়ারি",
            monthNumberInCycle = 2,
            monthlyIncomeBdt = 40_000L,
            completionPercentage = 80
        )

        assertFalse(entry.isOpeningDeposit)
        assertEquals(5, entry.pledgeRatePercent)
        assertEquals(2_000L, entry.amountBdt)
        assertEquals(FundDestination.PERSONAL_FUND, entry.destination)
    }

    @Test
    fun `subsequent month below 80 percent pledges 10 percent to SADAQAH_FUND`() {
        val entry = fundUseCase.calculateMonthlyEntry(
            groupId = "g1",
            memberId = "m1",
            monthKey = "2026-05",
            monthDisplayLabel = "মে",
            monthNumberInCycle = 5,
            monthlyIncomeBdt = 40_000L,
            completionPercentage = 79
        )

        assertEquals(10, entry.pledgeRatePercent)
        assertEquals(4_000L, entry.amountBdt)
        assertEquals(FundDestination.SADAQAH_FUND, entry.destination)
    }

    @Test
    fun `failing one month only sends that month to Sadaqah while keeping previous Personal Fund intact`() {
        val income = 30_000L
        val entries = listOf(
            fundUseCase.calculateMonthlyEntry("g1", "m1", "2026-01", "Jan", 1, income, 90), // 3000 Personal
            fundUseCase.calculateMonthlyEntry("g1", "m1", "2026-02", "Feb", 2, income, 85), // 1500 Personal
            fundUseCase.calculateMonthlyEntry("g1", "m1", "2026-03", "Mar", 3, income, 92), // 1500 Personal
            fundUseCase.calculateMonthlyEntry("g1", "m1", "2026-04", "Apr", 4, income, 81), // 1500 Personal
            fundUseCase.calculateMonthlyEntry("g1", "m1", "2026-05", "May", 5, income, 74), // 3000 Sadaqah
            fundUseCase.calculateMonthlyEntry("g1", "m1", "2026-06", "Jun", 6, income, 88)  // 1500 Personal
        )

        val summary = fundUseCase.summarizeSixMonthCycle(entries, MemberStatus.ACTIVE)

        assertEquals(9_000L, summary.personalVaultBalanceBdt)
        assertEquals(3_000L, summary.forfeitedToSadaqahBdt)
        assertEquals(9_000L, summary.refundableSelfRewardBdt)
        assertTrue(summary.isEligibleForFullRefund)
    }

    @Test
    fun `dropping out mid-cycle without valid reason forfeits entire Personal Fund to Sadaqah`() {
        val income = 30_000L
        val entries = listOf(
            fundUseCase.calculateMonthlyEntry("g1", "m1", "2026-01", "Jan", 1, income, 90), // 3000 Personal
            fundUseCase.calculateMonthlyEntry("g1", "m1", "2026-02", "Feb", 2, income, 85)  // 1500 Personal
        )

        val summary = fundUseCase.summarizeSixMonthCycle(entries, MemberStatus.DROPPED_OUT_FORFEITED)

        assertEquals(0L, summary.personalVaultBalanceBdt)
        assertEquals(4_500L, summary.forfeitedToSadaqahBdt)
        assertEquals(0L, summary.refundableSelfRewardBdt)
        assertFalse(summary.isEligibleForFullRefund)
    }

    @Test
    fun `sadaqah reward attribution includes only active members with 80 percent or higher`() {
        val members = listOf(
            GroupMember("m1", "g1", "t1", "u1", "Rafi", "RA", MemberRole.CAPTAIN, MemberStatus.ACTIVE, 91),
            GroupMember("m2", "g1", "t1", "u2", "Tariq", "TI", MemberRole.MEMBER, MemberStatus.ACTIVE, 80),
            GroupMember("m3", "g1", "t1", "u3", "Sadia", "SK", MemberRole.MEMBER, MemberStatus.ACTIVE, 79),
            GroupMember("m4", "g1", "t1", "u4", "Dropped", "DR", MemberRole.MEMBER, MemberStatus.DROPPED_OUT_FORFEITED, 95)
        )

        val achievers = fundUseCase.selectSadaqahCreditedAchievers(members)

        assertEquals(listOf("m1", "m2"), achievers.map { it.id })
    }

    // ========================================================================
    // 2. Completion Scoring & 80% Threshold Math
    // ========================================================================

    @Test
    fun `completion score computes exact percentage and remaining tasks for 80 percent safety`() {
        val tasks = (1..10).map { idx ->
            DailyTask(
                id = "t$idx",
                userId = "u1",
                groupId = "g1",
                weeklyGoalId = "wg1",
                weeklyGoalTitle = "Week 1",
                lifePriority = LifePriority.ACADEMIC_JOB,
                priorityRank = GoalPriorityRank.PRIMARY_MUST_DO,
                scheduledDateIso = "2026-11-24",
                title = "Task $idx",
                isCompleted = idx <= 6 // 6 of 10 = 60%, needs 2 more to hit 8/10 = 80%
            )
        }

        val summary = scoreUseCase(tasks)

        assertEquals(6, summary.completedTasks)
        assertEquals(10, summary.totalTasks)
        assertEquals(60, summary.completionPercentage)
        assertFalse(summary.isPersonalFundSafe)
        assertEquals(2, summary.tasksNeededFor80Percent)
    }

    @Test
    fun `completion score at 84 percent marks Personal Fund safe with 0 tasks needed`() {
        val tasks = (1..50).map { idx ->
            DailyTask(
                id = "t$idx",
                userId = "u1",
                groupId = "g1",
                weeklyGoalId = "wg1",
                weeklyGoalTitle = "Week 3",
                lifePriority = LifePriority.ACADEMIC_JOB,
                priorityRank = GoalPriorityRank.PRIMARY_MUST_DO,
                scheduledDateIso = "2026-11-24",
                title = "Task $idx",
                isCompleted = idx <= 42
            )
        }

        val summary = scoreUseCase(tasks)

        assertEquals(84, summary.completionPercentage)
        assertTrue(summary.isPersonalFundSafe)
        assertEquals(0, summary.tasksNeededFor80Percent)
    }

    // ========================================================================
    // 3. Manager Feature Unlock Engine (Group Default + Per-Member Override)
    // ========================================================================

    @Test
    fun `manager always has access to all features regardless of toggles`() {
        val group = AccountabilityGroup(
            id = "g1",
            name = "Test Group",
            description = "",
            inviteCode = "ABC123",
            managerUserId = "u_mgr",
            enabledFeatures = emptySet()
        )
        val managerMember = GroupMember(
            id = "m_mgr",
            groupId = "g1",
            subTeamId = null,
            userId = "u_mgr",
            fullName = "Admin",
            avatarInitials = "AD",
            role = MemberRole.MANAGER
        )

        assertEquals(
            UnlockableFeature.entries.filterNot { it == UnlockableFeature.SELF_EDIT_DELETE_GOALS_HABITS }.toSet(),
            featureUseCase.unlockedFeaturesFor(group, managerMember)
        )
        // SELF_EDIT_DELETE_GOALS_HABITS respects the group lock even for Managers so locked mode enforces peer approval
        assertFalse(
            featureUseCase.isFeatureUnlocked(UnlockableFeature.SELF_EDIT_DELETE_GOALS_HABITS, group, managerMember)
        )
        val unlockedGroup = group.copy(enabledFeatures = setOf(UnlockableFeature.SELF_EDIT_DELETE_GOALS_HABITS))
        assertTrue(
            featureUseCase.isFeatureUnlocked(UnlockableFeature.SELF_EDIT_DELETE_GOALS_HABITS, unlockedGroup, managerMember)
        )
    }

    @Test
    fun `member inherits group features and respects per-member manager overrides`() {
        val group = AccountabilityGroup(
            id = "g1",
            name = "Test Group",
            description = "",
            inviteCode = "ABC123",
            managerUserId = "u_mgr",
            enabledFeatures = setOf(
                UnlockableFeature.ADVANCED_6M_HIERARCHY,
                UnlockableFeature.FINANCIAL_VAULT_SADAQAH
            )
        )
        val member = GroupMember(
            id = "m1",
            groupId = "g1",
            subTeamId = "t1",
            userId = "u1",
            fullName = "Tariq",
            avatarInitials = "TI",
            role = MemberRole.MEMBER,
            featureOverrides = mapOf(
                UnlockableFeature.PEER_EVIDENCE_UPLOAD to true,      // Unlocked specifically for Tariq
                UnlockableFeature.FINANCIAL_VAULT_SADAQAH to false   // Locked specifically for Tariq
            )
        )

        assertTrue(featureUseCase.isFeatureUnlocked(UnlockableFeature.ADVANCED_6M_HIERARCHY, group, member))
        assertTrue(featureUseCase.isFeatureUnlocked(UnlockableFeature.PEER_EVIDENCE_UPLOAD, group, member))
        assertFalse(featureUseCase.isFeatureUnlocked(UnlockableFeature.FINANCIAL_VAULT_SADAQAH, group, member))
    }

    // ========================================================================
    // 4. Goal Hierarchy, Linked Daily Tasks, Habit Tiers & Captain Rotation
    // ========================================================================

    @Test
    fun `monthly goals allow up to 3 Primary Must Do and 3 Secondary Important`() {
        val existingThreePrimary = (1..3).map { idx ->
            SmartGoal(
                id = "goal_$idx",
                userId = "u1",
                groupId = "g1",
                parentGoalId = "q1",
                horizon = GoalHorizon.MONTHLY,
                lifePriority = LifePriority.ACADEMIC_JOB,
                priorityRank = GoalPriorityRank.PRIMARY_MUST_DO,
                periodLabel = "Month 3",
                title = "Core Module $idx",
                measurableMetric = "4 chapters",
                targetValue = 4.0,
                currentValue = 1.0
            )
        }

        val fourthPrimary = validationUseCase.validateNewGoal(
            title = "Fourth Primary",
            measurableMetric = "2 tests",
            targetValue = 2.0,
            horizon = GoalHorizon.MONTHLY,
            priorityRank = GoalPriorityRank.PRIMARY_MUST_DO,
            existingMonthlyGoalsForPeriod = existingThreePrimary
        )
        assertTrue(fourthPrimary.isFailure)

        val validSecondary = validationUseCase.validateNewGoal(
            title = "Secondary Goal",
            measurableMetric = "2 tests",
            targetValue = 2.0,
            horizon = GoalHorizon.MONTHLY,
            priorityRank = GoalPriorityRank.SECONDARY_IMPORTANT,
            existingMonthlyGoalsForPeriod = existingThreePrimary
        )
        assertTrue(validSecondary.isSuccess)
    }

    @Test
    fun `daily task rejects missing weekly goal link to prevent random task lists`() {
        val invalid = validationUseCase.validateNewDailyTask(
            title = "Random unlinked chore",
            weeklyGoalId = "   "
        )
        assertTrue(invalid.isFailure)

        val valid = validationUseCase.validateNewDailyTask(
            title = "Solve 10 Calculus Problems",
            weeklyGoalId = "week_goal_3"
        )
        assertTrue(valid.isSuccess)
    }

    @Test
    fun `all three habit priorities enforce max 3 habits cap`() {
        val existingThree = (1..3).map { idx ->
            Habit(
                id = "h$idx",
                userId = "u1",
                groupId = "g1",
                lifePriority = LifePriority.SPIRITUAL,
                tier = HabitTier.FIRST_MUST_DO,
                title = "Habit $idx",
                targetDaysPerWeek = 7,
                completedDaysThisWeek = List(7) { false }
            )
        }

        val emptyDays = validationUseCase.validateNewHabit(
            title = "Empty Days Habit",
            tier = HabitTier.FIRST_MUST_DO,
            scheduledDays = emptySet(),
            existingHabitsInTier = emptyList()
        )
        assertTrue(emptyDays.isFailure)

        val fourthMustDo = validationUseCase.validateNewHabit(
            title = "4th Must Do",
            tier = HabitTier.FIRST_MUST_DO,
            scheduledDays = setOf(
                RoutineDay.SATURDAY,
                RoutineDay.SUNDAY,
                RoutineDay.MONDAY,
                RoutineDay.WEDNESDAY,
                RoutineDay.FRIDAY
            ),
            existingHabitsInTier = existingThree
        )
        assertTrue(fourthMustDo.isFailure)

        val existingThreeThird = existingThree.map { it.copy(tier = HabitTier.THIRD_GOOD_TO_DO) }
        val fourthGoodToDo = validationUseCase.validateNewHabit(
            title = "4th Good To Do",
            tier = HabitTier.THIRD_GOOD_TO_DO,
            scheduledDays = setOf(RoutineDay.SATURDAY, RoutineDay.MONDAY, RoutineDay.WEDNESDAY),
            existingHabitsInTier = existingThreeThird
        )
        assertTrue(fourthGoodToDo.isFailure)

        val secondImportant = validationUseCase.validateNewHabit(
            title = "2nd Important",
            tier = HabitTier.SECOND_IMPORTANT,
            scheduledDays = setOf(
                RoutineDay.SATURDAY,
                RoutineDay.MONDAY,
                RoutineDay.WEDNESDAY,
                RoutineDay.FRIDAY
            ),
            existingHabitsInTier = listOf(existingThree.first().copy(tier = HabitTier.SECOND_IMPORTANT))
        )
        assertTrue(secondImportant.isSuccess)
    }

    @Test
    fun `captain rotation advances circularly to next active squad member`() {
        val subTeam = SubTeam(
            id = "team_fajr",
            groupId = "g1",
            name = "Al-Fajr Squad",
            maxMembers = 5,
            currentCaptainMemberId = "m1",
            captainMonthKey = "2026-11"
        )
        val members = listOf(
            GroupMember("m1", "g1", "team_fajr", "u1", "Rafi", "RA", MemberRole.CAPTAIN),
            GroupMember("m2", "g1", "team_fajr", "u2", "Tariq", "TI", MemberRole.MEMBER),
            GroupMember("m3", "g1", "team_fajr", "u3", "Nabil", "NH", MemberRole.MEMBER)
        )

        val rotated = rotateCaptainUseCase(subTeam, members, "2026-12").getOrThrow()

        assertEquals("m2", rotated.currentCaptainMemberId)
        assertEquals("2026-12", rotated.captainMonthKey)
    }

    @Test
    fun `default seeded items allow deletion whereas user-created items reject deletion`() {
        val allowDefault = validationUseCase.validateDefaultItemDeletion(isDefaultSeed = true)
        assertTrue(allowDefault.isSuccess)

        val blockUserCreated = validationUseCase.validateDefaultItemDeletion(isDefaultSeed = false)
        assertTrue(blockUserCreated.isFailure)
    }

    @Test
    fun `rebinding fund entries to 10000 BDT income updates active or default entries while preserving settled history`() {
        val seededWith30k = listOf(
            fundUseCase.calculateMonthlyEntry("g1", "m1", "2026-01", "Jan", 1, 30_000L, 90).copy(isDefaultSeed = true),
            fundUseCase.calculateMonthlyEntry("g1", "m1", "2026-02", "Feb", 2, 30_000L, 86).copy(isCurrentActiveMonth = true),
            fundUseCase.calculateMonthlyEntry("g1", "m1", "2026-05", "May", 5, 30_000L, 74).copy(isDefaultSeed = false, isCurrentActiveMonth = false)
        )

        val reboundTo10k = fundUseCase.rebindEntriesToIncome(seededWith30k, 10_000L)
        val summary = fundUseCase.summarizeSixMonthCycle(reboundTo10k, MemberStatus.ACTIVE)

        // Default Jan & Active Feb rebind to 10k income (1000 & 500); settled non-default May stays 3000!
        assertEquals(listOf(1_000L, 500L, 3_000L), reboundTo10k.map { it.amountBdt })
        assertEquals(1_500L, summary.personalVaultBalanceBdt)
        assertEquals(3_000L, summary.forfeitedToSadaqahBdt)
    }

    // ========================================================================
    // 5. Weekly Schedule Daily Logs -> Locked Bottom-Up Goal Rollup
    // ========================================================================

    @Test
    fun `daily coaching chapter logs automatically roll up to Weekly Monthly Quarterly and 6M goals`() {
        // Hierarchy: 6M (24 chapters) -> Q1 (12 chapters) -> Month 1 (6 chapters) -> Week 1 (3 chapters) & Week 2 (3 chapters)
        val goals = listOf(
            SmartGoal("g_6m", "u1", "grp", null, null, GoalHorizon.SIX_MONTH, LifePriority.ACADEMIC_JOB, GoalPriorityRank.PRIMARY_MUST_DO, "6M", "24 Chapters", "24 ch", 24.0, 99.0, "চ্যাপ্টার"),
            SmartGoal("g_q1", "u1", "grp", "g_6m", null, GoalHorizon.QUARTERLY, LifePriority.ACADEMIC_JOB, GoalPriorityRank.PRIMARY_MUST_DO, "Q1", "12 Chapters", "12 ch", 12.0, 99.0, "চ্যাপ্টার"),
            SmartGoal("g_m1", "u1", "grp", "g_q1", null, GoalHorizon.MONTHLY, LifePriority.ACADEMIC_JOB, GoalPriorityRank.PRIMARY_MUST_DO, "Month 1", "6 Chapters", "6 ch", 6.0, 99.0, "চ্যাপ্টার"),
            SmartGoal("g_w1", "u1", "grp", "g_m1", null, GoalHorizon.WEEKLY, LifePriority.ACADEMIC_JOB, GoalPriorityRank.PRIMARY_MUST_DO, "Week 1", "Coaching 3 Chapters", "3 ch", 3.0, 99.0, "চ্যাপ্টার"),
            SmartGoal("g_w2", "u1", "grp", "g_m1", null, GoalHorizon.WEEKLY, LifePriority.ACADEMIC_JOB, GoalPriorityRank.PRIMARY_MUST_DO, "Week 2", "Coaching Next 3 Chapters", "3 ch", 3.0, 99.0, "চ্যাপ্টার")
        )

        // Sat (+1), Mon (+1), Thu Gap-Makeup for Wed (+1) -> Week 1 = 3/3 (100%), Week 2 = 0/3 (0%)
        val dailyLogs = listOf(
            DailyProgressLog("l1", "u1", "grp", "s1", "Coaching", "g_w1", "2026-11-21", null, 1.0, "চ্যাপ্টার", "Ch 1 complete"),
            DailyProgressLog("l2", "u1", "grp", "s1", "Coaching", "g_w1", "2026-11-23", null, 1.0, "চ্যাপ্টার", "Ch 2 complete"),
            DailyProgressLog("l3", "u1", "grp", "s1", "Coaching", "g_w1", "2026-11-26", "2026-11-25", 1.0, "চ্যাপ্টার", "Ch 3 makeup complete")
        )

        val rolledUp = rollupUseCase.computeRolledUpGoals(goals, dailyLogs).associateBy { it.id }

        // Notice fake initial currentValue=99 is completely ignored and overwritten from dailyLogs!
        assertEquals(100, rolledUp.getValue("g_w1").progressPercent)
        assertEquals(3.0, rolledUp.getValue("g_w1").currentValue, 0.001)
        assertEquals(0, rolledUp.getValue("g_w2").progressPercent)
        assertEquals(50, rolledUp.getValue("g_m1").progressPercent) // 3 of 6 chapters = 50%
        assertEquals(25, rolledUp.getValue("g_q1").progressPercent) // 3 of 12 chapters = 25%
        assertEquals(12, rolledUp.getValue("g_6m").progressPercent) // 3 of 24 chapters = 12%
    }

    @Test
    fun `daily progress log allows today and 48h gap makeup but blocks backdating older than 2 days or future dates`() {
        val today = "2026-11-25"

        assertTrue(rollupUseCase.validateDailyProgressLog(1.5, "2026-11-25", today).isSuccess)
        assertTrue(rollupUseCase.validateDailyProgressLog(1.0, "2026-11-23", today).isSuccess) // 48h makeup OK
        assertTrue(rollupUseCase.validateDailyProgressLog(1.0, "2026-11-22", today).isFailure) // 3 days old -> locked!
        assertTrue(rollupUseCase.validateDailyProgressLog(1.0, "2026-11-26", today).isFailure) // future -> blocked!
        assertTrue(rollupUseCase.validateDailyProgressLog(0.0, "2026-11-25", today).isFailure) // 0 units -> blocked!
    }

    @Test
    fun `non-uniform numeric targets like 10000 6M to 1000 Q1 to 300 M1 to 100 W1 sum actual units bottom-up`() {
        val goals = listOf(
            SmartGoal("g_6m", "u1", "grp", null, null, GoalHorizon.SIX_MONTH, LifePriority.ACADEMIC_JOB, GoalPriorityRank.PRIMARY_MUST_DO, "6M", "YouTube Subscribers", "10000 টি", 10_000.0, 0.0, "টি"),
            SmartGoal("g_q1", "u1", "grp", "g_6m", null, GoalHorizon.QUARTERLY, LifePriority.ACADEMIC_JOB, GoalPriorityRank.PRIMARY_MUST_DO, "Quarter 1", "YouTube Subscribers Q1", "1000 টি", 1_000.0, 0.0, "টি"),
            SmartGoal("g_m1", "u1", "grp", "g_q1", null, GoalHorizon.MONTHLY, LifePriority.ACADEMIC_JOB, GoalPriorityRank.PRIMARY_MUST_DO, "Month 1", "YouTube Subscribers M1", "300 টি", 300.0, 0.0, "টি"),
            SmartGoal("g_w1", "u1", "grp", "g_m1", null, GoalHorizon.WEEKLY, LifePriority.ACADEMIC_JOB, GoalPriorityRank.PRIMARY_MUST_DO, "Week 1", "YouTube Subscribers W1", "100 টি", 100.0, 0.0, "টি")
        )

        val logs = listOf(
            DailyProgressLog("l1", "u1", "grp", null, "Weekly Update", "g_w1", "2026-11-25", null, 50.0, "টি", "Gained 50 subscribers")
        )

        val rolled = rollupUseCase.computeRolledUpGoals(goals, logs).associateBy { it.id }

        assertEquals(50.0, rolled.getValue("g_w1").currentValue, 0.001)
        assertEquals(50, rolled.getValue("g_w1").progressPercent)

        assertEquals(50.0, rolled.getValue("g_m1").currentValue, 0.001)
        assertEquals(16, rolled.getValue("g_m1").progressPercent) // 50 / 300 = 16%

        assertEquals(50.0, rolled.getValue("g_q1").currentValue, 0.001)
        assertEquals(5, rolled.getValue("g_q1").progressPercent) // 50 / 1000 = 5%

        assertEquals(50.0, rolled.getValue("g_6m").currentValue, 0.001)
        assertEquals(0, rolled.getValue("g_6m").progressPercent) // 50 / 10000 = 0.5% -> 0% integer
        assertEquals("0.5%", rolled.getValue("g_6m").formattedProgressPercent)
    }

    @Test
    fun `goal cascade validation requires non-blank title and positive targets across all 4 horizons`() {
        assertTrue(validationUseCase.validateGoalCascade("LinkedIn Followers", 10_000.0, 2_500.0, 800.0, 200.0).isSuccess)
        assertTrue(validationUseCase.validateGoalCascade("", 10_000.0, 2_500.0, 800.0, 200.0).isFailure)
        assertTrue(validationUseCase.validateGoalCascade("LinkedIn Followers", 10_000.0, 0.0, 800.0, 200.0).isFailure)
    }

    @Test
    fun `goal timeline calculator aligns calendar month weeks 1-7, 8-14, 15-21, 22-28 and buffer 29-31`() {
        val calc = GoalTimelineCalculator()
        val dates = calc.computeCascadeDates(startDateIso = "2026-12-01")

        assertEquals("2026-12-01", dates.startDateIso)
        assertEquals("2026-12-01", dates.weeklyStartDateIso)
        assertEquals("2026-12-07", dates.weeklyDueDateIso)
        assertEquals("2026-12-31", dates.monthlyDueDateIso)
        assertEquals("2027-02-28", dates.quarterlyDueDateIso)
        assertEquals("2027-05-31", dates.sixMonthDueDateIso)

        val week1 = calc.computeActiveWeekTimeline(startDateIso = "2026-12-01", todayIso = "2026-12-01")
        assertFalse(week1.isBufferPeriod)
        assertEquals(1, week1.overallWeekNumber)
        assertEquals(1, week1.monthCycleNumber)
        assertEquals(1, week1.weekInMonth)
        assertEquals(1, week1.dayInWeek)
        assertEquals(7, week1.daysRemainingInclusive)
        assertEquals("১ম সপ্তাহ", week1.weekTitleBn)
        assertEquals("2026-12-01", week1.weekStartIso)
        assertEquals("2026-12-07", week1.weekEndIso)

        val week2 = calc.computeActiveWeekTimeline(startDateIso = "2026-12-01", todayIso = "2026-12-08")
        assertFalse(week2.isBufferPeriod)
        assertEquals(2, week2.overallWeekNumber)
        assertEquals(1, week2.monthCycleNumber)
        assertEquals(2, week2.weekInMonth)
        assertEquals(1, week2.dayInWeek)
        assertEquals("২য় সপ্তাহ", week2.weekTitleBn)
        assertEquals("2026-12-08", week2.weekStartIso)
        assertEquals("2026-12-14", week2.weekEndIso)

        val buffer31 = calc.computeActiveWeekTimeline(startDateIso = "2026-12-01", todayIso = "2026-12-29")
        assertTrue(buffer31.isBufferPeriod)
        assertEquals(3, buffer31.bufferDaysCount)
        assertEquals(3, buffer31.days.size)
        assertEquals("2026-12-29", buffer31.weekStartIso)
        assertEquals("2026-12-31", buffer31.weekEndIso)
    }

    @Test
    fun `multi-week logs isolate active week progress on Weekly goal while accumulating across Month Quarter and 6M`() {
        val calc = GoalTimelineCalculator()
        val dates = calc.computeCascadeDates("2026-12-01")

        val goals = listOf(
            SmartGoal(
                id = "g_6m", userId = "u1", groupId = "grp", parentGoalId = null,
                horizon = GoalHorizon.SIX_MONTH, lifePriority = LifePriority.ACADEMIC_JOB,
                priorityRank = GoalPriorityRank.PRIMARY_MUST_DO, periodLabel = "৬ মাস",
                title = "LinkedIn Followers", measurableMetric = "10000 টি",
                targetValue = 10_000.0, currentValue = 0.0, unit = "টি",
                startDateIso = dates.startDateIso, dueDateIso = dates.sixMonthDueDateIso
            ),
            SmartGoal(
                id = "g_q1", userId = "u1", groupId = "grp", parentGoalId = "g_6m",
                horizon = GoalHorizon.QUARTERLY, lifePriority = LifePriority.ACADEMIC_JOB,
                priorityRank = GoalPriorityRank.PRIMARY_MUST_DO, periodLabel = "কোয়ার্টার ১",
                title = "LinkedIn Followers", measurableMetric = "2500 টি",
                targetValue = 2_500.0, currentValue = 0.0, unit = "টি",
                startDateIso = dates.startDateIso, dueDateIso = dates.quarterlyDueDateIso
            ),
            SmartGoal(
                id = "g_m1", userId = "u1", groupId = "grp", parentGoalId = "g_q1",
                horizon = GoalHorizon.MONTHLY, lifePriority = LifePriority.ACADEMIC_JOB,
                priorityRank = GoalPriorityRank.PRIMARY_MUST_DO, periodLabel = "চলতি মাস",
                title = "LinkedIn Followers", measurableMetric = "800 টি",
                targetValue = 800.0, currentValue = 0.0, unit = "টি",
                startDateIso = dates.startDateIso, dueDateIso = dates.monthlyDueDateIso
            ),
            SmartGoal(
                id = "g_w1", userId = "u1", groupId = "grp", parentGoalId = "g_m1",
                horizon = GoalHorizon.WEEKLY, lifePriority = LifePriority.ACADEMIC_JOB,
                priorityRank = GoalPriorityRank.PRIMARY_MUST_DO, periodLabel = "সপ্তাহ ১",
                title = "LinkedIn Followers", measurableMetric = "200 টি",
                targetValue = 200.0, currentValue = 0.0, unit = "টি",
                startDateIso = dates.weeklyStartDateIso, dueDateIso = dates.weeklyDueDateIso
            )
        )

        val logs = listOf(
            DailyProgressLog("l_w1", "u1", "grp", null, "W1", "g_w1", "2026-12-03", null, 180.0, "টি", "Week 1 followers"),
            DailyProgressLog("l_w2", "u1", "grp", null, "W2", "g_w1", "2026-12-10", null, 190.0, "টি", "Week 2 followers")
        )

        // Evaluated on 2026-12-10 (Week 2 of December is running!)
        val rolledWeek2 = rollupUseCase.computeRolledUpGoals(goals, logs, todayIso = "2026-12-10")
            .associateBy { it.id }

        // Weekly shows Week 2's active progress (190 / 200)
        assertEquals(190.0, rolledWeek2.getValue("g_w1").currentValue, 0.001)
        // Monthly, Quarterly & 6-Month accumulate Week 1 (180) + Week 2 (190) = 370!
        assertEquals(370.0, rolledWeek2.getValue("g_m1").currentValue, 0.001)
        assertEquals(370.0, rolledWeek2.getValue("g_q1").currentValue, 0.001)
        assertEquals(370.0, rolledWeek2.getValue("g_6m").currentValue, 0.001)
    }

    @Test
    fun `weekly goal strictly blocks input exceeding target 400 with relax punchline and builds 7-day slots`() {
        val calc = GoalTimelineCalculator()
        val weekTimeline = calc.computeActiveWeekTimeline(
            startDateIso = "2026-12-01",
            todayIso = "2026-12-01"
        )
        assertEquals(7, weekTimeline.days.size)
        assertEquals("2026-12-01", weekTimeline.days.first().dateIso)
        assertTrue(weekTimeline.days.first().isToday)
        assertEquals("2026-12-07", weekTimeline.days.last().dateIso)

        // Target is 400, other days have 350 -> max allowed today is 50
        val overfillAttempt = rollupUseCase.validateWeeklyGoalDayAllocation(
            weeklyTarget = 400.0,
            otherDaysTotalInWeek = 350.0,
            newDayUnits = 50_000.0,
            unitLabel = "ফলোয়ার"
        )
        assertTrue(overfillAttempt.isFailure)
        assertTrue(
            overfillAttempt.exceptionOrNull()!!.message!!.contains("Have a relax", ignoreCase = true)
        )

        // Already at 400/400 -> trying to add more returns relax punchline
        val alreadyDoneAttempt = rollupUseCase.validateWeeklyGoalDayAllocation(
            weeklyTarget = 400.0,
            otherDaysTotalInWeek = 400.0,
            newDayUnits = 10.0,
            unitLabel = "ফলোয়ার"
        )
        assertTrue(alreadyDoneAttempt.isFailure)
        assertTrue(
            alreadyDoneAttempt.exceptionOrNull()!!.message!!.contains("You've done your goal", ignoreCase = true)
        )

        // Exact completion (350 + 50 = 400) succeeds and flags goal-completed celebration!
        val exactHit = rollupUseCase.validateWeeklyGoalDayAllocation(
            weeklyTarget = 400.0,
            otherDaysTotalInWeek = 350.0,
            newDayUnits = 50.0,
            unitLabel = "ফলোয়ার"
        )
        assertTrue(exactHit.isSuccess)
        assertTrue(exactHit.getOrThrow())

        // Clearing a misclicked day to 0 succeeds
        val clearMisclick = rollupUseCase.validateWeeklyGoalDayAllocation(
            weeklyTarget = 400.0,
            otherDaysTotalInWeek = 150.0,
            newDayUnits = 0.0,
            unitLabel = "ফলোয়ার"
        )
        assertTrue(clearMisclick.isSuccess)
    }

    @Test
    fun `life priority defines exact 7 goal sectors and safely maps legacy database values`() {
        val titles = LifePriority.entries.map { it.titleEn }
        assertEquals(
            listOf(
                "Spiritual",
                "Career & Professional",
                "Financial",
                "Academic / Job",
                "Self Growth",
                "Health",
                "Personal Goals"
            ),
            titles
        )

        val personalGoals = LifePriority.PERSONAL_GOALS
        assertTrue(personalGoals.subFocus.contains("Personal Fulfilment", ignoreCase = true))
        assertTrue(personalGoals.subFocus.contains("Relationship", ignoreCase = true))
        assertTrue(personalGoals.subFocus.contains("Contribute to Ummah", ignoreCase = true))

        // Legacy Room/Supabase values must map cleanly without throwing
        assertEquals(LifePriority.SPIRITUAL, LifePriority.fromStored("SPIRITUALITY"))
        assertEquals(LifePriority.PERSONAL_GOALS, LifePriority.fromStored("RELATIONSHIP"))
        assertEquals(LifePriority.FINANCIAL, LifePriority.fromStored("FINANCE"))
        assertEquals(LifePriority.HEALTH, LifePriority.fromStored("HEALTH_WELLBEING"))
        assertEquals(LifePriority.ACADEMIC_JOB, LifePriority.fromStored("ACADEMIC_SKILL_CAREER"))
        assertEquals(LifePriority.SELF_GROWTH, LifePriority.fromStored("PERSONAL_DEVELOPMENT"))
        assertEquals(LifePriority.CAREER_PROFESSIONAL, LifePriority.fromStored("CAREER_PROFESSIONAL"))
        assertEquals(LifePriority.SPIRITUAL, LifePriority.fromStored("UNKNOWN_FUTURE_VALUE"))
    }

    @Test
    fun `decimal hours like 1_2 and 1_5 accumulate accurately without float drift and cap at target 5`() {
        assertEquals("1.5", DecimalInputHelper.sanitizeDecimalInput("১.৫"))
        assertEquals("1.2", DecimalInputHelper.sanitizeDecimalInput("1,2"))
        assertEquals("1.25", DecimalInputHelper.sanitizeDecimalInput("1.2.599"))
        assertEquals("1.", DecimalInputHelper.sanitizeDecimalInput("1."))
        assertEquals(1.5, DecimalInputHelper.parseDecimalOrNull("১.৫")!!, 0.0001)
        assertEquals("5", DecimalInputHelper.formatGoalNumber(5.0))
        assertEquals("1.5", DecimalInputHelper.formatGoalNumber(1.5))

        // Weekly goal target 5 hours; 1.2 + 1.5 = 2.7; remaining must be exact 2.3
        val ok = rollupUseCase.validateWeeklyGoalDayAllocation(
            weeklyTarget = 5.0,
            otherDaysTotalInWeek = 1.2,
            newDayUnits = 1.5,
            unitLabel = "ঘণ্টা"
        )
        assertTrue(ok.isSuccess)
        assertFalse(ok.getOrThrow())

        // Exact finish: 2.7 + 2.3 = 5.0 succeeds and marks 100% complete
        val exactFinish = rollupUseCase.validateWeeklyGoalDayAllocation(
            weeklyTarget = 5.0,
            otherDaysTotalInWeek = 2.7,
            newDayUnits = 2.3,
            unitLabel = "ঘণ্টা"
        )
        assertTrue(exactFinish.isSuccess)
        assertTrue(exactFinish.getOrThrow())

        // Overfill: 2.7 + 2.35 = 5.05 > 5.0 blocked!
        val overfill = rollupUseCase.validateWeeklyGoalDayAllocation(
            weeklyTarget = 5.0,
            otherDaysTotalInWeek = 2.7,
            newDayUnits = 2.35,
            unitLabel = "ঘণ্টা"
        )
        assertTrue(overfill.isFailure)

        // Rollup bottom-up preserves fractional hours cleanly across M / Q / 6M
        val goals = listOf(
            SmartGoal("g_6m", "u1", "grp", null, null, GoalHorizon.SIX_MONTH, LifePriority.ACADEMIC_JOB, GoalPriorityRank.PRIMARY_MUST_DO, "6M", "Coding Hours", "120 ঘণ্টা", 120.0, 0.0, "ঘণ্টা", startDateIso = "2026-11-25"),
            SmartGoal("g_q1", "u1", "grp", "g_6m", null, GoalHorizon.QUARTERLY, LifePriority.ACADEMIC_JOB, GoalPriorityRank.PRIMARY_MUST_DO, "Q1", "Coding Hours", "60 ঘণ্টা", 60.0, 0.0, "ঘণ্টা", startDateIso = "2026-11-25"),
            SmartGoal("g_m1", "u1", "grp", "g_q1", null, GoalHorizon.MONTHLY, LifePriority.ACADEMIC_JOB, GoalPriorityRank.PRIMARY_MUST_DO, "M1", "Coding Hours", "20 ঘণ্টা", 20.0, 0.0, "ঘণ্টা", startDateIso = "2026-11-25"),
            SmartGoal("g_w1", "u1", "grp", "g_m1", null, GoalHorizon.WEEKLY, LifePriority.ACADEMIC_JOB, GoalPriorityRank.PRIMARY_MUST_DO, "W1", "Coding Hours", "5 ঘণ্টা", 5.0, 0.0, "ঘণ্টা", startDateIso = "2026-11-25")
        )
        val logs = listOf(
            DailyProgressLog("d1", "u1", "grp", null, "W1", "g_w1", "2026-11-25", null, 1.2, "ঘণ্টা"),
            DailyProgressLog("d2", "u1", "grp", null, "W1", "g_w1", "2026-11-26", null, 1.5, "ঘণ্টা")
        )
        val rolled = rollupUseCase.computeRolledUpGoals(goals, logs, todayIso = "2026-11-26").associateBy { it.id }
        assertEquals(2.7, rolled.getValue("g_w1").currentValue, 0.001)
        assertEquals(2.7, rolled.getValue("g_m1").currentValue, 0.001)
        assertEquals(54, rolled.getValue("g_w1").progressPercent)
        assertEquals(2.7, rolled.getValue("g_6m").currentValue, 0.001)
    }

    // ========================================================================
    // 6. GoalFlow Weighted Scoring (70/30 Goal + 50/40/10 Habit -> 70/30 Overall),
    //    Time Tracking % (Planned vs Actual), & 1-3 Goal Caps
    // ========================================================================

    @Test
    fun `goal flow computes weighted 70-30 goal score 50-40-10 habit score and 73_7 overall example`() {
        val flowUseCase = EvaluateGoalFlowProgressUseCase()

        // P1 Goal = 80%, P2 Goal = 60% -> 80*0.7 + 60*0.3 = 56 + 18 = 74.0%
        val goals = listOf(
            SmartGoal(
                "w_p1", "u1", "g1", null, null, GoalHorizon.WEEKLY,
                LifePriority.CAREER_PROFESSIONAL, GoalPriorityRank.PRIMARY_MUST_DO,
                "W1", "Primary Goal", "100", 100.0, 80.0
            ),
            SmartGoal(
                "w_p2", "u1", "g1", null, null, GoalHorizon.WEEKLY,
                LifePriority.SELF_GROWTH, GoalPriorityRank.SECONDARY_IMPORTANT,
                "W1", "Secondary Goal", "100", 100.0, 60.0
            )
        )

        // Habits: P1 = 4/5 (80%) * 50%, P2 = 3/4 (75%) * 40%, P3 = avg(20%, 40%) = 30% * 10%
        // => 40.0 + 30.0 + 3.0 = 73.0%
        val exactHabits = listOf(
            Habit("h1", "u1", "g1", LifePriority.SPIRITUAL, HabitTier.FIRST_MUST_DO, "H1", 5, listOf(true, true, true, true, false, false, false)), // 80%
            Habit("h2", "u1", "g1", LifePriority.HEALTH, HabitTier.SECOND_IMPORTANT, "H2", 4, listOf(true, true, true, false, false, false, false)), // 75%
            Habit("h3a", "u1", "g1", LifePriority.SELF_GROWTH, HabitTier.THIRD_GOOD_TO_DO, "H3a", 5, listOf(true, false, false, false, false, false, false)), // 20%
            Habit("h3b", "u1", "g1", LifePriority.SELF_GROWTH, HabitTier.THIRD_GOOD_TO_DO, "H3b", 5, listOf(true, true, false, false, false, false, false)) // 40%
        )

        val summary = flowUseCase.evaluate(
            weeklyOrActiveGoals = goals,
            habits = exactHabits,
            todayTimeLog = DailyTimeLog("2026-11-28", plannedMinutes = 120, actualMinutes = 95)
        )

        assertEquals(74.0, summary.goalScore.weightedPercent, 0.01)
        assertEquals(73.0, summary.habitScore.weightedPercent, 0.01)
        assertEquals(73.7, summary.overallPercent, 0.01)
        assertFalse(summary.isOverallOnTarget) // < 80% -> Red!

        // Time tracking: 2 hours (120m) planned, 1 hour 35 mins (95m) worked = 79.2% -> < 80% Red!
        assertEquals(120, summary.timeSummary.plannedMinutes)
        assertEquals(95, summary.timeSummary.actualMinutes)
        assertEquals(79.2, summary.timeSummary.completionPercent, 0.01)
        assertFalse(summary.timeSummary.isOnTarget)

        // When 100m worked out of 120m = 83.3% -> >= 80% Green!
        val onTargetTime = flowUseCase.evaluateTime(DailyTimeLog("2026-11-28", plannedMinutes = 120, actualMinutes = 100))
        assertEquals(83.3, onTargetTime.completionPercent, 0.01)
        assertTrue(onTargetTime.isOnTarget)
    }

    @Test
    fun `goal cascade enforces max 3 user goals in Primary and max 3 user goals in Secondary`() {
        val threePrimary = (1..3).map { idx ->
            SmartGoal(
                "wp_$idx", "u1", "g1", "mp_$idx", null, GoalHorizon.WEEKLY,
                LifePriority.CAREER_PROFESSIONAL, GoalPriorityRank.PRIMARY_MUST_DO,
                "W1", "P$idx", "10", 10.0, 0.0
            )
        }
        val fourthPrimaryCheck = validationUseCase.validateGoalCascadeWithLimit(
            title = "4th Primary Goal",
            sixMonthTarget = 100.0,
            quarterTarget = 50.0,
            monthlyTarget = 20.0,
            weeklyTarget = 5.0,
            priorityRank = GoalPriorityRank.PRIMARY_MUST_DO,
            existingWeeklyGoals = threePrimary
        )
        assertTrue(fourthPrimaryCheck.isFailure)

        // Secondary tier is still 0/3, so adding a Secondary goal succeeds!
        val secondaryCheck = validationUseCase.validateGoalCascadeWithLimit(
            title = "1st Secondary Goal",
            sixMonthTarget = 100.0,
            quarterTarget = 50.0,
            monthlyTarget = 20.0,
            weeklyTarget = 5.0,
            priorityRank = GoalPriorityRank.SECONDARY_IMPORTANT,
            existingWeeklyGoals = threePrimary
        )
        assertTrue(secondaryCheck.isSuccess)
    }

    @Test
    fun `habit computes target days consistency and formatted label from specific scheduled RoutineDays`() {
        val mwfHabit = Habit(
            id = "h_mwf",
            userId = "u1",
            groupId = "g1",
            lifePriority = LifePriority.HEALTH,
            tier = HabitTier.FIRST_MUST_DO,
            title = "Morning Walk",
            targetDaysPerWeek = 3,
            completedDaysThisWeek = listOf(true, false, true, false, true, false, false),
            scheduledDays = setOf(RoutineDay.WEDNESDAY, RoutineDay.SATURDAY, RoutineDay.MONDAY)
        )

        assertEquals(3, mwfHabit.effectiveTargetDaysPerWeek)
        assertEquals(100, mwfHabit.weeklyConsistencyPercent)
        assertEquals("শনি, সোম, বুধ (3 দিন)", mwfHabit.formattedScheduledDays(isBangla = true))
        assertEquals("Sat, Mon, Wed (3d)", mwfHabit.formattedScheduledDays(isBangla = false))

        val everydayHabit = mwfHabit.copy(
            targetDaysPerWeek = 7,
            scheduledDays = RoutineDay.entries.toSet()
        )
        assertEquals("প্রতিদিন (৭ দিন)", everydayHabit.formattedScheduledDays(isBangla = true))
        assertEquals("Every day (7d)", everydayHabit.formattedScheduledDays(isBangla = false))
    }

    @Test
    fun `today habits filter returns only habits scheduled on todayRoutineDay across all tiers`() {
        val flowUseCase = EvaluateGoalFlowProgressUseCase()
        val satMorningWalk = Habit(
            id = "h_sat_1",
            userId = "u1",
            groupId = "g1",
            lifePriority = LifePriority.HEALTH,
            tier = HabitTier.SECOND_IMPORTANT,
            title = "Saturday Walk",
            targetDaysPerWeek = 2,
            completedDaysThisWeek = List(7) { false },
            scheduledDays = setOf(RoutineDay.SATURDAY, RoutineDay.WEDNESDAY)
        )
        val sunStudy = Habit(
            id = "h_sun_1",
            userId = "u1",
            groupId = "g1",
            lifePriority = LifePriority.SPIRITUAL,
            tier = HabitTier.FIRST_MUST_DO,
            title = "Sunday Study",
            targetDaysPerWeek = 1,
            completedDaysThisWeek = List(7) { false },
            scheduledDays = setOf(RoutineDay.SUNDAY)
        )
        val satGoodToDo = Habit(
            id = "h_sat_3",
            userId = "u1",
            groupId = "g1",
            lifePriority = LifePriority.SELF_GROWTH,
            tier = HabitTier.THIRD_GOOD_TO_DO,
            title = "Saturday Journal",
            targetDaysPerWeek = 1,
            completedDaysThisWeek = List(7) { false },
            scheduledDays = setOf(RoutineDay.SATURDAY)
        )

        val todaySaturday = flowUseCase.habitsScheduledForDay(
            habits = listOf(satGoodToDo, sunStudy, satMorningWalk),
            day = RoutineDay.SATURDAY
        )

        assertEquals(listOf("h_sat_1", "h_sat_3"), todaySaturday.map { it.id })

        val goals = listOf(
            SmartGoal(
                "s1", "u1", "g1", null, null, GoalHorizon.WEEKLY,
                LifePriority.HEALTH, GoalPriorityRank.SECONDARY_IMPORTANT, "W1", "Sec 1", "10", 10.0, 0.0
            ),
            SmartGoal(
                "m1", "u1", "g1", null, null, GoalHorizon.MONTHLY,
                LifePriority.HEALTH, GoalPriorityRank.PRIMARY_MUST_DO, "M1", "Month 1", "10", 10.0, 0.0
            ),
            SmartGoal(
                "p1", "u1", "g1", null, null, GoalHorizon.WEEKLY,
                LifePriority.CAREER_PROFESSIONAL, GoalPriorityRank.PRIMARY_MUST_DO, "W1", "Pri 1", "10", 10.0, 0.0
            )
        )
        val weeklyOrdered = flowUseCase.weeklyGoalsByPriority(goals)
        assertEquals(listOf("p1", "s1"), weeklyOrdered.map { it.id })
    }

    @Test
    fun `todo and habit updates for 3rd remain open until 4th midnight and lock strictly after`() {
        val nov3 = "2026-11-03"

        // Same day (3rd Nov) at 14:00 -> Editable
        val nov3Afternoon = java.time.LocalDateTime.of(2026, 11, 3, 14, 0)
        assertTrue(validationUseCase.isWithinNextDayMidnightDeadline(nov3, nov3Afternoon))
        assertTrue(validationUseCase.validateUpdateDeadline(nov3, nov3Afternoon).isSuccess)

        // Next day (4th Nov) right before 12:00 AM midnight (23:59) -> Editable
        val nov4BeforeMidnight = java.time.LocalDateTime.of(2026, 11, 4, 23, 59)
        assertTrue(validationUseCase.isWithinNextDayMidnightDeadline(nov3, nov4BeforeMidnight))
        assertTrue(validationUseCase.validateUpdateDeadline(nov3, nov4BeforeMidnight).isSuccess)
        val remaining = validationUseCase.remainingDurationUntilMidnightDeadline(nov3, java.time.LocalDateTime.of(2026, 11, 4, 21, 30))
        assertEquals(150L, remaining?.toMinutes())

        // Past 4th midnight (5th Nov 00:00) -> Strictly LOCKED!
        val pastNov4Midnight = java.time.LocalDateTime.of(2026, 11, 5, 0, 0)
        assertFalse(validationUseCase.isWithinNextDayMidnightDeadline(nov3, pastNov4Midnight))
        assertTrue(validationUseCase.validateUpdateDeadline(nov3, pastNov4Midnight).isFailure)

        // Future date (4th Nov when now is 3rd Nov) -> Locked!
        assertFalse(validationUseCase.isWithinNextDayMidnightDeadline("2026-11-04", nov3Afternoon))
        assertTrue(validationUseCase.validateUpdateDeadline("2026-11-04", nov3Afternoon).isFailure)
    }

    @Test
    fun `habit week date resolves Sat-to-Fri index to exact LocalDate around today`() {
        // Monday 2026-11-30 (orderIndex = 2 in Sat..Fri)
        val monday = java.time.LocalDate.of(2026, 11, 30)
        assertEquals(java.time.LocalDate.of(2026, 11, 28), validationUseCase.weekDateForHabitIndex(0, monday)) // Sat (2d ago -> locked)
        assertEquals(java.time.LocalDate.of(2026, 11, 29), validationUseCase.weekDateForHabitIndex(1, monday)) // Sun (1d ago -> editable)
        assertEquals(java.time.LocalDate.of(2026, 11, 30), validationUseCase.weekDateForHabitIndex(2, monday)) // Mon (today -> editable)
        assertEquals(java.time.LocalDate.of(2026, 12, 1), validationUseCase.weekDateForHabitIndex(3, monday))  // Tue (future -> locked)
    }

    @Test
    fun `weekly target 5 auto-calculates monthly 20, quarter 60, sixMonth 120 when blank`() {
        val resolvedFromWeeklyOnly = validationUseCase.resolveCascadeTargets(
            sixMonthInput = null,
            quarterInput = null,
            monthlyInput = null,
            weeklyInput = 5.0
        )!!
        assertEquals(5.0, resolvedFromWeeklyOnly.weekly, 0.001)
        assertEquals(20.0, resolvedFromWeeklyOnly.monthly, 0.001)
        assertEquals(60.0, resolvedFromWeeklyOnly.quarter, 0.001)
        assertEquals(120.0, resolvedFromWeeklyOnly.sixMonth, 0.001)

        // Custom monthly overrides 20 -> 25, while quarter (75) and 6M (150) cascade from custom monthly
        val resolvedWithCustomMonthly = validationUseCase.resolveCascadeTargets(
            sixMonthInput = null,
            quarterInput = null,
            monthlyInput = 25.0,
            weeklyInput = 5.0
        )!!
        assertEquals(25.0, resolvedWithCustomMonthly.monthly, 0.001)
        assertEquals(75.0, resolvedWithCustomMonthly.quarter, 0.001)
        assertEquals(150.0, resolvedWithCustomMonthly.sixMonth, 0.001)
    }

    @Test
    fun `goal quota allows max 1 weekly-only, max 1 monthly-only, and flexible 3+2 or 2+3 cascades within 6 total`() {
        val weeklyOnlyGoal = SmartGoal(
            "wo_1", "u1", "g1", null, null, GoalHorizon.WEEKLY,
            LifePriority.HEALTH, GoalPriorityRank.PRIMARY_MUST_DO, "W1", "Weekly Only", "টি", 5.0, 0.0
        )
        val p1Cascades3 = (1..3).map { idx ->
            SmartGoal(
                "wp_$idx", "u1", "g1", "mp_$idx", null, GoalHorizon.WEEKLY,
                LifePriority.CAREER_PROFESSIONAL, GoalPriorityRank.PRIMARY_MUST_DO, "W1", "P$idx", "টি", 10.0, 0.0
            )
        }
        val p2Cascades2 = (1..2).map { idx ->
            SmartGoal(
                "ws_$idx", "u1", "g1", "ms_$idx", null, GoalHorizon.WEEKLY,
                LifePriority.SELF_GROWTH, GoalPriorityRank.SECONDARY_IMPORTANT, "W1", "S$idx", "টি", 10.0, 0.0
            )
        }

        // 1 Weekly-Only + 3 Primary + 1 Secondary -> adding 2nd Secondary (3+2 = 5 cascades + 1 WO = 6) SUCCEEDS!
        val existingWith3P1S = listOf(weeklyOnlyGoal) + p1Cascades3 + listOf(p2Cascades2.first())
        assertTrue(
            validationUseCase.validateGoalCreationWithQuota(
                title = "2nd Secondary",
                scope = GoalCreationScope.FULL_CASCADE,
                priorityRank = GoalPriorityRank.SECONDARY_IMPORTANT,
                existingGoals = existingWith3P1S
            ).isSuccess
        )

        // With 1 Weekly-Only + 3 Primary + 2 Secondary = 6 total -> 2nd Weekly-Only FAILS & 3rd Secondary FAILS!
        val fullAtSix = listOf(weeklyOnlyGoal) + p1Cascades3 + p2Cascades2
        assertTrue(
            validationUseCase.validateGoalCreationWithQuota(
                title = "2nd Weekly Only",
                scope = GoalCreationScope.WEEKLY_ONLY,
                priorityRank = GoalPriorityRank.PRIMARY_MUST_DO,
                existingGoals = existingWith3P1S
            ).isFailure
        )
        assertTrue(
            validationUseCase.validateGoalCreationWithQuota(
                title = "3rd Secondary overflow",
                scope = GoalCreationScope.FULL_CASCADE,
                priorityRank = GoalPriorityRank.SECONDARY_IMPORTANT,
                existingGoals = fullAtSix
            ).isFailure
        )

        // Conversely, 1 Monthly-Only + 2 Primary + 2 Secondary -> adding 3rd Secondary (2+3 = 5 cascades + 1 MO = 6) ALSO SUCCEEDS!
        val monthlyOnlyGoal = SmartGoal(
            "mo_1", "u1", "g1", null, null, GoalHorizon.MONTHLY,
            LifePriority.FINANCIAL, GoalPriorityRank.PRIMARY_MUST_DO, "M1", "Monthly Only", "টি", 20.0, 0.0
        )
        val p1TwoAndP2Two = listOf(monthlyOnlyGoal) + p1Cascades3.take(2) + p2Cascades2
        assertTrue(
            validationUseCase.validateGoalCreationWithQuota(
                title = "3rd Secondary with 2 Primary",
                scope = GoalCreationScope.FULL_CASCADE,
                priorityRank = GoalPriorityRank.SECONDARY_IMPORTANT,
                existingGoals = p1TwoAndP2Two
            ).isSuccess
        )

        // When BOTH 1 Weekly-Only AND 1 Monthly-Only exist -> max 4 cascades (e.g. 2+2), 5th cascade FAILS!
        val bothStandalonesAnd4Cascades = listOf(weeklyOnlyGoal, monthlyOnlyGoal) + p1Cascades3.take(2) + p2Cascades2
        assertTrue(
            validationUseCase.validateGoalCreationWithQuota(
                title = "5th Cascade when both locks used",
                scope = GoalCreationScope.FULL_CASCADE,
                priorityRank = GoalPriorityRank.PRIMARY_MUST_DO,
                existingGoals = bothStandalonesAnd4Cascades
            ).isFailure
        )
    }

    @Test
    fun `standalone monthly-only goal sums direct progress logs within its month`() {
        val standaloneMonthly = SmartGoal(
            id = "mo_standalone",
            userId = "u1",
            groupId = "g1",
            parentGoalId = null,
            horizon = GoalHorizon.MONTHLY,
            lifePriority = LifePriority.SELF_GROWTH,
            priorityRank = GoalPriorityRank.PRIMARY_MUST_DO,
            periodLabel = "চলতি মাস",
            title = "Read 20 Books/Pages",
            measurableMetric = "20 পাতা",
            targetValue = 20.0,
            currentValue = 0.0,
            unit = "পৃষ্ঠা",
            startDateIso = "2026-11-01"
        )
        val logs = listOf(
            DailyProgressLog("l1", "u1", "g1", null, "Monthly", "mo_standalone", "2026-11-10", null, 7.5, "পৃষ্ঠা"),
            DailyProgressLog("l2", "u1", "g1", null, "Monthly", "mo_standalone", "2026-11-20", null, 5.0, "পৃষ্ঠা")
        )
        val rolled = rollupUseCase.computeRolledUpGoals(
            goals = listOf(standaloneMonthly),
            progressLogs = logs,
            todayIso = "2026-11-30"
        )
        assertEquals(12.5, rolled.single().currentValue, 0.001)
    }

    @Test
    fun `form validators return specific guidance when custom unit, title, days, or targets are missing`() {
        val emptyQuota = GoalQuotaStatus()

        // 1. Custom unit selected but text left blank -> explicit message!
        val missingCustomUnit = validationUseCase.validateGoalDialogInput(
            title = "Quran Hifz",
            isCustomUnit = true,
            customUnitText = "   ",
            scope = GoalCreationScope.FULL_CASCADE,
            parsedSixMonth = null,
            parsedQuarter = null,
            parsedMonthly = null,
            parsedWeekly = 5.0,
            priorityRank = GoalPriorityRank.PRIMARY_MUST_DO,
            quotaStatus = emptyQuota,
            isBangla = true
        )
        assertNotNull(missingCustomUnit)
        assertTrue(missingCustomUnit!!.contains("কাস্টম"))

        // 2. Missing weekly target when saving full cascade -> explicit message!
        val missingWeekly = validationUseCase.validateGoalDialogInput(
            title = "Quran Hifz",
            isCustomUnit = true,
            customUnitText = "আয়াত",
            scope = GoalCreationScope.FULL_CASCADE,
            parsedSixMonth = 120.0,
            parsedQuarter = 60.0,
            parsedMonthly = 20.0,
            parsedWeekly = null,
            priorityRank = GoalPriorityRank.PRIMARY_MUST_DO,
            quotaStatus = emptyQuota,
            isBangla = true
        )
        assertNotNull(missingWeekly)
        assertTrue(missingWeekly!!.contains("সাপ্তাহিক"))

        // 3. Valid custom unit + weekly only = null (passes!)
        assertNull(
            validationUseCase.validateGoalDialogInput(
                title = "Quran Hifz",
                isCustomUnit = true,
                customUnitText = "আয়াত",
                scope = GoalCreationScope.FULL_CASCADE,
                parsedSixMonth = null,
                parsedQuarter = null,
                parsedMonthly = null,
                parsedWeekly = 5.0,
                priorityRank = GoalPriorityRank.PRIMARY_MUST_DO,
                quotaStatus = emptyQuota,
                isBangla = true
            )
        )

        // 4. Habit validation catches missing weekdays
        val missingHabitDays = validationUseCase.validateHabitDialogInput(
            title = "Walk",
            tier = HabitTier.FIRST_MUST_DO,
            tierCount = 0,
            selectedDays = emptySet(),
            isBangla = true
        )
        assertNotNull(missingHabitDays)

        // 5. To-Do validation catches locked date and blank title
        assertNotNull(validationUseCase.validateDailyTodoInput(title = "Task", isDateLocked = true, isBangla = true))
        assertNotNull(validationUseCase.validateDailyTodoInput(title = "", isDateLocked = false, isBangla = true))
        assertNull(validationUseCase.validateDailyTodoInput(title = "Review PR", isDateLocked = false, isBangla = true))

        // 6. Time tracking validation catches invalid planned/worked duration
        assertNotNull(validationUseCase.validateTimeTrackingInput(0, 10, false, false, true))
        assertNotNull(validationUseCase.validateTimeTrackingInput(120, 0, true, true, true))
        assertNull(validationUseCase.validateTimeTrackingInput(120, 95, false, false, true))

        // 7. Onboarding & Weekly review validators catch missing inputs
        assertNotNull(validationUseCase.validateOnboardingInput("Tariq", "a@b.com", "30000", agreed = false, isBangla = true))
        assertNull(validationUseCase.validateOnboardingInput("Tariq", "a@b.com", "30000", agreed = true, isBangla = true))
        assertNotNull(validationUseCase.validateWeeklyReviewInput("", "100%", true))
        assertNull(validationUseCase.validateWeeklyReviewInput("Target 1", "90%", true))
    }

    @Test
    fun `proportional horizon targets scale cleanly from any anchor horizon including decimals`() {
        // From Weekly 53 -> Monthly 212, Quarter 636, 6-Month 1272
        val fromWeekly = validationUseCase.computeProportionalTargets(GoalHorizon.WEEKLY, 53.0)!!
        assertEquals(53.0, fromWeekly.weekly, 0.001)
        assertEquals(212.0, fromWeekly.monthly, 0.001)
        assertEquals(636.0, fromWeekly.quarter, 0.001)
        assertEquals(1272.0, fromWeekly.sixMonth, 0.001)

        // From Monthly 30 -> Weekly 7.5, Quarter 90, 6-Month 180
        val fromMonthly = validationUseCase.computeProportionalTargets(GoalHorizon.MONTHLY, 30.0)!!
        assertEquals(7.5, fromMonthly.weekly, 0.001)
        assertEquals(30.0, fromMonthly.monthly, 0.001)
        assertEquals(90.0, fromMonthly.quarter, 0.001)
        assertEquals(180.0, fromMonthly.sixMonth, 0.001)

        // From Quarter 60 -> Weekly 5, Monthly 20, 6-Month 120
        val fromQuarter = validationUseCase.computeProportionalTargets(GoalHorizon.QUARTERLY, 60.0)!!
        assertEquals(5.0, fromQuarter.weekly, 0.001)
        assertEquals(20.0, fromQuarter.monthly, 0.001)
        assertEquals(60.0, fromQuarter.quarter, 0.001)
        assertEquals(120.0, fromQuarter.sixMonth, 0.001)

        // From 6-Month 1200 -> Quarter 600, Monthly 200, Weekly 50
        val fromSixMonth = validationUseCase.computeProportionalTargets(GoalHorizon.SIX_MONTH, 1200.0)!!
        assertEquals(50.0, fromSixMonth.weekly, 0.001)
        assertEquals(200.0, fromSixMonth.monthly, 0.001)
        assertEquals(600.0, fromSixMonth.quarter, 0.001)
        assertEquals(1200.0, fromSixMonth.sixMonth, 0.001)
    }

    // ========================================================================
    // 7. B-05 Habit Pace Scoring, Unscheduled Day Guard, Multi-Week Streak & B-01 Rules
    // ========================================================================

    @Test
    fun `habit pace scoring on Saturday scores 100 percent when scheduled Saturday habits are done and ignores future unelapsed tiers`() {
        val flowUseCase = EvaluateGoalFlowProgressUseCase()
        // Saturday 2026-11-28 (day index 0 of Sat..Fri week)
        val saturday = java.time.LocalDate.of(2026, 11, 28)

        val habits = listOf(
            // P1 (50%): Everyday 7d/wk -> Saturday done (1/1 elapsed = 100%)
            Habit(
                id = "h_fajr", userId = "u1", groupId = "g1",
                lifePriority = LifePriority.SPIRITUAL, tier = HabitTier.FIRST_MUST_DO,
                title = "Fajr & Quran", targetDaysPerWeek = 7,
                completedDaysThisWeek = listOf(true, false, false, false, false, false, false),
                scheduledDays = RoutineDay.entries.toSet()
            ),
            // P2 (40%): Mon & Wed only -> 0 elapsed days on Saturday (should NOT drag score down!)
            Habit(
                id = "h_gym", userId = "u1", groupId = "g1",
                lifePriority = LifePriority.HEALTH, tier = HabitTier.SECOND_IMPORTANT,
                title = "Gym", targetDaysPerWeek = 2,
                completedDaysThisWeek = List(7) { false },
                scheduledDays = setOf(RoutineDay.MONDAY, RoutineDay.WEDNESDAY)
            ),
            // P3 (10%): Friday only -> 0 elapsed days on Saturday
            Habit(
                id = "h_reflect", userId = "u1", groupId = "g1",
                lifePriority = LifePriority.SELF_GROWTH, tier = HabitTier.THIRD_GOOD_TO_DO,
                title = "Friday Reflection", targetDaysPerWeek = 1,
                completedDaysThisWeek = List(7) { false },
                scheduledDays = setOf(RoutineDay.FRIDAY)
            )
        )

        val satScore = flowUseCase.evaluateHabitScore(habits, today = saturday)
        assertEquals(100.0, satScore.weightedPercent, 0.01)
        assertTrue(satScore.isOnTarget)

        // On Monday 2026-11-30 (day index 2): P1 has 3 elapsed days (Sat, Sun, Mon; only Sat done -> 33.3%),
        // P2 has 1 elapsed day (Mon; not done -> 0%), P3 still 0 elapsed (Friday not reached yet)
        val monday = java.time.LocalDate.of(2026, 11, 30)
        val monScore = flowUseCase.evaluateHabitScore(habits, today = monday)
        // P1 = 33.33% * 50 / 90 = 18.5%
        assertEquals(18.5, monScore.weightedPercent, 0.1)
        assertFalse(monScore.isOnTarget)
    }

    @Test
    fun `unscheduled weekday check-off is blocked and cannot inflate completedCountThisWeek`() {
        val mwfHabit = Habit(
            id = "h_mwf", userId = "u1", groupId = "g1",
            lifePriority = LifePriority.HEALTH, tier = HabitTier.FIRST_MUST_DO,
            title = "Walk", targetDaysPerWeek = 3,
            // Even if Tuesday (index 3) is somehow true in legacy data, completedCountThisWeek ignores unscheduled days
            completedDaysThisWeek = listOf(true, false, true, true, false, false, false),
            scheduledDays = setOf(RoutineDay.SATURDAY, RoutineDay.MONDAY, RoutineDay.WEDNESDAY)
        )
        assertEquals(2, mwfHabit.completedCountThisWeek)

        // Tuesday 2026-12-01 is NOT in {Sat, Mon, Wed} -> rejected!
        val tuesdayAfternoon = java.time.LocalDateTime.of(2026, 12, 1, 15, 0)
        assertTrue(
            validationUseCase.validateHabitDateToggle(mwfHabit, "2026-12-01", tuesdayAfternoon).isFailure
        )
        // Monday 2026-11-30 IS in {Sat, Mon, Wed} and within grace window on Tuesday -> allowed!
        assertTrue(
            validationUseCase.validateHabitDateToggle(mwfHabit, "2026-11-30", tuesdayAfternoon).isSuccess
        )
    }

    @Test
    fun `multi-week habit streak survives Saturday week boundary across consecutive scheduled days`() {
        val scheduled = setOf(RoutineDay.SATURDAY, RoutineDay.MONDAY, RoutineDay.FRIDAY)
        val completedDates = setOf(
            "2026-11-21", // Sat
            "2026-11-23", // Mon
            "2026-11-27", // Fri
            "2026-11-28"  // Next week Sat
        )
        // On Saturday 2026-11-28 after checking Sat -> full 4-session streak preserved across week boundary!
        assertEquals(
            4,
            validationUseCase.calculateHabitStreak(
                scheduledDays = scheduled,
                completedDates = completedDates,
                today = java.time.LocalDate.of(2026, 11, 28)
            )
        )
        // On Monday 2026-11-30 BEFORE checking Monday -> today skipped without breaking 4-day streak!
        assertEquals(
            4,
            validationUseCase.calculateHabitStreak(
                scheduledDays = scheduled,
                completedDates = completedDates,
                today = java.time.LocalDate.of(2026, 11, 30)
            )
        )
        // On Tuesday 2026-12-01 after missing Monday -> streak resets to 0!
        assertEquals(
            0,
            validationUseCase.calculateHabitStreak(
                scheduledDays = scheduled,
                completedDates = completedDates,
                today = java.time.LocalDate.of(2026, 12, 1)
            )
        )
    }

    @Test
    fun `regular member cannot directly delete user-created Goal or Habit but Manager or default seed can`() {
        assertTrue(
            validationUseCase.validateDirectUserDeletion(
                targetType = DeletionTargetType.GOAL,
                isDefaultSeed = false,
                isManager = false
            ).isFailure
        )
        assertTrue(
            validationUseCase.validateDirectUserDeletion(
                targetType = DeletionTargetType.HABIT,
                isDefaultSeed = false,
                isManager = false
            ).isFailure
        )
        assertTrue(
            validationUseCase.validateDirectUserDeletion(
                targetType = DeletionTargetType.GOAL,
                isDefaultSeed = false,
                isManager = true
            ).isSuccess
        )
        assertTrue(
            validationUseCase.validateDirectUserDeletion(
                targetType = DeletionTargetType.HABIT,
                isDefaultSeed = true,
                isManager = false
            ).isSuccess
        )
    }

    // ========================================================================
    // 8. B-08, B-09, B-17, B-18 Domain Rules Verification
    // ========================================================================

    @Test
    fun `B-08 missing primary goals or habits cannot normalize secondary or third tier to 100 percent`() {
        val flowUseCase = EvaluateGoalFlowProgressUseCase()

        // Only 2nd Priority Goal at 100% (0 Primary goals) -> capped at 30%, NOT 100%
        val onlySecondaryGoal = listOf(
            SmartGoal(
                "s1", "u1", "g1", null, null, GoalHorizon.WEEKLY,
                LifePriority.SELF_GROWTH, GoalPriorityRank.SECONDARY_IMPORTANT,
                "W1", "Side Goal", "10", 10.0, 10.0
            )
        )
        val goalScore = flowUseCase.evaluateGoalScore(onlySecondaryGoal)
        assertEquals(30.0, goalScore.weightedPercent, 0.01)
        assertFalse(goalScore.isOnTarget)

        // Only 3rd Priority Habit at 100% (0 P1 & 0 P2 habits) -> capped at 10%, NOT 100%
        val onlyP3Habit = listOf(
            Habit(
                "h3", "u1", "g1", LifePriority.SELF_GROWTH, HabitTier.THIRD_GOOD_TO_DO,
                "Read 5m", 1, listOf(true, false, false, false, false, false, false),
                scheduledDays = setOf(RoutineDay.SATURDAY)
            )
        )
        val habitScore = flowUseCase.evaluateHabitScore(onlyP3Habit, today = java.time.LocalDate.of(2026, 11, 28))
        assertEquals(10.0, habitScore.weightedPercent, 0.01)

        // Overall with 0 Goals and 100% P1 Habit -> capped at 30% (Habit pillar weight)
        val p1Habit = onlyP3Habit.first().copy(tier = HabitTier.FIRST_MUST_DO)
        val overallNoGoals = flowUseCase.evaluate(
            weeklyOrActiveGoals = emptyList(),
            habits = listOf(p1Habit),
            todayTimeLog = null,
            today = java.time.LocalDate.of(2026, 11, 28)
        )
        assertEquals(30.0, overallNoGoals.overallPercent, 0.01)
    }

    @Test
    fun `B-09 rejects inverted cascade hierarchy and rolls up percent-unit cascade cumulatively`() {
        // Inverted cascade: weekly 50 > monthly 20 -> rejected!
        val invertedErr = validationUseCase.validateGoalDialogInput(
            title = "Inverted",
            isCustomUnit = false,
            customUnitText = "",
            scope = GoalCreationScope.FULL_CASCADE,
            parsedSixMonth = 100.0,
            parsedQuarter = 60.0,
            parsedMonthly = 20.0,
            parsedWeekly = 50.0,
            priorityRank = GoalPriorityRank.PRIMARY_MUST_DO,
            quotaStatus = GoalQuotaStatus(),
            isBangla = true
        )
        assertNotNull(invertedErr)

        // Percent-unit cascade with W=25%, M=100%, Q=100%, 6M=100%: Week 1 completion (25%) -> M=25%, NOT 100%!
        val pctGoals = listOf(
            SmartGoal("g_6m", "u1", "grp", null, null, GoalHorizon.SIX_MONTH, LifePriority.ACADEMIC_JOB, GoalPriorityRank.PRIMARY_MUST_DO, "6M", "Syllabus", "100%", 100.0, 0.0, "%", startDateIso = "2026-12-01"),
            SmartGoal("g_q1", "u1", "grp", "g_6m", null, GoalHorizon.QUARTERLY, LifePriority.ACADEMIC_JOB, GoalPriorityRank.PRIMARY_MUST_DO, "Q1", "Syllabus", "100%", 100.0, 0.0, "%", startDateIso = "2026-12-01"),
            SmartGoal("g_m1", "u1", "grp", "g_q1", null, GoalHorizon.MONTHLY, LifePriority.ACADEMIC_JOB, GoalPriorityRank.PRIMARY_MUST_DO, "M1", "Syllabus", "100%", 100.0, 0.0, "%", startDateIso = "2026-12-01"),
            SmartGoal("g_w1", "u1", "grp", "g_m1", null, GoalHorizon.WEEKLY, LifePriority.ACADEMIC_JOB, GoalPriorityRank.PRIMARY_MUST_DO, "W1", "Syllabus", "25%", 25.0, 0.0, "%", startDateIso = "2026-12-01")
        )
        val week1Log = listOf(
            DailyProgressLog("p1", "u1", "grp", null, "W1", "g_w1", "2026-12-03", null, 25.0, "%")
        )
        val rolledWeek1 = rollupUseCase.computeRolledUpGoals(pctGoals, week1Log, todayIso = "2026-12-03").associateBy { it.id }
        assertEquals(25.0, rolledWeek1.getValue("g_w1").currentValue, 0.01)
        assertEquals(25.0, rolledWeek1.getValue("g_m1").currentValue, 0.01)

        // On Week 2 (Dec 09), weekly resets to 0%, while December Monthly retains Week 1's 25%!
        val rolledWeek2 = rollupUseCase.computeRolledUpGoals(pctGoals, week1Log, todayIso = "2026-12-09").associateBy { it.id }
        assertEquals(0.0, rolledWeek2.getValue("g_w1").currentValue, 0.01)
        assertEquals(25.0, rolledWeek2.getValue("g_m1").currentValue, 0.01)
    }

    @Test
    fun `B-17 and B-18 validate 24h time cap, 0-59 minutes, negative decimal rejection, and email format`() {
        // Minutes > 59 rejected
        assertNotNull(validationUseCase.validateTimeTrackingInput(120, 60, false, false, true, plannedMinsPart = 75))
        assertNotNull(validationUseCase.validateTimeTrackingInput(120, 60, false, false, true, workedMinsPart = 90))
        // > 24 hours (1440 min) rejected
        assertNotNull(validationUseCase.validateTimeTrackingInput(1500, 60, false, false, true))
        assertNotNull(validationUseCase.validateTimeTrackingInput(120, 60, true, true, true, resultingActualMin = 1500))
        // Valid 24h boundary passes
        assertNull(validationUseCase.validateTimeTrackingInput(1440, 1440, false, false, true))

        // Negative decimal rejected instead of silently stripping '-'
        assertNull(DecimalInputHelper.parseDecimalOrNull("-5"))
        assertNull(DecimalInputHelper.parseDecimalOrNull(" -1.5 "))
        assertEquals(1.5, DecimalInputHelper.parseDecimalOrNull("1.5")!!, 0.001)

        // Email format validation
        assertNotNull(validationUseCase.validateOnboardingInput("Tariq", "not-an-email", "30000", true, true))
        assertNull(validationUseCase.validateOnboardingInput("Tariq", "tariq@example.com", "30000", true, true))
    }

    @Test
    fun `B-07 handles 30-day, 31-day, non-leap Feb, and leap Feb buffer periods accurately`() {
        val calc = GoalTimelineCalculator()

        // 30-day month (November): Days 29-30 -> 2 buffer days
        val novBuffer = calc.computeActiveWeekTimeline("2026-11-01", todayIso = "2026-11-30")
        assertTrue(novBuffer.isBufferPeriod)
        assertEquals(2, novBuffer.bufferDaysCount)
        assertEquals(listOf("2026-11-29", "2026-11-30"), novBuffer.days.map { it.dateIso })

        // 31-day month (December): Days 29-31 -> 3 buffer days
        val decBuffer = calc.computeActiveWeekTimeline("2026-12-01", todayIso = "2026-12-31")
        assertTrue(decBuffer.isBufferPeriod)
        assertEquals(3, decBuffer.bufferDaysCount)
        assertEquals(listOf("2026-12-29", "2026-12-30", "2026-12-31"), decBuffer.days.map { it.dateIso })

        // Non-leap Feb 2026 (28 days): Feb 28 is Week 4 Day 7; March 1 cleanly starts Month 2 Week 1!
        val feb28 = calc.computeActiveWeekTimeline("2026-02-01", todayIso = "2026-02-28")
        assertFalse(feb28.isBufferPeriod)
        assertEquals(4, feb28.weekInMonth)
        assertEquals(7, feb28.dayInWeek)

        val mar1 = calc.computeActiveWeekTimeline("2026-02-01", todayIso = "2026-03-01")
        assertFalse(mar1.isBufferPeriod)
        assertEquals(2, mar1.monthCycleNumber)
        assertEquals(1, mar1.weekInMonth)
        assertEquals("2026-03-01", mar1.weekStartIso)
        assertEquals("2026-03-07", mar1.weekEndIso)

        // Leap Feb 2028 (29 days): Feb 29 is a 1-day buffer period
        val leapFeb29 = calc.computeActiveWeekTimeline("2028-02-01", todayIso = "2028-02-29")
        assertTrue(leapFeb29.isBufferPeriod)
        assertEquals(1, leapFeb29.bufferDaysCount)
        assertEquals(listOf("2028-02-29"), leapFeb29.days.map { it.dateIso })
    }

    @Test
    fun `B-07 prompts Week 2 with remaining Monthly quota suggestion and rolls buffer days 29-31 into Monthly Quarter and 6M`() {
        val resolver = ResolveActiveWeeklyPlanUseCase()
        val baseGoals = listOf(
            SmartGoal("g_6m", "u1", "grp", null, null, GoalHorizon.SIX_MONTH, LifePriority.SELF_GROWTH, GoalPriorityRank.PRIMARY_MUST_DO, "৬ মাস", "Read Books", "120 টি", 120.0, 0.0, "টি", startDateIso = "2026-12-01", dueDateIso = "2027-05-31"),
            SmartGoal("g_q1", "u1", "grp", "g_6m", null, GoalHorizon.QUARTERLY, LifePriority.SELF_GROWTH, GoalPriorityRank.PRIMARY_MUST_DO, "কোয়ার্টার ১", "Read Books", "60 টি", 60.0, 0.0, "টি", startDateIso = "2026-12-01", dueDateIso = "2027-02-28"),
            SmartGoal("g_m1", "u1", "grp", "g_q1", null, GoalHorizon.MONTHLY, LifePriority.SELF_GROWTH, GoalPriorityRank.PRIMARY_MUST_DO, "চলতি মাস", "Read Books", "20 টি", 20.0, 0.0, "টি", startDateIso = "2026-12-01", dueDateIso = "2026-12-31"),
            SmartGoal("g_w1", "u1", "grp", "g_m1", null, GoalHorizon.WEEKLY, LifePriority.SELF_GROWTH, GoalPriorityRank.PRIMARY_MUST_DO, "১ম সপ্তাহ", "Read Books", "5 টি", 5.0, 0.0, "টি", startDateIso = "2026-12-01", dueDateIso = "2026-12-07")
        )
        val w1Logs = listOf(
            DailyProgressLog("l1", "u1", "grp", null, "W1", "g_w1", "2026-12-03", null, 4.0, "টি")
        )

        // On Dec 8 (Week 2 started!), Week 1 finished with 4/20 monthly -> remaining = 16 / 3 weeks = 5.33 suggested!
        val rolledDec8 = rollupUseCase.computeRolledUpGoals(baseGoals, w1Logs, todayIso = "2026-12-08")
        val planDec8 = resolver.resolve(rolledDec8, todayIso = "2026-12-08")
        assertFalse(planDec8.isBufferPeriod)
        assertEquals(1, planDec8.pendingNextWeekPrompts.size)
        val promptW2 = planDec8.pendingNextWeekPrompts.single()
        assertEquals(2, promptW2.timeline.weekInMonth)
        assertEquals(16.0, promptW2.remainingMonthlyTarget, 0.01)
        assertEquals(3, promptW2.remainingWeeksInMonth)
        assertEquals(5.33, promptW2.suggestedWeeklyTarget, 0.01)

        // User adds Weeks 2, 3, 4 under the SAME Monthly parent -> quota MUST still count as 1 initiative (NOT 4)!
        val withAll4Weeks = baseGoals + listOf(
            SmartGoal("g_w2", "u1", "grp", "g_m1", null, GoalHorizon.WEEKLY, LifePriority.SELF_GROWTH, GoalPriorityRank.PRIMARY_MUST_DO, "২য় সপ্তাহ", "Read Books", "5 টি", 5.0, 0.0, "টি", startDateIso = "2026-12-08", dueDateIso = "2026-12-14"),
            SmartGoal("g_w3", "u1", "grp", "g_m1", null, GoalHorizon.WEEKLY, LifePriority.SELF_GROWTH, GoalPriorityRank.PRIMARY_MUST_DO, "৩য় সপ্তাহ", "Read Books", "5 টি", 5.0, 0.0, "টি", startDateIso = "2026-12-15", dueDateIso = "2026-12-21"),
            SmartGoal("g_w4", "u1", "grp", "g_m1", null, GoalHorizon.WEEKLY, LifePriority.SELF_GROWTH, GoalPriorityRank.PRIMARY_MUST_DO, "৪র্থ সপ্তাহ", "Read Books", "5 টি", 5.0, 0.0, "টি", startDateIso = "2026-12-22", dueDateIso = "2026-12-28")
        )
        val quota = validationUseCase.evaluateGoalQuota(withAll4Weeks)
        assertEquals(1, quota.primaryCascadeCount)
        assertEquals(1, quota.totalActiveInitiatives)

        // Across Weeks 1..4 user completes 4 + 5 + 4 + 4 = 17 out of 20 Monthly target -> 3 remaining for Buffer (Dec 29-31)!
        val monthLogsBeforeBuffer = listOf(
            DailyProgressLog("l1", "u1", "grp", null, "W1", "g_w1", "2026-12-03", null, 4.0, "টি"),
            DailyProgressLog("l2", "u1", "grp", null, "W2", "g_w2", "2026-12-10", null, 5.0, "টি"),
            DailyProgressLog("l3", "u1", "grp", null, "W3", "g_w3", "2026-12-17", null, 4.0, "টি"),
            DailyProgressLog("l4", "u1", "grp", null, "W4", "g_w4", "2026-12-24", null, 4.0, "টি")
        )
        val rolledDec29Before = rollupUseCase.computeRolledUpGoals(withAll4Weeks, monthLogsBeforeBuffer, todayIso = "2026-12-29")
        val planDec29 = resolver.resolve(rolledDec29Before, todayIso = "2026-12-29")
        assertTrue(planDec29.isBufferPeriod)
        assertEquals(0, planDec29.pendingNextWeekPrompts.size)
        assertEquals(1, planDec29.activeBufferItems.size)
        assertEquals(3.0, planDec29.activeBufferItems.single().remainingMonthlyTarget, 0.01)

        // User logs 2 on Dec 29 and 1 on Dec 30 directly on the Monthly goal (Buffer catch-up) -> hits 20/20 (100%)!
        val withBufferLogs = monthLogsBeforeBuffer + listOf(
            DailyProgressLog("b1", "u1", "grp", null, "Buffer", "g_m1", "2026-12-29", null, 2.0, "টি"),
            DailyProgressLog("b2", "u1", "grp", null, "Buffer", "g_m1", "2026-12-30", null, 1.0, "টি")
        )
        val rolledDec30After = rollupUseCase.computeRolledUpGoals(withAll4Weeks, withBufferLogs, todayIso = "2026-12-30")
            .associateBy { it.id }
        assertEquals(20.0, rolledDec30After.getValue("g_m1").currentValue, 0.01)
        assertEquals(100, rolledDec30After.getValue("g_m1").progressPercent)
        assertEquals(20.0, rolledDec30After.getValue("g_q1").currentValue, 0.01)
        assertEquals(20.0, rolledDec30After.getValue("g_6m").currentValue, 0.01)
    }

    @Test
    fun `multi-manager group recognizes co-managers and blocks any manager from approving their own deletion request`() {
        val group = AccountabilityGroup(
            id = "g1",
            name = "Cohort Alpha",
            description = "",
            inviteCode = "AOS-80P",
            managerUserId = "u_mgr_1",
            members = listOf(
                GroupMember("m1", "g1", "t1", "u_mgr_1", "Manager 1", "M1", MemberRole.MANAGER, MemberStatus.ACTIVE),
                GroupMember("m2", "g1", "t1", "u_mgr_2", "Manager 2", "M2", MemberRole.MANAGER, MemberStatus.ACTIVE),
                GroupMember("m3", "g1", "t1", "u_mem_1", "Member 1", "MB", MemberRole.MEMBER, MemberStatus.ACTIVE),
                GroupMember("m4", "g1", "t1", "u_pending", "Pending User", "PU", MemberRole.MEMBER, MemberStatus.PENDING_APPROVAL)
            )
        )

        // Both Manager 1 and Co-Manager 2 have full manager rights; pending/regular members do not
        assertTrue(group.isUserManager("u_mgr_1"))
        assertTrue(group.isUserManager("u_mgr_2"))
        assertFalse(group.isUserManager("u_mem_1"))
        assertFalse(group.isUserManager("u_pending"))
        assertEquals(3, group.activeMembers.size)
        assertEquals(1, group.pendingJoinRequests.size)

        // Manager 1 requests deletion of Manager 1's OWN Goal -> Manager 1 CANNOT approve it!
        val mgr1OwnReq = DeletionRequest(
            id = "req_1",
            groupId = "g1",
            requesterUserId = "u_mgr_1",
            requesterName = "Manager 1",
            targetType = DeletionTargetType.GOAL,
            targetId = "goal_1",
            targetTitle = "My Own Goal"
        )
        assertTrue(
            validationUseCase.validatePeerManagerDeletionApproval(
                request = mgr1OwnReq,
                approverUserId = "u_mgr_1",
                isApproverGroupManager = true,
                isApproverSuperAdmin = false
            ).isFailure
        )

        // Co-Manager 2 CAN approve Manager 1's deletion request!
        assertTrue(
            validationUseCase.validatePeerManagerDeletionApproval(
                request = mgr1OwnReq,
                approverUserId = "u_mgr_2",
                isApproverGroupManager = true,
                isApproverSuperAdmin = false
            ).isSuccess
        )

        // Super Admin CAN also approve Manager 1's deletion request even if single-manager group
        assertTrue(
            validationUseCase.validatePeerManagerDeletionApproval(
                request = mgr1OwnReq,
                approverUserId = "u_mgr_1",
                isApproverGroupManager = true,
                isApproverSuperAdmin = true
            ).isSuccess
        )

        // Direct self-delete is ALSO blocked for Manager 1's own Goal/Habit
        assertTrue(
            validationUseCase.validateDirectUserDeletion(
                targetType = DeletionTargetType.GOAL,
                isDefaultSeed = false,
                isManager = true,
                ownerUserId = "u_mgr_1",
                actorUserId = "u_mgr_1",
                isSuperAdmin = false
            ).isFailure
        )
    }

    @Test
    fun `auth OTP and password validation enforces valid email, 6-digit numeric OTP, and min 6-char password`() {
        assertNull(validationUseCase.validateSignUpOtpRequestInput("Tariq Islam", "tariq@example.com", isBangla = true))
        assertNotNull(validationUseCase.validateSignUpOtpRequestInput("", "tariq@example.com", isBangla = true))
        assertNotNull(validationUseCase.validateSignUpOtpRequestInput("Tariq", "bad-email", isBangla = true))

        assertNull(validationUseCase.validateOtpAndPasswordInput("123456", "secret12", isBangla = true))
        assertNotNull(validationUseCase.validateOtpAndPasswordInput("12345", "secret12", isBangla = true))
        assertNotNull(validationUseCase.validateOtpAndPasswordInput("12ab56", "secret12", isBangla = true))
        assertNotNull(validationUseCase.validateOtpAndPasswordInput("123456", "12345", isBangla = true))
    }

    @Test
    fun `measurable habits partial marking combines with 70-30 Goal-Habit overall scoring accurately`() {
        val today = java.time.LocalDate.of(2026, 12, 12) // Saturday (index 0)
        val todayIso = today.toString()

        val gP1 = SmartGoal(
            id = "g1", userId = "u1", groupId = "gr1", parentGoalId = null,
            horizon = GoalHorizon.WEEKLY, lifePriority = LifePriority.SELF_GROWTH,
            priorityRank = GoalPriorityRank.PRIMARY_MUST_DO, periodLabel = "W1",
            title = "Reading", measurableMetric = "100 pages", targetValue = 100.0, currentValue = 80.0, unit = "পৃষ্ঠা"
        )
        val gP2 = SmartGoal(
            id = "g2", userId = "u1", groupId = "gr1", parentGoalId = null,
            horizon = GoalHorizon.WEEKLY, lifePriority = LifePriority.CAREER_PROFESSIONAL,
            priorityRank = GoalPriorityRank.SECONDARY_IMPORTANT, periodLabel = "W1",
            title = "Project", measurableMetric = "10 sessions", targetValue = 10.0, currentValue = 10.0, unit = "সেশন"
        )

        val hP1 = Habit(
            id = "h1", userId = "u1", groupId = "gr1", lifePriority = LifePriority.SPIRITUAL,
            tier = HabitTier.FIRST_MUST_DO, title = "Salah", targetDaysPerWeek = 7,
            completedDaysThisWeek = List(7) { false }, scheduledDays = RoutineDay.entries.toSet(),
            measurementMode = HabitMeasurementMode.MEASURABLE, dailyTargetValue = 5.0, unit = "ওয়াক্ত",
            dailyLoggedUnits = mapOf(todayIso to 4.0) // 4/5 = 80%
        )
        val hP2 = Habit(
            id = "h2", userId = "u1", groupId = "gr1", lifePriority = LifePriority.SELF_GROWTH,
            tier = HabitTier.SECOND_IMPORTANT, title = "Book", targetDaysPerWeek = 7,
            completedDaysThisWeek = List(7) { false }, scheduledDays = RoutineDay.entries.toSet(),
            measurementMode = HabitMeasurementMode.MEASURABLE, dailyTargetValue = 10.0, unit = "পৃষ্ঠা",
            dailyLoggedUnits = mapOf(todayIso to 12.0) // 12/10 capped at 100%!
        )
        val hP3 = Habit(
            id = "h3", userId = "u1", groupId = "gr1", lifePriority = LifePriority.HEALTH,
            tier = HabitTier.THIRD_GOOD_TO_DO, title = "Workout", targetDaysPerWeek = 7,
            completedDaysThisWeek = List(7) { false }, scheduledDays = RoutineDay.entries.toSet(),
            measurementMode = HabitMeasurementMode.MEASURABLE, dailyTargetValue = 30.0, unit = "মিনিট",
            dailyLoggedUnits = mapOf(todayIso to 15.0) // 15/30 = 50%
        )

        val summary = EvaluateGoalFlowProgressUseCase().evaluate(
            weeklyOrActiveGoals = listOf(gP1, gP2),
            habits = listOf(hP1, hP2, hP3),
            todayTimeLog = null,
            today = today
        )

        // Goal = 80*0.7 + 100*0.3 = 86.0% (60.2 / 70)
        // Habit = 80*0.5 + 100*0.4 + 50*0.1 = 85.0% (25.5 / 30)
        // Overall = 60.2 + 25.5 = 85.7%
        assertEquals(86.0, summary.goalScore.weightedPercent, 0.05)
        assertEquals(85.0, summary.habitScore.weightedPercent, 0.05)
        assertEquals(85.7, summary.overallPercent, 0.05)
        assertTrue(summary.isOverallOnTarget)

        // Measurable streak qualifies at >=80% (4/5 Salah = 1 day streak), not at 50% (15/30 Workout = 0)
        assertEquals(1, validationUseCase.calculateHabitStreak(hP1, today))
        assertEquals(0, validationUseCase.calculateHabitStreak(hP3, today))
    }

    @Test
    fun `mid-month proration and rolling 6-month cycle score fairly from user start date`() {
        val profile = UserProfile(
            id = "u1", fullName = "Nirob", email = "n@test.com", avatarInitials = "NI",
            trialStartDateIso = "2026-12-12",
            trialEndDateIso = "2026-12-31",
            programStartDateIso = "2027-01-01"
        )
        val dec15 = java.time.LocalDate.of(2026, 12, 15)
        assertTrue(profile.isInTrialPeriod(dec15))
        assertEquals(java.time.LocalDate.of(2026, 12, 12), profile.effectiveScoringStartDate(dec15))

        // Habit started Dec 12 and completed Dec 12..15 = 100% prorated monthly score (not penalized for Dec 1..11!)
        val dailyHabit = Habit(
            id = "h_prorate", userId = "u1", groupId = "gr1", lifePriority = LifePriority.SPIRITUAL,
            tier = HabitTier.FIRST_MUST_DO, title = "Fajr", targetDaysPerWeek = 7,
            completedDaysThisWeek = List(7) { false }, scheduledDays = RoutineDay.entries.toSet(),
            completedDates = setOf("2026-12-12", "2026-12-13", "2026-12-14", "2026-12-15")
        )
        val proratedMonthly = dailyHabit.monthlyProratedPercent(dec15, profile.effectiveScoringStartDate(dec15))
        assertEquals(100.0, proratedMonthly, 0.05)

        // Official 6-month cycle rolls independently: Jan 2027 = Month 1, Feb 2027 = Month 2, Mar 2027 = Month 3
        assertFalse(profile.isInTrialPeriod(java.time.LocalDate.of(2027, 2, 10)))
        assertEquals(1, profile.personalCycleMonthIndex(java.time.LocalDate.of(2027, 1, 5)))
        assertEquals(2, profile.personalCycleMonthIndex(java.time.LocalDate.of(2027, 2, 10)))
        assertEquals(3, profile.personalCycleMonthIndex(java.time.LocalDate.of(2027, 3, 1)))
    }

    @Test
    fun `goal dialog requires explicit priority selection and supports Quarterly-Only 3-month scope`() {
        val noPriorityErr = validationUseCase.validateGoalDialogInput(
            title = "Memorize Juz Amma",
            isCustomUnit = false,
            customUnitText = "",
            scope = GoalCreationScope.QUARTERLY_ONLY,
            parsedSixMonth = null,
            parsedQuarter = 30.0,
            parsedMonthly = 10.0,
            parsedWeekly = 2.5,
            priorityRank = null,
            quotaStatus = GoalQuotaStatus(),
            isBangla = true
        )
        assertNotNull(noPriorityErr)

        val validQuarterly = validationUseCase.validateGoalDialogInput(
            title = "Memorize Juz Amma",
            isCustomUnit = false,
            customUnitText = "",
            scope = GoalCreationScope.QUARTERLY_ONLY,
            parsedSixMonth = null,
            parsedQuarter = 30.0,
            parsedMonthly = 10.0,
            parsedWeekly = 2.5,
            priorityRank = GoalPriorityRank.PRIMARY_MUST_DO,
            quotaStatus = GoalQuotaStatus(),
            isBangla = true
        )
        assertNull(validQuarterly)
    }

    @Test
    fun `BUG-08 editing a cascade goal propagates title, unit, and priority across all connected horizons while keeping each target intact`() {
        val qGoal = SmartGoal(
            id = "gq", userId = "u1", groupId = "grp1", parentGoalId = null,
            horizon = GoalHorizon.QUARTERLY, lifePriority = LifePriority.SPIRITUAL,
            priorityRank = GoalPriorityRank.SECONDARY_IMPORTANT, periodLabel = "Q1",
            title = "Read Tafsir", measurableMetric = "600 পৃষ্ঠা", targetValue = 600.0, currentValue = 0.0, unit = "পৃষ্ঠা"
        )
        val mGoal = SmartGoal(
            id = "gm", userId = "u1", groupId = "grp1", parentGoalId = "gq", parentGoalTitle = "Read Tafsir",
            horizon = GoalHorizon.MONTHLY, lifePriority = LifePriority.SPIRITUAL,
            priorityRank = GoalPriorityRank.SECONDARY_IMPORTANT, periodLabel = "Month 1",
            title = "Read Tafsir", measurableMetric = "200 পৃষ্ঠা", targetValue = 200.0, currentValue = 0.0, unit = "পৃষ্ঠা"
        )
        val wGoal = SmartGoal(
            id = "gw", userId = "u1", groupId = "grp1", parentGoalId = "gm", parentGoalTitle = "Read Tafsir",
            horizon = GoalHorizon.WEEKLY, lifePriority = LifePriority.SPIRITUAL,
            priorityRank = GoalPriorityRank.SECONDARY_IMPORTANT, periodLabel = "Week 1",
            title = "Read Tafsir", measurableMetric = "50 পৃষ্ঠা", targetValue = 50.0, currentValue = 0.0, unit = "পৃষ্ঠা"
        )
        val unrelated = qGoal.copy(id = "g_other", title = "Run 5K", unit = "কিমি", targetValue = 50.0)

        val updated = PropagateCascadeGoalEditUseCase().computeUpdatedGoals(
            allGoals = listOf(qGoal, mGoal, wGoal, unrelated),
            editedGoalId = "gm",
            newTitle = "Study Quran Tafsir",
            newTargetValue = 240.0,
            newUnit = "মিনিট",
            newPriorityRank = GoalPriorityRank.PRIMARY_MUST_DO
        ).associateBy { it.id }

        assertEquals(3, updated.size)
        assertNull(updated["g_other"])
        assertEquals("Study Quran Tafsir", updated.getValue("gq").title)
        assertEquals(600.0, updated.getValue("gq").targetValue, 0.001)
        assertEquals("মিনিট", updated.getValue("gq").unit)
        assertEquals(GoalPriorityRank.PRIMARY_MUST_DO, updated.getValue("gq").priorityRank)

        assertEquals("Study Quran Tafsir", updated.getValue("gm").title)
        assertEquals("Study Quran Tafsir", updated.getValue("gm").parentGoalTitle)
        assertEquals(240.0, updated.getValue("gm").targetValue, 0.001)

        assertEquals("Study Quran Tafsir", updated.getValue("gw").title)
        assertEquals("Study Quran Tafsir", updated.getValue("gw").parentGoalTitle)
        assertEquals(50.0, updated.getValue("gw").targetValue, 0.001)
        assertEquals("মিনিট", updated.getValue("gw").unit)
    }

    @Test
    fun `BUG-09 standalone quarterly goal without children is included in active weekly plan and scoring`() {
        val standaloneQ = SmartGoal(
            id = "q_solo", userId = "u1", groupId = null, parentGoalId = null,
            horizon = GoalHorizon.QUARTERLY, lifePriority = LifePriority.ACADEMIC_JOB,
            priorityRank = GoalPriorityRank.PRIMARY_MUST_DO, periodLabel = "Q4 2026",
            title = "Complete System Design Course", measurableMetric = "30 modules",
            targetValue = 30.0, currentValue = 15.0, unit = "মডিউল",
            startDateIso = "2026-10-01", dueDateIso = "2026-12-31"
        )
        val cascadeQ = standaloneQ.copy(id = "q_parent", title = "Cascade Q")
        val cascadeM = standaloneQ.copy(
            id = "m_child", parentGoalId = "q_parent", horizon = GoalHorizon.MONTHLY,
            title = "Cascade M", startDateIso = "2026-12-01", dueDateIso = "2026-12-31"
        )
        val cascadeW = standaloneQ.copy(
            id = "w_child", parentGoalId = "m_child", horizon = GoalHorizon.WEEKLY,
            title = "Cascade W", startDateIso = "2026-12-08", dueDateIso = "2026-12-14"
        )

        val resolution = ResolveActiveWeeklyPlanUseCase().resolve(
            goals = listOf(standaloneQ, cascadeQ, cascadeM, cascadeW),
            todayIso = "2026-12-12"
        )

        assertTrue(resolution.standaloneMonthlyGoals.any { it.id == "q_solo" })
        assertTrue(resolution.scoringGoalsForGoalFlow.any { it.id == "q_solo" })
        // Cascade quarterly parent must NOT be double-counted alongside its active weekly child
        assertFalse(resolution.standaloneMonthlyGoals.any { it.id == "q_parent" })
        assertFalse(resolution.scoringGoalsForGoalFlow.any { it.id == "q_parent" })
    }

    @Test
    fun `trial duration 1 to 30 days computes inclusive end date and rejects out-of-range inputs`() {
        val calc = GoalTimelineCalculator()

        // Inclusive end dates: 1 day = same day, 7 days = +6, 30 days = +29
        assertEquals("2026-12-12", calc.computeTrialEndDateIso("2026-12-12", 1))
        assertEquals("2026-12-18", calc.computeTrialEndDateIso("2026-12-12", 7))
        assertEquals("2027-01-10", calc.computeTrialEndDateIso("2026-12-12", 30))

        // Reverse calculation
        assertEquals(1, calc.computeTrialDurationDays("2026-12-12", "2026-12-12"))
        assertEquals(7, calc.computeTrialDurationDays("2026-12-12", "2026-12-18"))
        assertEquals(30, calc.computeTrialDurationDays("2026-12-12", "2027-01-10"))
        assertNull(calc.computeTrialDurationDays("2026-12-12", "2026-12-10"))

        // Validation accepts 1..30 in English & Bangla digits, rejects 0, 31, blank, negatives
        assertEquals(1, calc.validateTrialDurationDays("1", isBangla = true).first)
        assertNull(calc.validateTrialDurationDays("1", isBangla = true).second)
        assertEquals(15, calc.validateTrialDurationDays("১৫", isBangla = true).first)
        assertEquals(30, calc.validateTrialDurationDays("30", isBangla = false).first)

        assertNull(calc.validateTrialDurationDays("0", isBangla = true).first)
        assertNotNull(calc.validateTrialDurationDays("0", isBangla = true).second)
        assertNull(calc.validateTrialDurationDays("31", isBangla = false).first)
        assertNotNull(calc.validateTrialDurationDays("31", isBangla = false).second)
        assertNull(calc.validateTrialDurationDays("", isBangla = true).first)
    }

    @Test
    fun `future dated goals go to upcomingWeeklyGoals without premature NextWeekGoalPrompt or score dilution`() {
        val todayIso = "2026-12-12"
        val activeWeekly = SmartGoal(
            id = "w_now", userId = "u1", groupId = null, parentGoalId = null,
            horizon = GoalHorizon.WEEKLY, lifePriority = LifePriority.SPIRITUAL,
            priorityRank = GoalPriorityRank.PRIMARY_MUST_DO, periodLabel = "W2",
            title = "Active Weekly", measurableMetric = "10 pages",
            targetValue = 10.0, currentValue = 10.0, unit = "পৃষ্ঠা",
            startDateIso = "2026-12-08", dueDateIso = "2026-12-14"
        )
        val futureMonthlyCascade = SmartGoal(
            id = "m_future", userId = "u1", groupId = null, parentGoalId = "q_future",
            horizon = GoalHorizon.MONTHLY, lifePriority = LifePriority.SELF_GROWTH,
            priorityRank = GoalPriorityRank.PRIMARY_MUST_DO, periodLabel = "Jan 2027",
            title = "Jan Book", measurableMetric = "120 pages",
            targetValue = 120.0, currentValue = 0.0, unit = "পৃষ্ঠা",
            startDateIso = "2027-01-01", dueDateIso = "2027-01-31"
        )
        val futureWeeklyChild = SmartGoal(
            id = "w_future_child", userId = "u1", groupId = null, parentGoalId = "m_future",
            horizon = GoalHorizon.WEEKLY, lifePriority = LifePriority.SELF_GROWTH,
            priorityRank = GoalPriorityRank.PRIMARY_MUST_DO, periodLabel = "W1 Jan",
            title = "Jan Book", measurableMetric = "30 pages",
            targetValue = 30.0, currentValue = 0.0, unit = "পৃষ্ঠা",
            startDateIso = "2027-01-01", dueDateIso = "2027-01-07"
        )
        val futureWeeklySolo = SmartGoal(
            id = "w_future_solo", userId = "u1", groupId = null, parentGoalId = null,
            horizon = GoalHorizon.WEEKLY, lifePriority = LifePriority.HEALTH,
            priorityRank = GoalPriorityRank.SECONDARY_IMPORTANT, periodLabel = "W3 Dec",
            title = "Next Week Sprint", measurableMetric = "5 km",
            targetValue = 5.0, currentValue = 0.0, unit = "কিমি",
            startDateIso = "2026-12-15", dueDateIso = "2026-12-21"
        )
        val futureMonthlySolo = SmartGoal(
            id = "m_future_solo", userId = "u1", groupId = null, parentGoalId = null,
            horizon = GoalHorizon.MONTHLY, lifePriority = LifePriority.FINANCIAL,
            priorityRank = GoalPriorityRank.PRIMARY_MUST_DO, periodLabel = "Jan 2027",
            title = "Jan Savings", measurableMetric = "10000 BDT",
            targetValue = 10000.0, currentValue = 0.0, unit = "টাকা",
            startDateIso = "2027-01-01", dueDateIso = "2027-01-31"
        )

        val resolution = ResolveActiveWeeklyPlanUseCase().resolve(
            goals = listOf(activeWeekly, futureMonthlyCascade, futureWeeklyChild, futureWeeklySolo, futureMonthlySolo),
            todayIso = todayIso
        )

        // Only the active weekly goal scores today; future goals don't dilute today's 100% score!
        assertEquals(listOf("w_now"), resolution.activeWeeklyGoals.map { it.id })
        assertEquals(listOf("w_now"), resolution.scoringGoalsForGoalFlow.map { it.id })
        // No premature NextWeekGoalPrompt for a future Monthly goal
        assertTrue(resolution.pendingNextWeekPrompts.isEmpty())
        // Both future weekly goals appear sorted chronologically in upcomingWeeklyGoals
        assertEquals(listOf("w_future_solo", "w_future_child"), resolution.upcomingWeeklyGoals.map { it.id })
    }

    @Test
    fun `mid-month goal start date computes exact 1M 3M and 6M end dates automatically`() {
        val calc = GoalTimelineCalculator()

        // Mid-month start: 2026-12-12 -> 1M ends 2027-01-11, 3M ends 2027-03-11, 6M ends 2027-06-11
        val midDec = calc.computeCascadeDates("2026-12-12")
        assertEquals("2026-12-12", midDec.startDateIso)
        assertEquals("2027-01-11", midDec.monthlyDueDateIso)
        assertEquals("2027-03-11", midDec.quarterlyDueDateIso)
        assertEquals("2027-06-11", midDec.sixMonthDueDateIso)

        // Future mid-month start: 2027-01-15 -> 1M ends 2027-02-14, 3M ends 2027-04-14, 6M ends 2027-07-14
        val midJan = calc.computeCascadeDates("2027-01-15")
        assertEquals("2027-02-14", midJan.monthlyDueDateIso)
        assertEquals("2027-04-14", midJan.quarterlyDueDateIso)
        assertEquals("2027-07-14", midJan.sixMonthDueDateIso)

        // Active horizon window stays open until exact 3M / 6M end date (does not reset early on Mar 1!)
        val qWindowMar5 = calc.activeHorizonWindow("2026-12-12", 3, "2027-03-05")
        assertEquals(java.time.LocalDate.of(2027, 3, 11), qWindowMar5?.second)
        val qWindowMar12 = calc.activeHorizonWindow("2026-12-12", 3, "2027-03-12")
        assertEquals(java.time.LocalDate.of(2027, 3, 12), qWindowMar12?.first)
        assertEquals(java.time.LocalDate.of(2027, 6, 11), qWindowMar12?.second)
    }

    @Test
    fun `in-app update normalizes Google Drive links validates APK header and checks versions`() {
        val sampleId = "1AbCdEfGhIjKlMnOpQrStUvWxYz123456"
        val expectedDirect = "https://drive.usercontent.google.com/download?id=$sampleId&export=download&confirm=t"

        // All common Google Drive sharing formats normalize to direct download URL
        assertEquals(
            expectedDirect,
            AppUpdateUrlHelper.normalizeDownloadUrl("https://drive.google.com/file/d/$sampleId/view?usp=sharing")
        )
        assertEquals(
            expectedDirect,
            AppUpdateUrlHelper.normalizeDownloadUrl("https://drive.google.com/open?id=$sampleId")
        )
        assertEquals(
            expectedDirect,
            AppUpdateUrlHelper.normalizeDownloadUrl("https://drive.google.com/uc?export=download&id=$sampleId")
        )
        assertEquals(
            "https://example.com/releases/goalflow-v2.apk",
            AppUpdateUrlHelper.normalizeDownloadUrl("https://example.com/releases/goalflow-v2.apk")
        )

        // HTTPS safety & SHA-256 hex checks
        assertTrue(AppUpdateUrlHelper.isSafeHttpsDownloadUrl("https://drive.google.com/file/d/$sampleId/view"))
        assertFalse(AppUpdateUrlHelper.isSafeHttpsDownloadUrl("http://drive.google.com/file/d/$sampleId/view"))
        assertFalse(AppUpdateUrlHelper.isSafeHttpsDownloadUrl("https://bad host.com/app.apk"))
        assertTrue(AppUpdateUrlHelper.isValidSha256Hex(null))
        assertTrue(AppUpdateUrlHelper.isValidSha256Hex("a".repeat(64)))
        assertFalse(AppUpdateUrlHelper.isValidSha256Hex("abc123"))

        // ZIP/APK magic header (PK\x03\x04) vs HTML warning page
        assertTrue(AppUpdateUrlHelper.isValidApkZipHeader(byteArrayOf(0x50, 0x4B, 0x03, 0x04, 0x14)))
        assertFalse(AppUpdateUrlHelper.isValidApkZipHeader("<!DOCTYPE html>".toByteArray()))
        assertFalse(AppUpdateUrlHelper.isValidApkZipHeader(byteArrayOf(0x50, 0x4B)))

        // Version evaluation & mandatory logic
        val evaluator = EvaluateAppUpdateUseCase()
        val optionalRelease = AppReleaseInfo(
            versionCode = 2,
            versionName = "1.1.0",
            changelogBn = "নতুন আপডেট",
            changelogEn = "New update",
            downloadUrl = "https://drive.google.com/file/d/$sampleId/view?usp=sharing",
            isMandatory = false,
            minSupportedVersionCode = 1
        )
        val evalOptional = evaluator.evaluate(installedVersionCode = 1, latestRelease = optionalRelease)
        assertNotNull(evalOptional)
        assertFalse(evalOptional!!.isMandatory)
        assertEquals(expectedDirect, evalOptional.normalizedDownloadUrl)
        assertNull(evaluator.evaluate(installedVersionCode = 2, latestRelease = optionalRelease))
        assertNull(evaluator.evaluate(installedVersionCode = 3, latestRelease = optionalRelease))

        val minSupportedRelease = optionalRelease.copy(versionCode = 4, minSupportedVersionCode = 3)
        assertTrue(evaluator.evaluate(installedVersionCode = 2, latestRelease = minSupportedRelease)!!.isMandatory)
        assertFalse(evaluator.evaluate(installedVersionCode = 3, latestRelease = minSupportedRelease)!!.isMandatory)
        assertNull(evaluator.evaluate(installedVersionCode = 1, latestRelease = optionalRelease.copy(downloadUrl = "http://insecure.example/a.apk")))
    }

    @Test
    fun `peer progress visibility is locked by default and respects group toggle and per-member override`() {
        val access = EvaluateFeatureAccessUseCase()
        assertFalse(UnlockableFeature.PEER_PROGRESS_VISIBILITY.defaultEnabled)

        val memberA = GroupMember(
            id = "m_a",
            groupId = "g1",
            subTeamId = null,
            userId = "u_a",
            fullName = "Member A",
            avatarInitials = "MA",
            role = MemberRole.MEMBER,
            goalCompletionPercent = 72,
            habitCompletionPercent = 85
        )
        val memberB = GroupMember(
            id = "m_b",
            groupId = "g1",
            subTeamId = null,
            userId = "u_b",
            fullName = "Member B",
            avatarInitials = "MB",
            role = MemberRole.MEMBER,
            featureOverrides = mapOf(UnlockableFeature.PEER_PROGRESS_VISIBILITY to true)
        )
        val lockedGroup = AccountabilityGroup(
            id = "g1",
            name = "Test Group",
            description = "",
            inviteCode = "AOS-TEST",
            managerUserId = "u_mgr",
            enabledFeatures = setOf(UnlockableFeature.FINANCIAL_VAULT_SADAQAH),
            members = listOf(memberA, memberB)
        )

        // Default locked group: A blocked, B unlocked via per-member override
        assertFalse(access.isFeatureUnlocked(UnlockableFeature.PEER_PROGRESS_VISIBILITY, lockedGroup, memberA))
        assertTrue(access.isFeatureUnlocked(UnlockableFeature.PEER_PROGRESS_VISIBILITY, lockedGroup, memberB))

        // Group unlocked: A unlocked; member C with explicit false override stays locked
        val memberC = memberA.copy(
            id = "m_c",
            userId = "u_c",
            featureOverrides = mapOf(UnlockableFeature.PEER_PROGRESS_VISIBILITY to false)
        )
        val unlockedGroup = lockedGroup.copy(
            enabledFeatures = lockedGroup.enabledFeatures + UnlockableFeature.PEER_PROGRESS_VISIBILITY,
            members = listOf(memberA, memberB, memberC)
        )
        assertTrue(access.isFeatureUnlocked(UnlockableFeature.PEER_PROGRESS_VISIBILITY, unlockedGroup, memberA))
        assertFalse(access.isFeatureUnlocked(UnlockableFeature.PEER_PROGRESS_VISIBILITY, unlockedGroup, memberC))
        assertEquals(72, memberA.goalCompletionPercent)
        assertEquals(85, memberA.habitCompletionPercent)
    }

    @Test
    fun `income visibility is locked by default and archived goal flag reflects deletedAtIso`() {
        val access = EvaluateFeatureAccessUseCase()
        assertFalse(UnlockableFeature.INCOME_VISIBILITY.defaultEnabled)

        val member = GroupMember(
            id = "m_1",
            groupId = "g1",
            subTeamId = null,
            userId = "u_1",
            fullName = "Rahim",
            avatarInitials = "RA",
            role = MemberRole.MEMBER,
            visibleMonthlyIncomeBdt = 45_000L
        )
        val groupOff = AccountabilityGroup(
            id = "g1",
            name = "Group",
            description = "",
            inviteCode = "AOS-INC",
            managerUserId = "u_mgr",
            enabledFeatures = setOf(UnlockableFeature.FINANCIAL_VAULT_SADAQAH),
            members = listOf(member)
        )
        assertFalse(access.isFeatureUnlocked(UnlockableFeature.INCOME_VISIBILITY, groupOff, member))
        assertTrue(
            access.isFeatureUnlocked(
                UnlockableFeature.INCOME_VISIBILITY,
                groupOff.copy(enabledFeatures = groupOff.enabledFeatures + UnlockableFeature.INCOME_VISIBILITY),
                member
            )
        )

        val activeGoal = SmartGoal(
            id = "g_act",
            userId = "u_1",
            groupId = "g1",
            parentGoalId = null,
            horizon = GoalHorizon.WEEKLY,
            lifePriority = LifePriority.FINANCIAL,
            priorityRank = GoalPriorityRank.PRIMARY_MUST_DO,
            periodLabel = "W1",
            title = "Save",
            measurableMetric = "5000 BDT",
            targetValue = 5000.0,
            currentValue = 1000.0,
            unit = "BDT"
        )
        val archivedGoal = activeGoal.copy(
            id = "g_arc",
            deletedAtIso = "2026-12-29T03:00:00Z",
            deletedByUserId = "u_1",
            deleteReason = "Replaced"
        )
        assertFalse(activeGoal.isArchived)
        assertTrue(archivedGoal.isArchived)
        assertEquals("Replaced", archivedGoal.deleteReason)
    }

    @Test
    fun `monthly member report isolates calendar month cleanly and resets fresh on next month`() {
        val monthlyReport = EvaluateMonthlyMemberReportUseCase()
        val decWeekGoal = SmartGoal(
            id = "wg_dec",
            userId = "u1",
            groupId = "g1",
            parentGoalId = null,
            horizon = GoalHorizon.WEEKLY,
            lifePriority = LifePriority.SPIRITUAL,
            priorityRank = GoalPriorityRank.PRIMARY_MUST_DO,
            periodLabel = "W1",
            title = "Dec 1-Week Goal",
            measurableMetric = "10 পৃষ্ঠা",
            targetValue = 10.0,
            currentValue = 0.0,
            unit = "পৃষ্ঠা",
            startDateIso = "2026-12-01",
            dueDateIso = "2026-12-07"
        )
        val decLogs = listOf(
            DailyProgressLog(
                id = "l1",
                userId = "u1",
                groupId = "g1",
                scheduleSlotId = null,
                scheduleSlotTitle = "",
                weeklyGoalId = "wg_dec",
                logDateIso = "2026-12-04",
                makeupForDateIso = null,
                completedUnits = 8.0,
                unitLabel = "পৃষ্ঠা"
            )
        )
        val habit = Habit(
            id = "h1",
            userId = "u1",
            groupId = "g1",
            lifePriority = LifePriority.SPIRITUAL,
            tier = HabitTier.FIRST_MUST_DO,
            title = "Daily Dhikr",
            targetDaysPerWeek = 7,
            completedDaysThisWeek = List(7) { false },
            completedDates = (1..30).map { java.time.LocalDate.of(2026, 12, it).toString() }.toSet()
        )

        // On Dec 30: Dec 1-week goal (80%) + Dec habits (100%) -> 80*0.7 + 100*0.3 = 86%
        val decSummary = monthlyReport.evaluate(
            allGoals = listOf(decWeekGoal),
            progressLogs = decLogs,
            habits = listOf(habit),
            today = java.time.LocalDate.of(2026, 12, 30)
        )
        assertEquals(80.0, decSummary.goalScore.weightedPercent, 0.1)
        assertEquals(100.0, decSummary.habitScore.weightedPercent, 0.1)
        assertEquals(86.0, decSummary.overallPercent, 0.1)

        // On Jan 1: Dec 1-week goal & Dec habit logs have ZERO effect -> fresh 0%!
        val janSummary = monthlyReport.evaluate(
            allGoals = listOf(decWeekGoal),
            progressLogs = decLogs,
            habits = listOf(habit),
            today = java.time.LocalDate.of(2027, 1, 1)
        )
        assertEquals(0.0, janSummary.goalScore.weightedPercent, 0.1)
        assertEquals(0.0, janSummary.habitScore.weightedPercent, 0.1)
        assertEquals(0.0, janSummary.overallPercent, 0.1)

        // Cascade monthly goal started Dec 12 -> Jan 1 counts ONLY Jan logs (0% until logged in Jan)
        val cascadeMonth = SmartGoal(
            id = "mg_casc",
            userId = "u1",
            groupId = "g1",
            parentGoalId = "qg_1",
            horizon = GoalHorizon.MONTHLY,
            lifePriority = LifePriority.SELF_GROWTH,
            priorityRank = GoalPriorityRank.PRIMARY_MUST_DO,
            periodLabel = "M1",
            title = "Read 40 Pages",
            measurableMetric = "40 পৃষ্ঠা",
            targetValue = 40.0,
            currentValue = 0.0,
            unit = "পৃষ্ঠা",
            startDateIso = "2026-12-12",
            dueDateIso = "2027-01-11"
        )
        val cascadeLogs = listOf(
            DailyProgressLog("ldec", "u1", "g1", null, "", "mg_casc", "2026-12-20", null, 20.0, "পৃষ্ঠা"),
            DailyProgressLog("ljan", "u1", "g1", null, "", "mg_casc", "2027-01-02", null, 10.0, "পৃষ্ঠা")
        )
        val janCascadeSummary = monthlyReport.evaluate(
            allGoals = listOf(cascadeMonth),
            progressLogs = cascadeLogs,
            habits = emptyList(),
            today = java.time.LocalDate.of(2027, 1, 3)
        )
        assertEquals(25.0, janCascadeSummary.goalScore.weightedPercent, 0.1)
    }

    @Test
    fun `goal seven day input bar always shows 7 days ending today and blocks future or older than 6 days`() {
        val calc = GoalTimelineCalculator()
        val slotsDec30 = calc.buildGoalSevenDayInputSlots("2026-12-30")
        assertEquals(7, slotsDec30.size)
        assertEquals("2026-12-24", slotsDec30.first().dateIso)
        assertEquals("2026-12-30", slotsDec30.last().dateIso)
        assertTrue(slotsDec30.last().isToday)
        assertFalse(slotsDec30.any { it.dateIso > "2026-12-30" })

        assertTrue(calc.validateGoalLogDateWindow("2026-12-30", "2026-12-30").isSuccess)
        assertTrue(calc.validateGoalLogDateWindow("2026-12-24", "2026-12-30").isSuccess)
        assertTrue(calc.validateGoalLogDateWindow("2026-12-31", "2026-12-30").isFailure)
        assertTrue(calc.validateGoalLogDateWindow("2026-12-23", "2026-12-30").isFailure)
    }
}
