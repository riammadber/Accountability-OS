package com.accountabilityos.domain.model

data class UserProfile(
    val id: String,
    val fullName: String,
    val email: String,
    val avatarInitials: String,
    val preferredLanguage: AppLanguage = AppLanguage.BANGLA,
    val covenantAccepted: Boolean = false,
    val privateMonthlyIncomeBdt: Long = 30_000L
)

data class GoalReflection(
    val currentVsFutureState: String = "",
    val whyImportant: String = "",
    val expectedChange: String = "",
    val isTrulyNecessary: Boolean = true,
    val isAchievableInTimeframe: Boolean = true
)

data class SmartGoal(
    val id: String,
    val userId: String,
    val groupId: String?,
    val parentGoalId: String?,
    val parentGoalTitle: String? = null,
    val horizon: GoalHorizon,
    val lifePriority: LifePriority,
    val priorityRank: GoalPriorityRank,
    val periodLabel: String,
    val title: String,
    val measurableMetric: String,
    val targetValue: Int,
    val currentValue: Int,
    val unit: String = "%",
    val dueDateIso: String = "",
    val reflection: GoalReflection = GoalReflection(),
    val isDefaultSeed: Boolean = false
) {
    val progressPercent: Int
        get() = if (targetValue <= 0) 0 else ((currentValue.toLong() * 100L) / targetValue.toLong()).toInt().coerceIn(0, 100)

    val formattedProgressPercent: String
        get() {
            if (targetValue <= 0 || currentValue <= 0) return "0%"
            val exact = (currentValue.toDouble() * 100.0) / targetValue.toDouble()
            return if (exact < 1.0) {
                String.format(java.util.Locale.US, "%.1f%%", exact)
            } else {
                "${exact.toInt().coerceIn(0, 100)}%"
            }
        }
}

data class DailyTask(
    val id: String,
    val userId: String,
    val groupId: String?,
    val weeklyGoalId: String,
    val weeklyGoalTitle: String,
    val lifePriority: LifePriority,
    val priorityRank: GoalPriorityRank,
    val scheduledDateIso: String,
    val title: String,
    val isCompleted: Boolean = false,
    val evidenceNote: String? = null,
    val isDefaultSeed: Boolean = false
)

data class Habit(
    val id: String,
    val userId: String,
    val groupId: String?,
    val lifePriority: LifePriority,
    val tier: HabitTier,
    val title: String,
    val targetDaysPerWeek: Int,
    val completedDaysThisWeek: List<Boolean>, // 7 days: Sat..Fri or Sun..Sat
    val currentStreakDays: Int = 0,
    val isDefaultSeed: Boolean = false
) {
    val completedCountThisWeek: Int
        get() = completedDaysThisWeek.count { it }

    val weeklyConsistencyPercent: Int
        get() = if (targetDaysPerWeek <= 0) 0
        else ((completedCountThisWeek * 100) / targetDaysPerWeek).coerceIn(0, 100)
}

data class GroupMember(
    val id: String,
    val groupId: String,
    val subTeamId: String?,
    val userId: String,
    val fullName: String,
    val avatarInitials: String,
    val role: MemberRole,
    val status: MemberStatus = MemberStatus.ACTIVE,
    val currentMonthCompletionPercent: Int = 0,
    val todayTasksCompleted: Int = 0,
    val todayTasksTotal: Int = 0,
    val featureOverrides: Map<UnlockableFeature, Boolean> = emptyMap()
)

data class SubTeam(
    val id: String,
    val groupId: String,
    val name: String,
    val maxMembers: Int = 5,
    val currentCaptainMemberId: String?,
    val captainMonthKey: String
)

data class AccountabilityGroup(
    val id: String,
    val name: String,
    val description: String,
    val inviteCode: String,
    val managerUserId: String,
    val currentCycleNumber: Int = 1,
    val cycleLabel: String = "Cycle 1 (Jan–Jun)",
    val currentMonthIndexInCycle: Int = 3,
    val currentDayOfMonth: Int = 18,
    val totalDaysInMonth: Int = 30,
    val enabledFeatures: Set<UnlockableFeature> = UnlockableFeature.entries
        .filter { it.defaultEnabled }
        .toSet(),
    val subTeams: List<SubTeam> = emptyList(),
    val members: List<GroupMember> = emptyList()
)

data class WeeklySubmission(
    val id: String,
    val groupId: String,
    val subTeamId: String?,
    val memberId: String,
    val memberName: String,
    val memberInitials: String,
    val weekLabel: String,
    val weeklyTarget: String,
    val completedSummary: String,
    val completionPercentage: Int,
    val isTargetMet: Boolean,
    val whyNotMet: String = "",
    val nextWeekImprovement: String,
    val encouragementsCount: Int = 0,
    val captainVerified: Boolean = false,
    val submittedTimeLabel: String = "এইমাত্র"
)

data class MonthlyFundEntry(
    val id: String,
    val groupId: String,
    val memberId: String,
    val monthKey: String,
    val monthDisplayLabel: String,
    val monthNumberInCycle: Int, // 1..6
    val isOpeningDeposit: Boolean,
    val completionPercentage: Int,
    val pledgeRatePercent: Int, // 10 or 5
    val amountBdt: Long,
    val destination: FundDestination,
    val isCurrentActiveMonth: Boolean = false
)

data class SadaqahDisbursement(
    val id: String,
    val groupId: String,
    val monthDisplayLabel: String,
    val totalSadaqahBdt: Long,
    val welfareProjectTitle: String,
    val isReceiptVerified: Boolean,
    val creditedAchieverNames: List<String>
)

data class MonthlyScoreSummary(
    val completedTasks: Int,
    val totalTasks: Int,
    val completionPercentage: Int,
    val isPersonalFundSafe: Boolean,
    val tasksNeededFor80Percent: Int
)

data class FundCycleSummary(
    val personalVaultBalanceBdt: Long,
    val forfeitedToSadaqahBdt: Long,
    val refundableSelfRewardBdt: Long,
    val isEligibleForFullRefund: Boolean,
    val entries: List<MonthlyFundEntry>
)

data class WeeklyScheduleSlot(
    val id: String,
    val userId: String,
    val groupId: String?,
    val weeklyGoalId: String,
    val weeklyGoalTitle: String,
    val title: String,
    val slotType: ScheduleSlotType,
    val timeLabel: String,
    val daysOfWeek: Set<RoutineDay>,
    val priorityRank: GoalPriorityRank,
    val isDefaultSeed: Boolean = false
)

data class DailyProgressLog(
    val id: String,
    val userId: String,
    val groupId: String?,
    val scheduleSlotId: String?,
    val scheduleSlotTitle: String,
    val weeklyGoalId: String,
    val logDateIso: String,
    val makeupForDateIso: String? = null,
    val completedUnits: Int,
    val unitLabel: String = "চ্যাপ্টার",
    val note: String = "",
    val isDefaultSeed: Boolean = false
)
