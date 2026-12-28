package com.accountabilityos.app.data.local

import com.accountabilityos.domain.model.*
import java.time.LocalDate

internal object SeedIds {
    // Valid RFC-4122 UUIDs compatible with PostgreSQL uuid columns
    const val USER_TARIQ = "00000000-0000-4000-8000-000000000001"
    const val GROUP_BARAKAH = "00000000-0000-4000-8000-000000000010"
    const val TEAM_AL_FAJR = "00000000-0000-4000-8000-000000000021"
    const val TEAM_AL_ITQAN = "00000000-0000-4000-8000-000000000022"

    const val MEMBER_RAFI = "00000000-0000-4000-8000-000000000101"
    const val MEMBER_TARIQ = "00000000-0000-4000-8000-000000000102"
    const val MEMBER_NABIL = "00000000-0000-4000-8000-000000000103"
    const val MEMBER_SADIA = "00000000-0000-4000-8000-000000000104"
    const val MEMBER_FARHAN = "00000000-0000-4000-8000-000000000105"
    const val MEMBER_MAHMUD = "00000000-0000-4000-8000-000000000106"

    const val GOAL_6M_APP = "00000000-0000-4000-8000-000000000201"
    const val GOAL_6M_HEALTH = "00000000-0000-4000-8000-000000000202"
    const val GOAL_Q1_APP = "00000000-0000-4000-8000-000000000203"
    const val GOAL_M_PRIMARY = "00000000-0000-4000-8000-000000000204"
    const val GOAL_M_SECONDARY = "00000000-0000-4000-8000-000000000205"
    const val GOAL_W1 = "00000000-0000-4000-8000-000000000206"
    const val GOAL_W2 = "00000000-0000-4000-8000-000000000207"
    const val GOAL_W3 = "00000000-0000-4000-8000-000000000208"
    const val GOAL_W4 = "00000000-0000-4000-8000-000000000209"
}

internal object InitialSeedData {

