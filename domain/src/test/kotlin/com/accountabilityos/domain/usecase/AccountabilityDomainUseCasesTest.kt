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
                lifePriority = LifePriority.ACADEMIC_SKILL_CAREER,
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
                lifePriority = LifePriority.ACADEMIC_SKILL_CAREER,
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
            UnlockableFeature.entries.toSet(),
            featureUseCase.unlockedFeaturesFor(group, managerMember)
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
    fun `monthly goals enforce max one Primary Must Do and one Secondary Important`() {
        val existingPrimary = SmartGoal(
            id = "goal1",
            userId = "u1",
            groupId = "g1",
            parentGoalId = "q1",
            horizon = GoalHorizon.MONTHLY,
            lifePriority = LifePriority.ACADEMIC_SKILL_CAREER,
            priorityRank = GoalPriorityRank.PRIMARY_MUST_DO,
            periodLabel = "Month 3",
            title = "Finish Core Module",
            measurableMetric = "4 chapters",
            targetValue = 4,
            currentValue = 1
        )

        val duplicatePrimary = validationUseCase.validateNewGoal(
            title = "Another Primary",
            measurableMetric = "2 tests",
            targetValue = 2,
            horizon = GoalHorizon.MONTHLY,
            priorityRank = GoalPriorityRank.PRIMARY_MUST_DO,
            existingMonthlyGoalsForPeriod = listOf(existingPrimary)
        )
        assertTrue(duplicatePrimary.isFailure)

        val validSecondary = validationUseCase.validateNewGoal(
            title = "Secondary Goal",
            measurableMetric = "2 tests",
            targetValue = 2,
            horizon = GoalHorizon.MONTHLY,
            priorityRank = GoalPriorityRank.SECONDARY_IMPORTANT,
            existingMonthlyGoalsForPeriod = listOf(existingPrimary)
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
    fun `first priority habits enforce 1 to 3 cap while third priority allows more`() {
        val existingThree = (1..3).map { idx ->
            Habit(
                id = "h$idx",
                userId = "u1",
                groupId = "g1",
                lifePriority = LifePriority.SPIRITUALITY,
                tier = HabitTier.FIRST_MUST_DO,
                title = "Habit $idx",
                targetDaysPerWeek = 7,
                completedDaysThisWeek = List(7) { false }
            )
        }

        val fourthMustDo = validationUseCase.validateNewHabit(
            title = "4th Must Do",
            tier = HabitTier.FIRST_MUST_DO,
            targetDaysPerWeek = 5,
            existingHabitsInTier = existingThree
        )
        assertTrue(fourthMustDo.isFailure)

        val fourthGoodToDo = validationUseCase.validateNewHabit(
            title = "4th Good To Do",
            tier = HabitTier.THIRD_GOOD_TO_DO,
            targetDaysPerWeek = 3,
            existingHabitsInTier = existingThree
        )
        assertTrue(fourthGoodToDo.isSuccess)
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
    fun `rebinding fund entries to 10000 BDT income computes 1000 for 10 percent and 500 for 5 percent`() {
        val seededWith30k = listOf(
            fundUseCase.calculateMonthlyEntry("g1", "m1", "2026-01", "Jan", 1, 30_000L, 90),
            fundUseCase.calculateMonthlyEntry("g1", "m1", "2026-02", "Feb", 2, 30_000L, 86),
            fundUseCase.calculateMonthlyEntry("g1", "m1", "2026-05", "May", 5, 30_000L, 74)
        )

        val reboundTo10k = fundUseCase.rebindEntriesToIncome(seededWith30k, 10_000L)
        val summary = fundUseCase.summarizeSixMonthCycle(reboundTo10k, MemberStatus.ACTIVE)

        assertEquals(listOf(1_000L, 500L, 1_000L), reboundTo10k.map { it.amountBdt })
        assertEquals(1_500L, summary.personalVaultBalanceBdt)
        assertEquals(1_000L, summary.forfeitedToSadaqahBdt)
    }

    // ========================================================================
    // 5. Weekly Schedule Daily Logs -> Locked Bottom-Up Goal Rollup
    // ========================================================================

    @Test
    fun `daily coaching chapter logs automatically roll up to Weekly Monthly Quarterly and 6M goals`() {
        // Hierarchy: 6M (24 chapters) -> Q1 (12 chapters) -> Month 1 (6 chapters) -> Week 1 (3 chapters) & Week 2 (3 chapters)
        val goals = listOf(
            SmartGoal("g_6m", "u1", "grp", null, null, GoalHorizon.SIX_MONTH, LifePriority.ACADEMIC_SKILL_CAREER, GoalPriorityRank.PRIMARY_MUST_DO, "6M", "24 Chapters", "24 ch", 24, 99, "চ্যাপ্টার"),
            SmartGoal("g_q1", "u1", "grp", "g_6m", null, GoalHorizon.QUARTERLY, LifePriority.ACADEMIC_SKILL_CAREER, GoalPriorityRank.PRIMARY_MUST_DO, "Q1", "12 Chapters", "12 ch", 12, 99, "চ্যাপ্টার"),
            SmartGoal("g_m1", "u1", "grp", "g_q1", null, GoalHorizon.MONTHLY, LifePriority.ACADEMIC_SKILL_CAREER, GoalPriorityRank.PRIMARY_MUST_DO, "Month 1", "6 Chapters", "6 ch", 6, 99, "চ্যাপ্টার"),
            SmartGoal("g_w1", "u1", "grp", "g_m1", null, GoalHorizon.WEEKLY, LifePriority.ACADEMIC_SKILL_CAREER, GoalPriorityRank.PRIMARY_MUST_DO, "Week 1", "Coaching 3 Chapters", "3 ch", 3, 99, "চ্যাপ্টার"),
            SmartGoal("g_w2", "u1", "grp", "g_m1", null, GoalHorizon.WEEKLY, LifePriority.ACADEMIC_SKILL_CAREER, GoalPriorityRank.PRIMARY_MUST_DO, "Week 2", "Coaching Next 3 Chapters", "3 ch", 3, 99, "চ্যাপ্টার")
        )

        // Sat (+1), Mon (+1), Thu Gap-Makeup for Wed (+1) -> Week 1 = 3/3 (100%), Week 2 = 0/3 (0%)
        val dailyLogs = listOf(
            DailyProgressLog("l1", "u1", "grp", "s1", "Coaching", "g_w1", "2026-11-21", null, 1, "চ্যাপ্টার", "Ch 1 complete"),
            DailyProgressLog("l2", "u1", "grp", "s1", "Coaching", "g_w1", "2026-11-23", null, 1, "চ্যাপ্টার", "Ch 2 complete"),
            DailyProgressLog("l3", "u1", "grp", "s1", "Coaching", "g_w1", "2026-11-26", "2026-11-25", 1, "চ্যাপ্টার", "Ch 3 makeup complete")
        )

        val rolledUp = rollupUseCase.computeRolledUpGoals(goals, dailyLogs).associateBy { it.id }

        // Notice fake initial currentValue=99 is completely ignored and overwritten from dailyLogs!
        assertEquals(100, rolledUp.getValue("g_w1").progressPercent)
        assertEquals(3, rolledUp.getValue("g_w1").currentValue)
        assertEquals(0, rolledUp.getValue("g_w2").progressPercent)
        assertEquals(50, rolledUp.getValue("g_m1").progressPercent) // 3 of 6 chapters = 50%
        assertEquals(25, rolledUp.getValue("g_q1").progressPercent) // 3 of 12 chapters = 25%
        assertEquals(12, rolledUp.getValue("g_6m").progressPercent) // 3 of 24 chapters = 12%
    }

    @Test
    fun `daily progress log allows today and 48h gap makeup but blocks backdating older than 2 days or future dates`() {
        val today = "2026-11-25"

        assertTrue(rollupUseCase.validateDailyProgressLog(1, "2026-11-25", today).isSuccess)
        assertTrue(rollupUseCase.validateDailyProgressLog(1, "2026-11-23", today).isSuccess) // 48h makeup OK
        assertTrue(rollupUseCase.validateDailyProgressLog(1, "2026-11-22", today).isFailure) // 3 days old -> locked!
        assertTrue(rollupUseCase.validateDailyProgressLog(1, "2026-11-26", today).isFailure) // future -> blocked!
        assertTrue(rollupUseCase.validateDailyProgressLog(0, "2026-11-25", today).isFailure) // 0 units -> blocked!
    }

    @Test
    fun `non-uniform numeric targets like 10000 6M to 1000 Q1 to 300 M1 to 100 W1 sum actual units bottom-up`() {
        val goals = listOf(
            SmartGoal("g_6m", "u1", "grp", null, null, GoalHorizon.SIX_MONTH, LifePriority.ACADEMIC_SKILL_CAREER, GoalPriorityRank.PRIMARY_MUST_DO, "6M", "YouTube Subscribers", "10000 টি", 10_000, 0, "টি"),
            SmartGoal("g_q1", "u1", "grp", "g_6m", null, GoalHorizon.QUARTERLY, LifePriority.ACADEMIC_SKILL_CAREER, GoalPriorityRank.PRIMARY_MUST_DO, "Quarter 1", "YouTube Subscribers Q1", "1000 টি", 1_000, 0, "টি"),
            SmartGoal("g_m1", "u1", "grp", "g_q1", null, GoalHorizon.MONTHLY, LifePriority.ACADEMIC_SKILL_CAREER, GoalPriorityRank.PRIMARY_MUST_DO, "Month 1", "YouTube Subscribers M1", "300 টি", 300, 0, "টি"),
            SmartGoal("g_w1", "u1", "grp", "g_m1", null, GoalHorizon.WEEKLY, LifePriority.ACADEMIC_SKILL_CAREER, GoalPriorityRank.PRIMARY_MUST_DO, "Week 1", "YouTube Subscribers W1", "100 টি", 100, 0, "টি")
        )

        val logs = listOf(
            DailyProgressLog("l1", "u1", "grp", null, "Weekly Update", "g_w1", "2026-11-25", null, 50, "টি", "Gained 50 subscribers")
        )

        val rolled = rollupUseCase.computeRolledUpGoals(goals, logs).associateBy { it.id }

        assertEquals(50, rolled.getValue("g_w1").currentValue)
        assertEquals(50, rolled.getValue("g_w1").progressPercent)

        assertEquals(50, rolled.getValue("g_m1").currentValue)
        assertEquals(16, rolled.getValue("g_m1").progressPercent) // 50 / 300 = 16%

        assertEquals(50, rolled.getValue("g_q1").currentValue)
        assertEquals(5, rolled.getValue("g_q1").progressPercent) // 50 / 1000 = 5%

        assertEquals(50, rolled.getValue("g_6m").currentValue)
        assertEquals(0, rolled.getValue("g_6m").progressPercent) // 50 / 10000 = 0.5% -> 0% integer
        assertEquals("0.5%", rolled.getValue("g_6m").formattedProgressPercent)
    }

    @Test
    fun `goal cascade validation requires non-blank title and positive targets across all 4 horizons`() {
        assertTrue(validationUseCase.validateGoalCascade("LinkedIn Followers", 10_000, 2_500, 800, 200).isSuccess)
        assertTrue(validationUseCase.validateGoalCascade("", 10_000, 2_500, 800, 200).isFailure)
        assertTrue(validationUseCase.validateGoalCascade("LinkedIn Followers", 10_000, 0, 800, 200).isFailure)
    }
}