    suspend fun populate(dao: AccountabilityDao, todayIso: String = LocalDate.now().toString()) {
        val goals = listOf(
            SmartGoal(
                id = SeedIds.GOAL_6M_APP,
                userId = SeedIds.USER_TARIQ,
                groupId = SeedIds.GROUP_BARAKAH,
                parentGoalId = null,
                horizon = GoalHorizon.SIX_MONTH,
                lifePriority = LifePriority.CAREER_PROFESSIONAL,
                priorityRank = GoalPriorityRank.PRIMARY_MUST_DO,
                periodLabel = "Cycle 1 (6M)",
                title = "৬ মাসে পূর্ণাঙ্গ একটি Android পোর্টফোলিও প্রজেক্ট সম্পন্ন করা",
                measurableMetric = "১টি সম্পূর্ণ প্রোডাকশন অ্যাপ ও কেস স্টাডি",
                targetValue = 100.0,
                currentValue = 68.0,
                dueDateIso = "2026-06-30",
                reflection = GoalReflection(whyImportant = "ক্যারিয়ার ও স্কিলে Intermediate লেভেলে পৌঁছানো")
            ),
            SmartGoal(
                id = SeedIds.GOAL_6M_HEALTH,
                userId = SeedIds.USER_TARIQ,
                groupId = SeedIds.GROUP_BARAKAH,
                parentGoalId = null,
                horizon = GoalHorizon.SIX_MONTH,
                lifePriority = LifePriority.HEALTH,
                priorityRank = GoalPriorityRank.SECONDARY_IMPORTANT,
                periodLabel = "Cycle 1 (6M)",
                title = "৬ মাস শেষে ২০ মিনিটে ২ কিমি দৌড়ানোর সক্ষমতা অর্জন",
                measurableMetric = "২০ মিনিটে ২ কিলোমিটার রান",
                targetValue = 100.0,
                currentValue = 60.0,
                dueDateIso = "2026-06-30"
            ),
            SmartGoal(
                id = SeedIds.GOAL_Q1_APP,
                userId = SeedIds.USER_TARIQ,
                groupId = SeedIds.GROUP_BARAKAH,
                parentGoalId = SeedIds.GOAL_6M_APP,
                parentGoalTitle = "৬ মাসে পূর্ণাঙ্গ Android পোর্টফোলিও প্রজেক্ট",
                horizon = GoalHorizon.QUARTERLY,
                lifePriority = LifePriority.CAREER_PROFESSIONAL,
                priorityRank = GoalPriorityRank.PRIMARY_MUST_DO,
                periodLabel = "Quarter 1",
                title = "প্রজেক্টের কোর আর্কিটেকচার, ডাটাবেজ ও মূল UI সম্পন্ন করা",
                measurableMetric = "৩টি মডিউল সম্পন্ন",
                targetValue = 100.0,
                currentValue = 75.0
            ),
            SmartGoal(
                id = SeedIds.GOAL_M_PRIMARY,
                userId = SeedIds.USER_TARIQ,
                groupId = SeedIds.GROUP_BARAKAH,
                parentGoalId = SeedIds.GOAL_Q1_APP,
                parentGoalTitle = "Q1 Goal: কোর আর্কিটেকচার ও মূল UI সম্পন্ন করা",
                horizon = GoalHorizon.MONTHLY,
                lifePriority = LifePriority.CAREER_PROFESSIONAL,
                priorityRank = GoalPriorityRank.PRIMARY_MUST_DO,
                periodLabel = "চলতি মাস",
                title = "Android প্রজেক্টের কোর ফান্ডামেন্টালস ও Clean Architecture সম্পন্ন করা",
                measurableMetric = "৪টি সাপ্তাহিক চেকপয়েন্ট",
                targetValue = 100.0,
                currentValue = 75.0
            ),
            SmartGoal(
                id = SeedIds.GOAL_M_SECONDARY,
                userId = SeedIds.USER_TARIQ,
                groupId = SeedIds.GROUP_BARAKAH,
                parentGoalId = null,
                parentGoalTitle = null,
                horizon = GoalHorizon.MONTHLY,
                lifePriority = LifePriority.ACADEMIC_JOB,
                priorityRank = GoalPriorityRank.SECONDARY_IMPORTANT,
                periodLabel = "চলতি মাস",
                title = "৪টি সিলেবাস অধ্যায় শেষ করা এবং ২টি Model Test-এ ৮০%+ নম্বর পাওয়া",
                measurableMetric = "৬টি মাইলস্টোন",
                targetValue = 6.0,
                currentValue = 0.0,
                unit = "টি",
                startDateIso = todayIso
            ),
            SmartGoal(
                id = SeedIds.GOAL_W1,
                userId = SeedIds.USER_TARIQ,
                groupId = SeedIds.GROUP_BARAKAH,
                parentGoalId = SeedIds.GOAL_M_PRIMARY,
                parentGoalTitle = "মাসিক Primary Goal",
                horizon = GoalHorizon.WEEKLY,
                lifePriority = LifePriority.CAREER_PROFESSIONAL,
                priorityRank = GoalPriorityRank.PRIMARY_MUST_DO,
                periodLabel = "Week 1",
                title = "সপ্তাহ ১: আর্কিটেকচার স্পেক ও ডাটাবেজ ডিজাইন সম্পন্ন",
                measurableMetric = "১০০% স্পেক ও স্কিমা",
                targetValue = 100.0,
                currentValue = 100.0
            ),
            SmartGoal(
                id = SeedIds.GOAL_W2,
                userId = SeedIds.USER_TARIQ,
                groupId = SeedIds.GROUP_BARAKAH,
                parentGoalId = SeedIds.GOAL_M_PRIMARY,
                parentGoalTitle = "মাসিক Primary Goal",
                horizon = GoalHorizon.WEEKLY,
                lifePriority = LifePriority.CAREER_PROFESSIONAL,
                priorityRank = GoalPriorityRank.PRIMARY_MUST_DO,
                periodLabel = "Week 2",
                title = "সপ্তাহ ২: Supabase Auth ও Room লোকাল ক্যাশ সম্পন্ন",
                measurableMetric = "অথেনটিকেশন ও ডাটা লেয়ার",
                targetValue = 100.0,
                currentValue = 100.0
            ),
            SmartGoal(
                id = SeedIds.GOAL_W3,
                userId = SeedIds.USER_TARIQ,
                groupId = SeedIds.GROUP_BARAKAH,
                parentGoalId = SeedIds.GOAL_M_PRIMARY,
                parentGoalTitle = "মাসিক Primary Goal",
                horizon = GoalHorizon.WEEKLY,
                lifePriority = LifePriority.CAREER_PROFESSIONAL,
                priorityRank = GoalPriorityRank.PRIMARY_MUST_DO,
                periodLabel = "Week 3",
                title = "সপ্তাহ ৩: কোচিং থেকে ৩টি চ্যাপ্টার সম্পূর্ণ পড়া/পড়ানো শেষ করা",
                measurableMetric = "৩টি চ্যাপ্টার (শনি, সোম, বুধ কোচিং)",
                targetValue = 3.0,
                currentValue = 2.0,
                unit = "চ্যাপ্টার"
            ),
            SmartGoal(
                id = SeedIds.GOAL_W4,
                userId = SeedIds.USER_TARIQ,
                groupId = SeedIds.GROUP_BARAKAH,
                parentGoalId = SeedIds.GOAL_M_PRIMARY,
                parentGoalTitle = "মাসিক Primary Goal",
                horizon = GoalHorizon.WEEKLY,
                lifePriority = LifePriority.CAREER_PROFESSIONAL,
                priorityRank = GoalPriorityRank.PRIMARY_MUST_DO,
                periodLabel = "Week 4",
                title = "সপ্তাহ ৪: Chapter 4 + পূর্ণাঙ্গ রিভিশন ও টেস্ট কভারেজ",
                measurableMetric = "৮০%+ কভারেজ ও রিভিশন",
                targetValue = 100.0,
                currentValue = 0.0
            )
        )
        dao.upsertGoals(goals.map { it.copy(isDefaultSeed = true).toEntity() })

        val tasks = listOf(
            DailyTask(
                id = "00000000-0000-4000-8000-000000000301",
                userId = SeedIds.USER_TARIQ,
                groupId = SeedIds.GROUP_BARAKAH,
                weeklyGoalId = SeedIds.GOAL_W3,
                weeklyGoalTitle = "Primary • Week 3 Target",
                lifePriority = LifePriority.CAREER_PROFESSIONAL,
                priorityRank = GoalPriorityRank.PRIMARY_MUST_DO,
                scheduledDateIso = todayIso,
                title = "১০টি ক্যালকুলাস / অ্যালগরিদম Practice Problem সমাধান করা",
                isCompleted = true
            ),
            DailyTask(
                id = "00000000-0000-4000-8000-000000000302",
                userId = SeedIds.USER_TARIQ,
                groupId = SeedIds.GROUP_BARAKAH,
                weeklyGoalId = SeedIds.GOAL_W3,
                weeklyGoalTitle = "Primary • Academic",
                lifePriority = LifePriority.CAREER_PROFESSIONAL,
                priorityRank = GoalPriorityRank.PRIMARY_MUST_DO,
                scheduledDateIso = todayIso,
                title = "Chapter 2-এর সামারি নোটস সম্পূর্ণ করা",
                isCompleted = true
            ),
            DailyTask(
                id = "00000000-0000-4000-8000-000000000303",
                userId = SeedIds.USER_TARIQ,
                groupId = SeedIds.GROUP_BARAKAH,
                weeklyGoalId = SeedIds.GOAL_W3,
                weeklyGoalTitle = "Primary • Week 3 Target",
                lifePriority = LifePriority.CAREER_PROFESSIONAL,
                priorityRank = GoalPriorityRank.PRIMARY_MUST_DO,
                scheduledDateIso = todayIso,
                title = "Clean Architecture UseCase ইউনিট টেস্ট লেখা",
                isCompleted = true
            ),
            DailyTask(
                id = "00000000-0000-4000-8000-000000000304",
                userId = SeedIds.USER_TARIQ,
                groupId = SeedIds.GROUP_BARAKAH,
                weeklyGoalId = SeedIds.GOAL_W3,
                weeklyGoalTitle = "Primary • Spirituality",
                lifePriority = LifePriority.SPIRITUAL,
                priorityRank = GoalPriorityRank.PRIMARY_MUST_DO,
                scheduledDateIso = todayIso,
                title = "সকালের সূরা তিলাওয়াত ও দৈনিক পরিকল্পনা যাচাই",
                isCompleted = true
            ),
            DailyTask(
                id = "00000000-0000-4000-8000-000000000305",
                userId = SeedIds.USER_TARIQ,
                groupId = SeedIds.GROUP_BARAKAH,
                weeklyGoalId = SeedIds.GOAL_W3,
                weeklyGoalTitle = "Secondary • Career",
                lifePriority = LifePriority.CAREER_PROFESSIONAL,
                priorityRank = GoalPriorityRank.SECONDARY_IMPORTANT,
                scheduledDateIso = todayIso,
                title = "পোর্টফোলিও প্রজেক্টের UI ওয়্যারফ্রেম ড্রাফট রিভিউ",
                isCompleted = false
            ),
            DailyTask(
                id = "00000000-0000-4000-8000-000000000306",
                userId = SeedIds.USER_TARIQ,
                groupId = SeedIds.GROUP_BARAKAH,
                weeklyGoalId = SeedIds.GOAL_W3,
                weeklyGoalTitle = "Primary • Week 3 Target",
                lifePriority = LifePriority.SELF_GROWTH,
                priorityRank = GoalPriorityRank.PRIMARY_MUST_DO,
                scheduledDateIso = todayIso,
                title = "পঠিত বইয়ের মূল পয়েন্টগুলোর সংক্ষিপ্ত নোট তৈরি",
                isCompleted = true
            )
        )
        dao.upsertDailyTasks(tasks.map { it.copy(isDefaultSeed = true).toEntity() })

        val todayDate = runCatching { LocalDate.parse(todayIso) }.getOrElse { LocalDate.now() }
        fun recentScheduledDates(scheduled: Set<RoutineDay>, count: Int): Set<String> {
            val out = LinkedHashSet<String>()
            var d = todayDate
            var guard = 0
            while (out.size < count && guard < 180) {
                if (RoutineDay.fromIsoDayOfWeek(d.dayOfWeek.value) in scheduled) {
                    out.add(d.toString())
                }
                d = d.minusDays(1)
                guard++
            }
            return out
        }

        val h1Days = setOf(
            RoutineDay.SATURDAY,
            RoutineDay.SUNDAY,
            RoutineDay.MONDAY,
            RoutineDay.WEDNESDAY
        )
        val h2Days = RoutineDay.entries.toSet()
        val h3Days = setOf(
            RoutineDay.SATURDAY,
            RoutineDay.SUNDAY,
            RoutineDay.MONDAY,
            RoutineDay.TUESDAY,
            RoutineDay.WEDNESDAY
        )
        val h4Days = setOf(
            RoutineDay.SATURDAY,
            RoutineDay.SUNDAY,
            RoutineDay.MONDAY,
            RoutineDay.TUESDAY,
            RoutineDay.WEDNESDAY,
            RoutineDay.THURSDAY
        )
        val h5Days = setOf(
            RoutineDay.SATURDAY,
            RoutineDay.MONDAY,
            RoutineDay.TUESDAY,
            RoutineDay.WEDNESDAY
        )

        val habits = listOf(
            Habit(
                id = "00000000-0000-4000-8000-000000000401",
                userId = SeedIds.USER_TARIQ,
                groupId = SeedIds.GROUP_BARAKAH,
                lifePriority = LifePriority.HEALTH,
                tier = HabitTier.FIRST_MUST_DO,
                title = "সকালে হাঁটা / Exercise (সপ্তাহে ৪ দিন)",
                targetDaysPerWeek = 4,
                completedDaysThisWeek = listOf(true, true, true, false, true, false, false),
                scheduledDays = h1Days,
                completedDates = recentScheduledDates(h1Days, 14),
                currentStreakDays = 14
            ),
            Habit(
                id = "00000000-0000-4000-8000-000000000402",
                userId = SeedIds.USER_TARIQ,
                groupId = SeedIds.GROUP_BARAKAH,
                lifePriority = LifePriority.SPIRITUAL,
                tier = HabitTier.FIRST_MUST_DO,
                title = "দৈনিক কুরআন অধ্যয়ন ও আত্মসমালোচনা",
                targetDaysPerWeek = 7,
                completedDaysThisWeek = listOf(true, true, true, true, true, true, false),
                scheduledDays = h2Days,
                completedDates = recentScheduledDates(h2Days, 21),
                currentStreakDays = 21
            ),
            Habit(
                id = "00000000-0000-4000-8000-000000000403",
                userId = SeedIds.USER_TARIQ,
                groupId = SeedIds.GROUP_BARAKAH,
                lifePriority = LifePriority.SELF_GROWTH,
                tier = HabitTier.SECOND_IMPORTANT,
                title = "প্রতিদিন ২০ মিনিট নন-ফিকশন বই পড়া",
                targetDaysPerWeek = 5,
                completedDaysThisWeek = listOf(true, true, true, true, false, false, false),
                scheduledDays = h3Days,
                completedDates = recentScheduledDates(h3Days, 8),
                currentStreakDays = 8
            ),
            Habit(
                id = "00000000-0000-4000-8000-000000000404",
                userId = SeedIds.USER_TARIQ,
                groupId = SeedIds.GROUP_BARAKAH,
                lifePriority = LifePriority.HEALTH,
                tier = HabitTier.SECOND_IMPORTANT,
                title = "রাত ১১:৩০-এর আগে ঘুমানো",
                targetDaysPerWeek = 6,
                completedDaysThisWeek = listOf(true, true, true, false, false, false, false),
                scheduledDays = h4Days,
                completedDates = recentScheduledDates(h4Days, 3),
                currentStreakDays = 3
            ),
            Habit(
                id = "00000000-0000-4000-8000-000000000405",
                userId = SeedIds.USER_TARIQ,
                groupId = SeedIds.GROUP_BARAKAH,
                lifePriority = LifePriority.SELF_GROWTH,
                tier = HabitTier.THIRD_GOOD_TO_DO,
                title = "রাতে ৫ মিনিট জার্নালিং ও আগামীকালের প্রস্তুতি",
                targetDaysPerWeek = 4,
                completedDaysThisWeek = listOf(true, false, true, true, false, false, false),
                scheduledDays = h5Days,
                completedDates = recentScheduledDates(h5Days, 2),
                currentStreakDays = 2
            )
        )
        dao.upsertHabits(habits.map { it.copy(isDefaultSeed = true).toEntity() })

        val members = listOf(
            GroupMember(
                id = SeedIds.MEMBER_RAFI,
                groupId = SeedIds.GROUP_BARAKAH,
                subTeamId = SeedIds.TEAM_AL_FAJR,
                userId = "00000000-0000-4000-8000-000000000002",
                fullName = "রাফি আহমেদ (Rafi)",
                avatarInitials = "RA",
                role = MemberRole.CAPTAIN,
                currentMonthCompletionPercent = 91,
                todayTasksCompleted = 5,
                todayTasksTotal = 5
            ),
            GroupMember(
                id = SeedIds.MEMBER_TARIQ,
                groupId = SeedIds.GROUP_BARAKAH,
                subTeamId = SeedIds.TEAM_AL_FAJR,
                userId = SeedIds.USER_TARIQ,
                fullName = "তারিক ইসলাম (You • Manager)",
                avatarInitials = "TI",
                role = MemberRole.MANAGER,
                currentMonthCompletionPercent = 83,
                todayTasksCompleted = 5,
                todayTasksTotal = 6
            ),
            GroupMember(
                id = SeedIds.MEMBER_NABIL,
                groupId = SeedIds.GROUP_BARAKAH,
                subTeamId = SeedIds.TEAM_AL_FAJR,
                userId = "00000000-0000-4000-8000-000000000003",
                fullName = "নাবিল হাসান (Nabil)",
                avatarInitials = "NH",
                role = MemberRole.MEMBER,
                currentMonthCompletionPercent = 88,
                todayTasksCompleted = 4,
                todayTasksTotal = 5
            ),
            GroupMember(
                id = SeedIds.MEMBER_SADIA,
                groupId = SeedIds.GROUP_BARAKAH,
                subTeamId = SeedIds.TEAM_AL_FAJR,
                userId = "00000000-0000-4000-8000-000000000004",
                fullName = "সাদিয়া করিম (Sadia)",
                avatarInitials = "SK",
                role = MemberRole.MEMBER,
                currentMonthCompletionPercent = 72,
                todayTasksCompleted = 3,
                todayTasksTotal = 5
            ),
            GroupMember(
                id = SeedIds.MEMBER_FARHAN,
                groupId = SeedIds.GROUP_BARAKAH,
                subTeamId = SeedIds.TEAM_AL_FAJR,
                userId = "00000000-0000-4000-8000-000000000005",
                fullName = "ফারহান কবীর (Farhan)",
                avatarInitials = "FK",
                role = MemberRole.MEMBER,
                currentMonthCompletionPercent = 81,
                todayTasksCompleted = 4,
                todayTasksTotal = 5
            ),
            GroupMember(
                id = SeedIds.MEMBER_MAHMUD,
                groupId = SeedIds.GROUP_BARAKAH,
                subTeamId = SeedIds.TEAM_AL_ITQAN,
                userId = "00000000-0000-4000-8000-000000000006",
                fullName = "মাহমুদ হাসান (Itqan Captain)",
                avatarInitials = "MH",
                role = MemberRole.CAPTAIN,
                currentMonthCompletionPercent = 89,
                todayTasksCompleted = 5,
                todayTasksTotal = 5
            )
        )
        dao.upsertMembers(members.map { it.toEntity() })

        val submissions = listOf(
            WeeklySubmission(
                id = "00000000-0000-4000-8000-000000000501",
                groupId = SeedIds.GROUP_BARAKAH,
                subTeamId = SeedIds.TEAM_AL_FAJR,
                memberId = SeedIds.MEMBER_NABIL,
                memberName = "নাবিল হাসান",
                memberInitials = "NH",
                weekLabel = "সপ্তাহ ৩ আপডেট",
                weeklyTarget = "৪০ ঘণ্টা পড়াশোনা + Chapter 3 ও 4 শেষ করা",
                completedSummary = "৩৭ ঘণ্টা পড়াশোনা এবং দুটি অধ্যায়ই সম্পূর্ণ হয়েছে",
                completionPercentage = 88,
                isTargetMet = true,
                whyNotMet = "",
                nextWeekImprovement = "ভোর ৬টায় ডিপ-ওয়ার্ক সেশন শুরু করবো ইনশাআল্লাহ",
                encouragementsCount = 4,
                captainVerified = true,
                submittedTimeLabel = "2h"
            ),
            WeeklySubmission(
                id = "00000000-0000-4000-8000-000000000502",
                groupId = SeedIds.GROUP_BARAKAH,
                subTeamId = SeedIds.TEAM_AL_FAJR,
                memberId = SeedIds.MEMBER_SADIA,
                memberName = "সাদিয়া করিম",
                memberInitials = "SK",
                weekLabel = "সপ্তাহ ৩ আপডেট",
                weeklyTarget = "৩০টি প্রবলেম সলভ + ১টি প্রজেক্ট মডিউল",
                completedSummary = "২২টি প্রবলেম সম্পন্ন (৭২%)",
                completionPercentage = 72,
                isTargetMet = false,
                whyNotMet = "পরীক্ষার সপ্তাহ থাকায় Secondary কাজের সময় কমে গেছে",
                nextWeekImprovement = "Secondary কাজ কমিয়ে Primary Must-Do আগে ব্লক করবো",
                encouragementsCount = 6,
                captainVerified = false,
                submittedTimeLabel = "5h"
            )
        )
        dao.upsertSubmissions(submissions.map { it.toEntity() })

        val fundEntries = listOf(
            MonthlyFundEntry(
                id = "00000000-0000-4000-8000-000000000601",
                groupId = SeedIds.GROUP_BARAKAH,
                memberId = SeedIds.MEMBER_TARIQ,
                monthKey = "2026-01",
                monthDisplayLabel = "Jan • 10% • Cycle Start",
                monthNumberInCycle = 1,
                isOpeningDeposit = true,
                completionPercentage = 92,
                pledgeRatePercent = 10,
                amountBdt = 3_000L,
                destination = FundDestination.PERSONAL_FUND
            ),
            MonthlyFundEntry(
                id = "00000000-0000-4000-8000-000000000602",
                groupId = SeedIds.GROUP_BARAKAH,
                memberId = SeedIds.MEMBER_TARIQ,
                monthKey = "2026-02",
                monthDisplayLabel = "Feb • 5% • 86% Done",
                monthNumberInCycle = 2,
                isOpeningDeposit = false,
                completionPercentage = 86,
                pledgeRatePercent = 5,
                amountBdt = 1_500L,
                destination = FundDestination.PERSONAL_FUND
            ),
            MonthlyFundEntry(
                id = "00000000-0000-4000-8000-000000000603",
                groupId = SeedIds.GROUP_BARAKAH,
                memberId = SeedIds.MEMBER_TARIQ,
                monthKey = "2026-03",
                monthDisplayLabel = "Mar • 5% • 91% Done",
                monthNumberInCycle = 3,
                isOpeningDeposit = false,
                completionPercentage = 91,
                pledgeRatePercent = 5,
                amountBdt = 1_500L,
                destination = FundDestination.PERSONAL_FUND
            ),
            MonthlyFundEntry(
                id = "00000000-0000-4000-8000-000000000604",
                groupId = SeedIds.GROUP_BARAKAH,
                memberId = SeedIds.MEMBER_TARIQ,
                monthKey = "2026-04",
                monthDisplayLabel = "Apr • 5% • 82% Done",
                monthNumberInCycle = 4,
                isOpeningDeposit = false,
                completionPercentage = 82,
                pledgeRatePercent = 5,
                amountBdt = 1_500L,
                destination = FundDestination.PERSONAL_FUND
            ),
            MonthlyFundEntry(
                id = "00000000-0000-4000-8000-000000000605",
                groupId = SeedIds.GROUP_BARAKAH,
                memberId = SeedIds.MEMBER_TARIQ,
                monthKey = "2026-05",
                monthDisplayLabel = "May • 10% • 74% Done",
                monthNumberInCycle = 5,
                isOpeningDeposit = false,
                completionPercentage = 74,
                pledgeRatePercent = 10,
                amountBdt = 3_000L,
                destination = FundDestination.SADAQAH_FUND
            ),
            MonthlyFundEntry(
                id = "00000000-0000-4000-8000-000000000606",
                groupId = SeedIds.GROUP_BARAKAH,
                memberId = SeedIds.MEMBER_TARIQ,
                monthKey = "2026-06",
                monthDisplayLabel = "Jun • 5% • Active (83%)",
                monthNumberInCycle = 6,
                isOpeningDeposit = false,
                completionPercentage = 83,
                pledgeRatePercent = 5,
                amountBdt = 1_500L,
                destination = FundDestination.PERSONAL_FUND,
                isCurrentActiveMonth = true
            )
        )
        dao.upsertFundEntries(fundEntries.map { it.copy(isDefaultSeed = true).toEntity() })

        dao.upsertSadaqahDisbursements(
            listOf(
                SadaqahDisbursement(
                    id = "00000000-0000-4000-8000-000000000701",
                    groupId = SeedIds.GROUP_BARAKAH,
                    monthDisplayLabel = "May Sadaqah Pool",
                    totalSadaqahBdt = 12_000L,
                    welfareProjectTitle = "আস-সুন্নাহ ফাউন্ডেশন মসজিদ কমপ্লেক্স (১ বর্গফুট)",
                    isReceiptVerified = true,
                    creditedAchieverNames = listOf("রাফি", "তারিক", "নাবিল", "ফারহান", "মাহমুদ"),
                    isDefaultSeed = true
                ).toEntity()
            )
        )

        seedDefaultScheduleAndLogs(dao, todayIso)
    }

    suspend fun seedDefaultScheduleAndLogs(
        dao: AccountabilityDao,
        todayIso: String = LocalDate.now().toString()
    ) {
        val slots = listOf(
            WeeklyScheduleSlot(
                id = "00000000-0000-4000-8000-000000000801",
                userId = SeedIds.USER_TARIQ,
                groupId = SeedIds.GROUP_BARAKAH,
                weeklyGoalId = SeedIds.GOAL_W3,
                weeklyGoalTitle = "Week 3: ৩টি চ্যাপ্টার",
                title = "Coaching (কোচিং)",
                slotType = ScheduleSlotType.FIXED_TIME,
                timeLabel = "8:00 AM - 9:00 AM",
                daysOfWeek = setOf(RoutineDay.SATURDAY, RoutineDay.MONDAY, RoutineDay.WEDNESDAY),
                priorityRank = GoalPriorityRank.PRIMARY_MUST_DO,
                isDefaultSeed = true
            ),
            WeeklyScheduleSlot(
                id = "00000000-0000-4000-8000-000000000802",
                userId = SeedIds.USER_TARIQ,
                groupId = SeedIds.GROUP_BARAKAH,
                weeklyGoalId = SeedIds.GOAL_W3,
                weeklyGoalTitle = "Week 3: ৩টি চ্যাপ্টার",
                title = "Tuition - A (সকাল স্লট)",
                slotType = ScheduleSlotType.ANYTIME_FLEXIBLE,
                timeLabel = "Anytime (11:00 - 12:00 PM)",
                daysOfWeek = setOf(RoutineDay.SUNDAY, RoutineDay.TUESDAY, RoutineDay.THURSDAY),
                priorityRank = GoalPriorityRank.PRIMARY_MUST_DO,
                isDefaultSeed = true
            ),
            WeeklyScheduleSlot(
                id = "00000000-0000-4000-8000-000000000803",
                userId = SeedIds.USER_TARIQ,
                groupId = SeedIds.GROUP_BARAKAH,
                weeklyGoalId = SeedIds.GOAL_W3,
                weeklyGoalTitle = "Week 3: ৩টি চ্যাপ্টার",
                title = "Tuition - A (দুপুর স্লট)",
                slotType = ScheduleSlotType.FIXED_TIME,
                timeLabel = "2:00 PM - 3:15 PM",
                daysOfWeek = setOf(RoutineDay.SATURDAY, RoutineDay.MONDAY, RoutineDay.WEDNESDAY),
                priorityRank = GoalPriorityRank.SECONDARY_IMPORTANT,
                isDefaultSeed = true
            ),
            WeeklyScheduleSlot(
                id = "00000000-0000-4000-8000-000000000804",
                userId = SeedIds.USER_TARIQ,
                groupId = SeedIds.GROUP_BARAKAH,
                weeklyGoalId = SeedIds.GOAL_W3,
                weeklyGoalTitle = "Week 3: ৩টি চ্যাপ্টার",
                title = "Tuition - N",
                slotType = ScheduleSlotType.FIXED_TIME,
                timeLabel = "2:40 PM - 4:10 PM",
                daysOfWeek = setOf(RoutineDay.SUNDAY, RoutineDay.TUESDAY, RoutineDay.THURSDAY),
                priorityRank = GoalPriorityRank.SECONDARY_IMPORTANT,
                isDefaultSeed = true
            ),
            WeeklyScheduleSlot(
                id = "00000000-0000-4000-8000-000000000805",
                userId = SeedIds.USER_TARIQ,
                groupId = SeedIds.GROUP_BARAKAH,
                weeklyGoalId = SeedIds.GOAL_W3,
                weeklyGoalTitle = "Week 3: ৩টি চ্যাপ্টার",
                title = "Tuition - F",
                slotType = ScheduleSlotType.FIXED_TIME,
                timeLabel = "4:45 PM - 5:45 PM",
                daysOfWeek = setOf(RoutineDay.SATURDAY, RoutineDay.MONDAY, RoutineDay.WEDNESDAY),
                priorityRank = GoalPriorityRank.SECONDARY_IMPORTANT,
                isDefaultSeed = true
            ),
            WeeklyScheduleSlot(
                id = "00000000-0000-4000-8000-000000000806",
                userId = SeedIds.USER_TARIQ,
                groupId = SeedIds.GROUP_BARAKAH,
                weeklyGoalId = SeedIds.GOAL_W3,
                weeklyGoalTitle = "Week 3: ৩টি চ্যাপ্টার",
                title = "Coaching Exam / Tuition - F (Gaps মেকআপ)",
                slotType = ScheduleSlotType.CONDITIONAL_OR_GAP,
                timeLabel = "9:00-10:00 AM বা Anytime 3-4 PM",
                daysOfWeek = setOf(RoutineDay.FRIDAY),
                priorityRank = GoalPriorityRank.PRIMARY_MUST_DO,
                isDefaultSeed = true
            )
        )
        dao.upsertScheduleSlots(slots.map { it.toEntity() })

        val sampleLogs = listOf(
            DailyProgressLog(
                id = "00000000-0000-4000-8000-000000000901",
                userId = SeedIds.USER_TARIQ,
                groupId = SeedIds.GROUP_BARAKAH,
                scheduleSlotId = null,
                scheduleSlotTitle = "Week 1 সম্পূর্ণ",
                weeklyGoalId = SeedIds.GOAL_W1,
                logDateIso = todayIso,
                completedUnits = 100.0,
                unitLabel = "%",
                note = "আর্কিটেকচার ও স্কিমা সম্পন্ন",
                isDefaultSeed = true
            ),
            DailyProgressLog(
                id = "00000000-0000-4000-8000-000000000902",
                userId = SeedIds.USER_TARIQ,
                groupId = SeedIds.GROUP_BARAKAH,
                scheduleSlotId = null,
                scheduleSlotTitle = "Week 2 সম্পূর্ণ",
                weeklyGoalId = SeedIds.GOAL_W2,
                logDateIso = todayIso,
                completedUnits = 100.0,
                unitLabel = "%",
                note = "ডাটা লেয়ার সম্পন্ন",
                isDefaultSeed = true
            ),
            DailyProgressLog(
                id = "00000000-0000-4000-8000-000000000903",
                userId = SeedIds.USER_TARIQ,
                groupId = SeedIds.GROUP_BARAKAH,
                scheduleSlotId = "00000000-0000-4000-8000-000000000801",
                scheduleSlotTitle = "Coaching (8:00 - 9:00 AM)",
                weeklyGoalId = SeedIds.GOAL_W3,
                logDateIso = todayIso,
                completedUnits = 1.0,
                unitLabel = "চ্যাপ্টার",
                note = "শনিবার: ১ম চ্যাপ্টার কমপ্লিট",
                isDefaultSeed = true
            ),
            DailyProgressLog(
                id = "00000000-0000-4000-8000-000000000904",
                userId = SeedIds.USER_TARIQ,
                groupId = SeedIds.GROUP_BARAKAH,
                scheduleSlotId = "00000000-0000-4000-8000-000000000801",
                scheduleSlotTitle = "Coaching (8:00 - 9:00 AM)",
                weeklyGoalId = SeedIds.GOAL_W3,
                logDateIso = todayIso,
                completedUnits = 1.0,
                unitLabel = "চ্যাপ্টার",
                note = "সোমবার: ২য় চ্যাপ্টার কমপ্লিট",
                isDefaultSeed = true
            )
        )
        dao.upsertProgressLogs(sampleLogs.map { it.toEntity() })
    }
}
